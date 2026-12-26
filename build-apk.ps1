param(
    [string]$PackageName = 'br.daplauncher',
    [string]$AppLabel = 'LaunchDAP',
    [string]$OutputName = 'DAP-Launcher-debug.apk',
    [string]$VersionName = '0.1.0',
    [int]$VersionCode = 1
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

function Invoke-BuildTool {
    param([string]$Executable, [string[]]$Arguments)
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Falha em $Executable (código $LASTEXITCODE)." }
}

$project = $PSScriptRoot
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:USERPROFILE 'AppData\Local\Android\Sdk' }
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin' } else { (Get-Command javac).Source | Split-Path }
$tools = Join-Path $sdk 'build-tools\36.0.0'
$android = Join-Path $sdk 'platforms\android-36\android.jar'
$work = Join-Path $project ('app\build\manual\' + [guid]::NewGuid().ToString('N'))
$classes = Join-Path $work 'classes'
$generated = Join-Path $work 'generated'
$dex = Join-Path $work 'dex'
foreach ($dir in @($work, $classes, $generated, $dex)) { [void](New-Item -ItemType Directory -Path $dir -Force) }

$manifest = Join-Path $work 'AndroidManifest.xml'
$xml = Get-Content -LiteralPath (Join-Path $project 'app\src\main\AndroidManifest.xml') -Raw
$escapedLabel = [System.Security.SecurityElement]::Escape($AppLabel)
$xml = $xml.Replace('<manifest ', "<manifest package=`"$PackageName`" ")
$xml = $xml.Replace('android:label="LaunchDAP"', "android:label=`"$escapedLabel`"")
$xml = $xml.Replace('br.daplauncher.setup', "$PackageName.setup")
$xml = $xml.Replace('LaunchDAP · controles de mídia', "$AppLabel · controles de mídia")
Set-Content -LiteralPath $manifest -Value $xml -Encoding UTF8
$compiled = Join-Path $work 'resources.zip'
$base = Join-Path $work 'base.apk'
Invoke-BuildTool (Join-Path $tools 'aapt2.exe') @('compile','--dir',(Join-Path $project 'app\src\main\res'),'-o',$compiled)
Invoke-BuildTool (Join-Path $tools 'aapt2.exe') @('link','-I',$android,'--manifest',$manifest,'--min-sdk-version','28','--target-sdk-version','33','--version-code',[string]$VersionCode,'--version-name',$VersionName,'--java',$generated,'-o',$base,$compiled)
$sourceRoot = Join-Path $work 'source'
[void](New-Item -ItemType Directory -Path $sourceRoot -Force)
Get-ChildItem -LiteralPath (Join-Path $project 'app\src\main\java') | ForEach-Object {
    Copy-Item -LiteralPath $_.FullName -Destination $sourceRoot -Recurse -Force
}
if ($PackageName -ne 'br.daplauncher') {
    Get-ChildItem -LiteralPath $sourceRoot -Filter '*.java' -Recurse | ForEach-Object {
        $javaSource = Get-Content -LiteralPath $_.FullName -Raw
        $javaSource = $javaSource.Replace('package br.daplauncher;', "package $PackageName;")
        [System.IO.File]::WriteAllText($_.FullName, $javaSource, (New-Object System.Text.UTF8Encoding($false)))
    }
}
$sources = @(Get-ChildItem -LiteralPath $sourceRoot,$generated -Filter '*.java' -Recurse | ForEach-Object FullName)
$boot = "$android;$(Join-Path $tools 'core-lambda-stubs.jar')"
Invoke-BuildTool (Join-Path $java 'javac.exe') (@('-encoding','UTF-8','-source','8','-target','8','-Xlint:-options','-bootclasspath',$boot,'-d',$classes) + $sources)
$jar = Join-Path $work 'classes.jar'
Invoke-BuildTool (Join-Path $java 'jar.exe') @('cf',$jar,'-C',$classes,'.')
Invoke-BuildTool (Join-Path $tools 'd8.bat') @('--lib',$android,'--min-api','28','--output',$dex,$jar)
Invoke-BuildTool (Join-Path $java 'jar.exe') @('uf',$base,'-C',$dex,'classes.dex')
$aligned = Join-Path $work 'aligned.apk'
Invoke-BuildTool (Join-Path $tools 'zipalign.exe') @('-f','4',$base,$aligned)
$key = Join-Path $project 'app\build\debug.keystore'
if (-not (Test-Path -LiteralPath $key)) {
    Invoke-BuildTool (Join-Path $java 'keytool.exe') @('-genkeypair','-keystore',$key,'-storepass','android','-keypass','android','-alias','androiddebugkey','-dname','CN=Android Debug,O=Android,C=US','-keyalg','RSA','-validity','10000')
}
$outputDir = Join-Path $project 'app\build\outputs\apk\debug'
[void](New-Item -ItemType Directory -Path $outputDir -Force)
$output = Join-Path $outputDir $OutputName
Invoke-BuildTool (Join-Path $tools 'apksigner.bat') @('sign','--ks',$key,'--ks-pass','pass:android','--key-pass','pass:android','--out',$output,$aligned)
Invoke-BuildTool (Join-Path $tools 'apksigner.bat') @('verify',$output)
Write-Output "APK criado em $output"
