param(
  [string]$ToolRoot = $env:RELAYFOX_ANDROID_TOOLS,
  [string]$BuildRoot = (Join-Path $PSScriptRoot '..\..\work\tg-android-build'),
  [string]$FeedUrl = ''
)
$ErrorActionPreference = 'Stop'
if (!$ToolRoot) { throw 'Set RELAYFOX_ANDROID_TOOLS or pass -ToolRoot with the Android toolchain directory.' }
if ($FeedUrl) {
  if ($FeedUrl -notmatch '^https://raw\.githubusercontent\.com/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+/[A-Za-z0-9_./-]+\.json$') { throw 'Expected an HTTPS raw.githubusercontent.com JSON update feed' }
  $configText='package ru.andre.tgproxy; final class UpdateConfig { static final String FEED = "' + $FeedUrl + '"; }'
  [IO.File]::WriteAllText((Join-Path $PSScriptRoot 'src\ru\andre\tgproxy\UpdateConfig.java'),$configText,[Text.UTF8Encoding]::new($false))
}
$jdk = Join-Path $ToolRoot 'jdk17\jdk-17.0.20.1+1\bin'
$buildTools = Join-Path $ToolRoot 'build-tools_r35_windows\android-15'
$androidJar = Join-Path $ToolRoot 'platform-35-ext15_r01\android-35-ext15\android.jar'
$buildPath = [IO.Path]::GetFullPath($BuildRoot)
New-Item -ItemType Directory -Force -Path $buildPath, (Join-Path $buildPath 'gen'), (Join-Path $buildPath 'classes'), (Join-Path $buildPath 'dex') | Out-Null
function Invoke-Checked([string]$Executable, [string[]]$Arguments) {
  & $Executable @Arguments
  if ($LASTEXITCODE -ne 0) { throw "Build tool failed: $Executable ($LASTEXITCODE)" }
}
Invoke-Checked (Join-Path $buildTools 'aapt2.exe') @('compile','--dir',(Join-Path $PSScriptRoot 'res'),'-o',(Join-Path $buildPath 'compiled.zip'))
Invoke-Checked (Join-Path $buildTools 'aapt2.exe') @('link','-o',(Join-Path $buildPath 'resources.apk'),'-I',$androidJar,'--manifest',(Join-Path $PSScriptRoot 'AndroidManifest.xml'),'--java',(Join-Path $buildPath 'gen'),'--min-sdk-version','26','--target-sdk-version','35',(Join-Path $buildPath 'compiled.zip'))
$javaFiles = @((Get-ChildItem (Join-Path $PSScriptRoot 'src') -Recurse -Filter '*.java').FullName) + @((Get-ChildItem (Join-Path $buildPath 'gen') -Recurse -Filter '*.java').FullName)
Invoke-Checked (Join-Path $jdk 'javac.exe') (@('-encoding','UTF-8','-source','8','-target','8','-classpath',$androidJar,'-d',(Join-Path $buildPath 'classes')) + $javaFiles)
Invoke-Checked (Join-Path $jdk 'jar.exe') @('cf',(Join-Path $buildPath 'classes.jar'),'-C',(Join-Path $buildPath 'classes'),'.')
Invoke-Checked (Join-Path $jdk 'java.exe') @('-cp',(Join-Path $buildTools 'lib\d8.jar'),'com.android.tools.r8.D8','--min-api','26','--lib',$androidJar,'--output',(Join-Path $buildPath 'dex'),(Join-Path $buildPath 'classes.jar'))
Copy-Item -LiteralPath (Join-Path $buildPath 'resources.apk') -Destination (Join-Path $buildPath 'unsigned.apk') -Force
Invoke-Checked (Join-Path $jdk 'jar.exe') @('uf',(Join-Path $buildPath 'unsigned.apk'),'-C',(Join-Path $buildPath 'dex'),'classes.dex')
Invoke-Checked (Join-Path $buildTools 'zipalign.exe') @('-f','-p','4',(Join-Path $buildPath 'unsigned.apk'),(Join-Path $buildPath 'aligned.apk'))
$keyPath = Join-Path $buildPath 'personal-release.jks'
$passwordPath = Join-Path $buildPath 'signing-password.dpapi'
if (!(Test-Path -LiteralPath $keyPath)) {
  $randomBytes = New-Object byte[] 32
  $rng = [Security.Cryptography.RandomNumberGenerator]::Create(); $rng.GetBytes($randomBytes); $rng.Dispose()
  $env:TG_SIGNING_PASSWORD = [Convert]::ToBase64String($randomBytes)
  $protected = ConvertTo-SecureString $env:TG_SIGNING_PASSWORD -AsPlainText -Force | ConvertFrom-SecureString
  [IO.File]::WriteAllText($passwordPath,$protected)
  Invoke-Checked (Join-Path $jdk 'keytool.exe') @('-genkeypair','-keystore',$keyPath,'-storepass:env','TG_SIGNING_PASSWORD','-keypass:env','TG_SIGNING_PASSWORD','-alias','personal','-keyalg','RSA','-keysize','3072','-validity','10000','-dname','CN=Andre Personal Telegram Proxy')
} else {
  $securePassword = Get-Content -LiteralPath $passwordPath -Raw | ConvertTo-SecureString
  $env:TG_SIGNING_PASSWORD = [Net.NetworkCredential]::new('', $securePassword).Password
}
try {
  [xml]$manifest=Get-Content -LiteralPath (Join-Path $PSScriptRoot 'AndroidManifest.xml') -Raw
  $version=$manifest.manifest.GetAttribute('versionName','http://schemas.android.com/apk/res/android')
  $outputApk = Join-Path $PSScriptRoot ('..\Tg-proxy-'+$version+'.apk')
  Invoke-Checked (Join-Path $jdk 'java.exe') @('-jar',(Join-Path $buildTools 'lib\apksigner.jar'),'sign','--ks',$keyPath,'--ks-key-alias','personal','--ks-pass','env:TG_SIGNING_PASSWORD','--key-pass','env:TG_SIGNING_PASSWORD','--out',$outputApk,(Join-Path $buildPath 'aligned.apk'))
  Invoke-Checked (Join-Path $jdk 'java.exe') @('-jar',(Join-Path $buildTools 'lib\apksigner.jar'),'verify','--verbose',$outputApk)
  Write-Output "Built: $outputApk"
} finally { Remove-Item Env:\TG_SIGNING_PASSWORD -ErrorAction SilentlyContinue }


