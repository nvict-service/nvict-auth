# Maakt het pakket voor de Microsoft Store (MSIX) uit de map die ":desktop:createDistributable" oplevert.
# Het pakket is niet ondertekend: dat doet de Store na de certificering.
#   powershell -ExecutionPolicy Bypass -File msix\build.ps1 -Version 1.0.14 -Out out\NVictAuth-1.0.14.msix
param(
    [Parameter(Mandatory = $true)][string]$Version,
    [Parameter(Mandatory = $true)][string]$Out
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$app = Join-Path $root 'desktop\build\compose\binaries\main\app\NVict Auth'
if (-not (Test-Path (Join-Path $app 'NVict Auth.exe'))) { throw "Programmamap niet gevonden: $app" }

# Gereedschap uit de Windows SDK (nieuwste versie)
$kits = Join-Path ${env:ProgramFiles(x86)} 'Windows Kits\10\bin'
$sdk = Get-ChildItem $kits -Directory | Where-Object { Test-Path (Join-Path $_.FullName 'x64\makeappx.exe') } |
    Sort-Object Name -Descending | Select-Object -First 1
if (-not $sdk) { throw 'makeappx.exe niet gevonden (Windows SDK)' }
$makeappx = Join-Path $sdk.FullName 'x64\makeappx.exe'
$makepri = Join-Path $sdk.FullName 'x64\makepri.exe'

$id = @{}
Get-Content (Join-Path $PSScriptRoot 'identity.properties') | Where-Object { $_ -match '^\s*[^#].*=' } | ForEach-Object {
    $k, $v = $_ -split '=', 2
    $id[$k.Trim()] = $v.Trim()
}

$stage = Join-Path $root 'build\msix'
if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
New-Item $stage -ItemType Directory | Out-Null
Copy-Item (Join-Path $app '*') $stage -Recurse
Copy-Item (Join-Path $PSScriptRoot 'Assets') (Join-Path $stage 'Assets') -Recurse

# De Store wil vier getallen en het laatste moet 0 zijn
$manifest = Get-Content (Join-Path $PSScriptRoot 'AppxManifest.xml') -Raw -Encoding UTF8
$manifest = $manifest.Replace('${IDENTITY_NAME}', $id['identity_name']).Replace('${PUBLISHER}', $id['publisher'])
$manifest = $manifest.Replace('${PUBLISHER_DISPLAY_NAME}', $id['publisher_display_name']).Replace('${DISPLAY_NAME}', $id['display_name'])
$manifest = $manifest.Replace('${VERSION}', "$Version.0")
[System.IO.File]::WriteAllText((Join-Path $stage 'AppxManifest.xml'), $manifest, (New-Object System.Text.UTF8Encoding($false)))

# Index van de pictogrammen in alle maten (resources.pri)
$config = Join-Path $root 'build\priconfig.xml'
if (Test-Path $config) { Remove-Item $config -Force }
& $makepri createconfig /cf $config /dq nl-NL /o
if ($LASTEXITCODE -ne 0) { throw 'makepri createconfig mislukt' }
& $makepri new /pr $stage /cf $config /mn (Join-Path $stage 'AppxManifest.xml') /of (Join-Path $stage 'resources.pri') /o
if ($LASTEXITCODE -ne 0) { throw 'makepri new mislukt' }

$target = if ([System.IO.Path]::IsPathRooted($Out)) { $Out } else { Join-Path $root $Out }
& $makeappx pack /d $stage /p $target /o
if ($LASTEXITCODE -ne 0) { throw 'makeappx pack mislukt' }
Write-Host "Opgeslagen: $target"
