$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
function New-DemoValue {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return [Convert]::ToBase64String($bytes)
}
if (!(Test-Path '.env.demo')) {
    "DB_PASSWORD=$(New-DemoValue)`nSMARTCAMPUS_JWT_SECRET=$(New-DemoValue)" | Set-Content .env.demo -Encoding ascii
}
docker compose -p campusdemo --env-file .env.demo up -d --build --wait --wait-timeout 210
if ($LASTEXITCODE -ne 0) { throw 'Verifier Docker Desktop et les logs du projet campusdemo.' }
$port = if ($env:CAMPUS_PORT) { $env:CAMPUS_PORT } else { '8090' }
$url = "http://127.0.0.1:$port"
if ((Invoke-RestMethod "$url/api/health").status -ne 'ok') { throw 'API indisponible' }
Start-Process "$url/index.html"
