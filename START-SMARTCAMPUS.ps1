# Demarre SmartCampus API + front (racine du depot uniquement)
$root = $PSScriptRoot
Set-Location $root
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.12.8-hotspot"

function Test-PortListen {
  param([int]$Port)
  try {
    $c = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
    return [bool]$c
  } catch { return $false }
}

function Wait-Port {
  param([int]$Port, [int]$Seconds = 45)
  for ($i = 0; $i -lt $Seconds; $i++) {
    if (Test-PortListen $Port) { return $true }
    Start-Sleep -Seconds 1
  }
  return $false
}

function Test-SmartCampusApi {
  param([int]$Port)
  try {
    $null = Invoke-WebRequest -Uri "http://127.0.0.1:$Port/api/auth/login" `
      -Method POST -ContentType "application/json" `
      -Body '{"email":"probe@ensa.ma","password":"probe"}' `
      -TimeoutSec 4 -UseBasicParsing -ErrorAction Stop
    return $true
  } catch {
    $resp = $_.Exception.Response
    if ($resp -and [int]$resp.StatusCode -eq 401) { return $true }
    return $false
  }
}

function Write-ApiConfig {
  param([int]$Port)
  $cfg = Join-Path $root "frontend\assets\js\api-config.js"
  $text = "window.SMARTCAMPUS_API_BASE = ""http://127.0.0.1:$Port"";"
  [System.IO.File]::WriteAllText($cfg, $text, (New-Object System.Text.UTF8Encoding $false))
}

Write-Host "=== SmartCampus ===" -ForegroundColor Cyan
Write-Host "Dossier : $root" -ForegroundColor DarkGray

$fixUtf = Join-Path $root "FIX-UTF8.ps1"
if (Test-Path $fixUtf) { & $fixUtf }

$apiScript = Join-Path $root "RUN-API.ps1"
$frontScript = Join-Path $root "RUN-FRONT.ps1"
if (-not (Test-Path $frontScript)) {
  Write-Host "ERREUR : RUN-FRONT.ps1 introuvable dans $root" -ForegroundColor Red
  exit 1
}

$apiPort = 8080
if (Test-PortListen 8080) {
  if (Test-SmartCampusApi 8080) {
    Write-Host "API SmartCampus deja sur 8080" -ForegroundColor Green
  } else {
    Write-Host "ATTENTION : le port 8080 est pris (Jenkins ?) — SmartCampus demarre sur 8081." -ForegroundColor Yellow
    $apiPort = 8081
  }
}
if (-not (Test-SmartCampusApi $apiPort)) {
  Write-Host "Demarrage API sur port $apiPort ..." -ForegroundColor Yellow
  $startApi = "Set-Location '$root'; `$env:JAVA_HOME='$env:JAVA_HOME'; `$env:SERVER_PORT='$apiPort'; "
  if (Test-Path $apiScript) {
    $startApi += "& '$apiScript'"
  } else {
    $startApi += "mvn spring-boot:run"
  }
  Start-Process powershell -ArgumentList @("-NoExit", "-ExecutionPolicy", "Bypass", "-Command", $startApi)
  if (-not (Wait-Port $apiPort 90)) {
    Write-Host "ATTENTION : API pas encore prete — attendez Started SmartCampusApplication dans l'autre fenetre." -ForegroundColor Yellow
  } elseif (-not (Test-SmartCampusApi $apiPort)) {
    Write-Host "ATTENTION : le port $apiPort ecoute mais /api/auth/login ne repond pas." -ForegroundColor Yellow
  } else {
    Write-Host "API OK sur $apiPort" -ForegroundColor Green
  }
}
Write-ApiConfig $apiPort

function Get-FrontPort {
  $pf = Join-Path $root "frontend\.local-front-port"
  if (Test-Path $pf) {
    $p = [int](Get-Content $pf -Raw).Trim()
    if ($p -gt 0 -and (Test-PortListen $p)) { return $p }
  }
  foreach ($p in @(5500, 5501, 5502, 5503, 8765, 8766)) {
    if (Test-PortListen $p) { return $p }
  }
  return 0
}

$frontPort = Get-FrontPort
if (-not $frontPort) {
  Write-Host "Demarrage front (ports 5500-5503)..." -ForegroundColor Yellow
  Start-Process powershell -ArgumentList @(
    "-NoExit", "-ExecutionPolicy", "Bypass", "-File", $frontScript
  )
  Start-Sleep -Seconds 3
  for ($w = 0; $w -lt 20; $w++) {
    $frontPort = Get-FrontPort
    if ($frontPort) { break }
    Start-Sleep -Seconds 1
  }
  if (-not $frontPort) {
    Write-Host "ERREUR : front non demarre. Executez : cd $root ; .\RUN-FRONT.ps1" -ForegroundColor Red
    exit 1
  }
  Write-Host "Front OK sur $frontPort" -ForegroundColor Green
} else {
  Write-Host "Front deja sur $frontPort" -ForegroundColor Green
}

$url = "http://127.0.0.1:$frontPort/login.html"
Write-Host "Navigateur : $url" -ForegroundColor White
Start-Process $url