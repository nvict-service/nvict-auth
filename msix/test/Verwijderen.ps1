# Haalt het testpakket van NVict Auth en het testcertificaat weer van deze pc.
$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
Get-AppxPackage | Where-Object { $_.Name -like '*NVictAuth*' -and $_.SignatureKind -eq 'Developer' } | ForEach-Object {
    Write-Host ('Pakket verwijderen: ' + $_.PackageFullName)
    Remove-AppxPackage -Package $_.PackageFullName
}
$cer = Join-Path $here 'NVictAuth-test.cer'
if (Test-Path $cer) {
    $thumb = (New-Object System.Security.Cryptography.X509Certificates.X509Certificate2($cer)).Thumbprint
    Write-Host 'Het testcertificaat wordt verwijderd (Windows vraagt om toestemming)...'
    $remove = "Remove-Item 'Cert:\LocalMachine\TrustedPeople\$thumb' -ErrorAction SilentlyContinue"
    Start-Process powershell -Verb RunAs -Wait -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-Command', $remove
}
Write-Host 'Klaar.'
Read-Host 'Druk op Enter om te sluiten'
