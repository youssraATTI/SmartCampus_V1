$ErrorActionPreference = "Stop"
$tf = "C:\Users\poste\Downloads\terraform_1.10.5_windows_amd64\terraform.exe"
function Run-Tf {
    param([string[]]$TfArgs)
    $p = Start-Process -FilePath $tf -ArgumentList $TfArgs -Wait -NoNewWindow -PassThru
    if ($p.ExitCode -ne 0) { exit $p.ExitCode }
}
if (-not (Test-Path $tf)) {
    Write-Host "terraform.exe introuvable: $tf" -ForegroundColor Red
    exit 1
}
Set-Location $PSScriptRoot
Set-Location infra\terraform
Run-Tf -TfArgs @("version")
Run-Tf -TfArgs @("init", "-input=false")
Run-Tf -TfArgs @("fmt", "-recursive")
Run-Tf -TfArgs @("validate")
Run-Tf -TfArgs @("plan", "-out=tfplan")
Write-Host ""
Write-Host "Puis apply:" -ForegroundColor Cyan
Write-Host '  Start-Process -FilePath "' + $tf + '" -ArgumentList "apply","tfplan" -Wait -NoNewWindow' -ForegroundColor Cyan