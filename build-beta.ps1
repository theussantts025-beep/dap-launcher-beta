$ErrorActionPreference = 'Stop'
$project = $PSScriptRoot
& (Join-Path $project 'build-apk.ps1') `
    -PackageName 'br.daplauncher.beta' `
    -AppLabel 'LaunchDAP' `
    -OutputName 'LaunchDAP-Beta-0.0.2.apk' `
    -VersionName '0.0.2' `
    -VersionCode 3
if ($LASTEXITCODE -and $LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
