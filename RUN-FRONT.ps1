# Demarre le serveur front SmartCampus (sans operateur d'appel &)
param([int]$Port = 0)

$root = $PSScriptRoot
$frontend = Join-Path $root "frontend"
$portFile = Join-Path $frontend ".local-front-port"

if (-not (Test-Path (Join-Path $frontend "index.html"))) {
  Write-Host "ERREUR : frontend\index.html introuvable dans $root" -ForegroundColor Red
  exit 1
}

$nodeExe = (Get-Command node -ErrorAction SilentlyContinue).Source
if (-not $nodeExe) {
  Write-Host "ERREUR : Node.js introuvable. Installez https://nodejs.org/" -ForegroundColor Red
  exit 1
}

$candidates = if ($Port -gt 0) { @($Port) } else { @(5500, 5501, 5502, 5503, 8765) }
$chosen = $null

foreach ($p in $candidates) {
  $busy = $false
  try {
    $busy = [bool](Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue)
  } catch {
    $busy = $false
  }
  if (-not $busy) {
    $chosen = $p
    break
  }
}

if (-not $chosen) {
  Write-Host "Aucun port libre (5500-5503, 8765). Fermez un autre serveur." -ForegroundColor Red
  exit 1
}

[IO.File]::WriteAllText($portFile, [string]$chosen, (New-Object System.Text.UTF8Encoding $false))

$cmdArg = "/k cd /d `"$frontend`" && npx --yes http-server . -p $chosen -a 127.0.0.1 -c-1"
Start-Process -FilePath "cmd.exe" -ArgumentList $cmdArg

Start-Sleep -Seconds 2
Write-Host ""
Write-Host "Une fenetre CMD doit afficher : SmartCampus serveur actif" -ForegroundColor Green
Write-Host "  Accueil  : http://127.0.0.1:$chosen/index.html" -ForegroundColor Cyan
Write-Host "  Contact  : http://127.0.0.1:$chosen/contact.html" -ForegroundColor Cyan
Write-Host ""
Write-Host "Si la fenetre affiche 'node' introuvable -> installez Node.js : https://nodejs.org/" -ForegroundColor Yellow
Write-Host "Laissez la fenetre CMD ouverte tant que vous utilisez le site." -ForegroundColor DarkGray