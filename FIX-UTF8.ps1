# Convertit les fichiers front UTF-16 (LE/BE) en UTF-8 sans BOM (pour Chrome)
$utf8 = New-Object System.Text.UTF8Encoding $false
$root = Join-Path $PSScriptRoot "frontend"
if (-not (Test-Path $root)) {
  Write-Host "Dossier frontend introuvable: $root" -ForegroundColor Red
  exit 1
}
function Test-Utf16LE([byte[]]$bytes) {
  return $bytes.Length -ge 2 -and $bytes[0] -eq 0xFF -and $bytes[1] -eq 0xFE
}
function Test-Utf16BE([byte[]]$bytes) {
  return $bytes.Length -ge 2 -and $bytes[0] -eq 0xFE -and $bytes[1] -eq 0xFF
}
function Test-Utf16LeNoBom([byte[]]$bytes) {
  return $bytes.Length -ge 4 -and $bytes[1] -eq 0 -and $bytes[3] -eq 0
}
$count = 0
Get-ChildItem $root -Recurse -File | Where-Object { $_.Extension -match '\.(html|js|css|md)$' } | ForEach-Object {
  $bytes = [System.IO.File]::ReadAllBytes($_.FullName)
  $isUtf16 = (Test-Utf16LE $bytes) -or (Test-Utf16BE $bytes) -or (Test-Utf16LeNoBom $bytes)
  if ($isUtf16) {
    $enc = [System.Text.Encoding]::Unicode
    if (Test-Utf16BE $bytes) { $enc = [System.Text.Encoding]::BigEndianUnicode }
    $text = [System.IO.File]::ReadAllText($_.FullName, $enc)
    [System.IO.File]::WriteAllText($_.FullName, $text, $utf8)
    Write-Host ("UTF-8: " + $_.FullName.Replace($root, "frontend"))
    $count++
  }
}
Write-Host "Termine. $count fichier(s) converti(s)." -ForegroundColor Green