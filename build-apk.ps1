param(
    [Parameter(Mandatory)][string]$Jdk,
    [Parameter(Mandatory)][string]$AndroidJar,
    [Parameter(Mandatory)][string]$BuildTools,
    [Parameter(Mandatory)][string]$ZxingJar,
    [ValidatePattern('^\d{1,6}(\.\d{1,6}){1,2}$')][string]$Version = '1.5',
    [ValidateRange(1,2147483647)][int]$VersionCode = 6
)

$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = (Resolve-Path -LiteralPath $Jdk).Path
$AndroidJar = (Resolve-Path -LiteralPath $AndroidJar).Path
$BuildTools = (Resolve-Path -LiteralPath $BuildTools).Path
$ZxingJar = (Resolve-Path -LiteralPath $ZxingJar).Path

function Invoke-BuildTool([string]$Executable, [string[]]$Arguments) {
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Executable exited with code $LASTEXITCODE" }
}

$project = $PSScriptRoot
$source = Join-Path $project 'app/src/main'
$build = Join-Path $project '.build'
$classes = Join-Path $build 'classes'
$testClasses = Join-Path $build 'test-classes'
$dex = Join-Path $build 'dex'
New-Item -ItemType Directory -Force $classes,$testClasses,$dex | Out-Null
$java = Join-Path $env:JAVA_HOME 'bin'
$mainSources = @(Get-ChildItem "$source/java" -Recurse -Filter '*.java' | ForEach-Object FullName)
$testSources = @("$source/java/local/tvlinks/PhonePairing.java", "$source/java/local/tvlinks/SiteLinks.java",
    "$source/java/local/tvlinks/AdRules.java", "$project/tests/PairingSmoke.java")
Invoke-BuildTool "$java/javac.exe" (@('-encoding','UTF-8','--release','17','-d',$testClasses) + $testSources)
Invoke-BuildTool "$java/java.exe" @('-ea','-Dsun.net.http.allowRestrictedHeaders=true','-cp',$testClasses,'local.tvlinks.PairingSmoke')

$manifest = (Get-Content -Raw -Encoding UTF8 "$source/AndroidManifest.xml").Replace('<manifest ', '<manifest package="local.tvlinks" ')
[IO.File]::WriteAllText("$build/AndroidManifest.xml", $manifest)
Invoke-BuildTool "$BuildTools/aapt2.exe" @('compile','--dir',"$source/res",'-o',"$build/resources.zip")
Invoke-BuildTool "$BuildTools/aapt2.exe" @('link','-I',$AndroidJar,'--manifest',"$build/AndroidManifest.xml",
    '--min-sdk-version','26','--target-sdk-version','34','--version-code',"$VersionCode",'--version-name',$Version,
    '--java',"$build/generated",'-A',"$source/assets",'-o',"$build/unsigned.apk","$build/resources.zip")
Invoke-BuildTool "$java/javac.exe" (@('-encoding','UTF-8','--release','17','-cp',"$AndroidJar;$ZxingJar",'-d',$classes,
    "$build/generated/local/tvlinks/R.java") + $mainSources)
Invoke-BuildTool "$java/jar.exe" @('--create','--file',"$build/classes.jar",'-C',$classes,'.')
Invoke-BuildTool "$BuildTools/d8.bat" @('--release','--min-api','26','--lib',$AndroidJar,'--output',$dex,"$build/classes.jar",$ZxingJar)

Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [IO.Compression.ZipFile]::Open("$build/unsigned.apk", [IO.Compression.ZipArchiveMode]::Update)
try {
    [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, "$dex/classes.dex", 'classes.dex') | Out-Null
} finally {
    $archive.Dispose()
}
Invoke-BuildTool "$BuildTools/zipalign.exe" @('-f','-p','4',"$build/unsigned.apk","$build/aligned.apk")

$keystore = "$build/tvlinks.keystore"
if (!(Test-Path -LiteralPath $keystore)) {
    Invoke-BuildTool "$java/keytool.exe" @('-genkeypair','-keystore',$keystore,'-storepass','android','-keypass','android',
        '-alias','tvlinks','-keyalg','RSA','-keysize','2048','-validity','10000','-dname','CN=TV Links Local')
}
$apk = "$project/TV-Links-$Version.apk"
Invoke-BuildTool "$BuildTools/apksigner.bat" @('sign','--ks',$keystore,'--ks-pass','pass:android','--key-pass','pass:android',
    '--v4-signing-enabled','false','--out',$apk,"$build/aligned.apk")
Invoke-BuildTool "$BuildTools/apksigner.bat" @('verify','--verbose',$apk)
Get-Item -LiteralPath $apk | Select-Object Name,Length
