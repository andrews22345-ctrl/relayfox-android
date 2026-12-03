param([Parameter(Mandatory=$true)][string]$Repository, [string]$ToolRoot = $env:RELAYFOX_ANDROID_TOOLS)
$ErrorActionPreference='Stop'
if ($Repository -notmatch '^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$') { throw 'Expected OWNER/REPOSITORY' }
$feed='https://raw.githubusercontent.com/'+$Repository+'/main/update.json'
& (Join-Path $PSScriptRoot 'build.ps1') -FeedUrl $feed -ToolRoot $ToolRoot
[xml]$manifest=Get-Content -LiteralPath (Join-Path $PSScriptRoot 'AndroidManifest.xml') -Raw
$version=$manifest.manifest.GetAttribute('versionName','http://schemas.android.com/apk/res/android')
$code=[int]$manifest.manifest.GetAttribute('versionCode','http://schemas.android.com/apk/res/android')
$name='Tg-proxy-'+$version+'.apk'
$apk=Join-Path $PSScriptRoot ('..\'+$name)
$release=Join-Path $PSScriptRoot '..\github-release'
New-Item -ItemType Directory -Force -Path $release | Out-Null
Copy-Item -LiteralPath $apk -Destination (Join-Path $release $name) -Force
$info=[ordered]@{versionCode=$code;versionName=$version;apkUrl=('https://raw.githubusercontent.com/'+$Repository+'/main/releases/v'+$version+'/'+$name);sha256=(Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()}
$info | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $release 'update.json') -Encoding utf8NoBOM
Compress-Archive -Path (Join-Path $PSScriptRoot '*') -DestinationPath (Join-Path $release ('source-'+$version+'.zip')) -Force
Write-Output 'Local release prepared. No files have been published to GitHub.'
Write-Output $release


