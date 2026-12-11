$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
function Fix-Utf16($path) {
  $bytes = [IO.File]::ReadAllBytes($path)
  if ($bytes.Length -lt 2) { return }
  if ($bytes[0] -eq 0xFF -and $bytes[1] -eq 0xFE) { $text = [Text.Encoding]::Unicode.GetString($bytes) }
  elseif ($bytes[1] -eq 0x00 -and $bytes[0] -lt 0x80) { $text = [Text.Encoding]::Unicode.GetString($bytes) }
  else { return }
  [IO.File]::WriteAllText($path, $text, [Text.UTF8Encoding]::new($false))
  Write-Host "OK $path"
}
Get-ChildItem $root -Recurse -Include *.html,*.js,*.css | ForEach-Object { Fix-Utf16 $_.FullName }