# Test A-Z SmartCampus API — 4 roles (lancer API avant : mvn spring-boot:run ou START-SMARTCAMPUS)
param(
  [string]$Base = "",
  [int]$Port = 0
)

$ErrorActionPreference = "Stop"
function Resolve-ApiBase {
  if ($Base) { return $Base.TrimEnd("/") }
  foreach ($p in @(8081, 8080)) {
    try {
      $null = Invoke-RestMethod -Uri "http://127.0.0.1:$p/api/auth/login" -Method Post -ContentType "application/json" `
        -Body '{"email":"samira.bennani@ensa.ma","password":"Samira2026!"}' -TimeoutSec 4
      return "http://127.0.0.1:$p"
    } catch {
      continue
    }
  }
  throw "API SmartCampus complete introuvable. Arretez Maven (Ctrl+C), relancez START-SMARTCAMPUS.ps1 (backend avec BookingController)."
}

$api = Resolve-ApiBase
Write-Host "=== Test SmartCampus === $api" -ForegroundColor Cyan
$ok = 0
$fail = 0

function Assert($name, $cond, $detail) {
  if ($cond) {
    Write-Host "[OK] $name" -ForegroundColor Green
    $script:ok++
  } else {
    Write-Host "[FAIL] $name — $detail" -ForegroundColor Red
    $script:fail++
  }
}

function Login($email, $pass) {
  $r = Invoke-RestMethod -Uri "$api/api/auth/login" -Method Post -ContentType "application/json" `
    -Body (@{ email = $email; password = $pass } | ConvertTo-Json)
  return @{ token = $r.token; role = $r.role }
}

function AuthHdr($token) { return @{ Authorization = "Bearer $token" } }

$roles = @(
  @{ Name = "ETUDIANT"; Email = "samira.bennani@ensa.ma"; Pass = "Samira2026!" },
  @{ Name = "PROFESSEUR"; Email = "dr.elamine.hajji@ensa.ma"; Pass = "Prof2026!" },
  @{ Name = "PERSONNEL"; Email = "youssra.atti@ensa.ma"; Pass = "Youssra2026!" },
  @{ Name = "ADMIN"; Email = "admin@ensa.ma"; Pass = "admin12345" }
)

foreach ($rc in $roles) {
  Write-Host "`n--- Role $($rc.Name) ---" -ForegroundColor Yellow
  $s = Login $rc.Email $rc.Pass
  Assert "Login $($rc.Email)" ($s.token -and $s.role) "token/role"
  $rooms = Invoke-RestMethod -Uri "$api/api/rooms" -Headers (AuthHdr $s.token)
  Assert "GET /api/rooms" ($rooms.count -ge 1) "count=$($rooms.count)"
  $bookings = Invoke-RestMethod -Uri "$api/api/bookings?period=all" -Headers (AuthHdr $s.token)
  Assert "GET /api/bookings" ($null -ne $bookings.bookings) "liste"
  $prof = Invoke-RestMethod -Uri "$api/api/profile" -Headers (AuthHdr $s.token)
  Assert "GET /api/profile" ($prof.email -eq $rc.Email) $prof.email
  $notif = Invoke-RestMethod -Uri "$api/api/profile/notifications" -Headers (AuthHdr $s.token)
  Assert "GET notifications" ($null -ne $notif.items) ""
}

$adm = Login "admin@ensa.ma" "admin12345"
$dash = Invoke-RestMethod -Uri "$api/api/admin/dashboard" -Headers (AuthHdr $adm.token)
Assert "Admin dashboard" ($dash.users -ge 1) "users=$($dash.users)"
$occ = Invoke-RestMethod -Uri "$api/api/admin/occupancy" -Headers (AuthHdr $adm.token)
Assert "Occupancy SC-50" ($null -ne $occ.byBuilding) ""
$audit = Invoke-RestMethod -Uri "$api/api/admin/audit" -Headers (AuthHdr $adm.token)
Assert "Audit log" ($null -ne $audit.events) ""

$stu = Login "samira.bennani@ensa.ma" "Samira2026!"
$start = (Get-Date).AddDays(30).ToString("yyyy-MM-ddT10:00:00")
$end = (Get-Date).AddDays(30).ToString("yyyy-MM-ddT12:00:00")
$body = @{ roomId = "A-204"; start = $start; end = $end; recurring = $false } | ConvertTo-Json
try {
  $created = Invoke-RestMethod -Uri "$api/api/bookings" -Method Post -Headers (AuthHdr $stu.token) -ContentType "application/json" -Body $body
  Assert "POST booking etudiant" ($true) "created"
} catch {
  $code = $_.Exception.Response.StatusCode.value__
  Assert "POST booking etudiant" ($code -eq 409) "status=$code"
}

Write-Host "`n--- Admin : salles (CRUD) ---" -ForegroundColor Yellow
$adm = Login "admin@ensa.ma" "admin12345"
$hdr = AuthHdr $adm.token
$roomId = "Z-TEST1"
$createRoom = @{
  id = $roomId
  name = "Salle test SmartCampus"
  building = "Batiment Z"
  floor = 1
  capacity = 20
  equipment = @("Wi-Fi")
  available = $true
  manager = "admin@ensa.ma"
  bookingRules = "Demo"
} | ConvertTo-Json
try {
  Invoke-RestMethod -Uri "$api/api/admin/rooms" -Method Post -Headers $hdr -ContentType "application/json" -Body $createRoom | Out-Null
  Assert "POST admin/rooms" $true ""
  $upd = $createRoom | ConvertFrom-Json
  $upd.capacity = 22
  Invoke-RestMethod -Uri "$api/api/admin/rooms/$roomId" -Method Put -Headers $hdr -ContentType "application/json" -Body ($upd | ConvertTo-Json) | Out-Null
  Assert "PUT admin/rooms" $true ""
  Invoke-RestMethod -Uri "$api/api/admin/rooms/$roomId" -Method Delete -Headers $hdr | Out-Null
  Assert "DELETE admin/rooms" $true ""
} catch {
  Assert "Admin CRUD salle" $false $_.Exception.Message
}

Write-Host "`n--- Admin : utilisateur (creer / role) ---" -ForegroundColor Yellow
$testMail = "demo.tester@ensa.ma"
try {
  $u = @{ email = $testMail; password = "DemoTest2026!"; role = "ETUDIANT" } | ConvertTo-Json
  Invoke-RestMethod -Uri "$api/api/admin/users" -Method Post -Headers $hdr -ContentType "application/json" -Body $u | Out-Null
  Assert "POST admin/users" $true ""
  Login $testMail "DemoTest2026!" | Out-Null
  Assert "Login nouvel user" $true ""
  $roleUp = @{ email = $testMail; role = "PERSONNEL" } | ConvertTo-Json
  Invoke-RestMethod -Uri "$api/api/admin/users/role" -Method Put -Headers $hdr -ContentType "application/json" -Body $roleUp | Out-Null
  Assert "PUT role utilisateur" $true ""
} catch {
  Assert "Cycle utilisateur admin" $false $_.Exception.Message
}

$health = Invoke-RestMethod -Uri "$api/api/health" -TimeoutSec 4
Assert "GET /api/health" ($health.status -eq "ok") ""

Write-Host "`n=== Resultat : $ok OK, $fail echecs ===" -ForegroundColor $(if ($fail -eq 0) { "Green" } else { "Red" })
if ($fail -gt 0) { exit 1 }