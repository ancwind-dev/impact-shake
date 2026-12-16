<#
.SYNOPSIS
    Makes the release archive for GitHub Releases: dist\ImpactShake-v<version>.zip

.DESCRIPTION
    Builds and tests the agent (java\build.ps1), checks the Lua, then packs:

        ImpactShake\              the mod, to copy into %USERPROFILE%\Zomboid\mods
        camera-patch\             Install.bat, Uninstall.bat, install.ps1, impactshake-agent.jar
        HOW-TO-INSTALL.txt        short instructions (RU/EN)

    The version comes from modversion in mod\42\mod.info.
    Upload the zip to a GitHub release by hand (Releases -> Draft a new release).
#>
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot

$version = (Select-String -LiteralPath (Join-Path $root 'mod\42\mod.info') -Pattern '^modversion=(.+)$').Matches[0].Groups[1].Value.Trim()
if (-not $version) { throw 'modversion missing in mod\42\mod.info' }

& (Join-Path $root 'java\build.ps1')
if ($LASTEXITCODE -ne 0) { throw 'java\build.ps1 failed' }

$jdk = @($env:IMPACTSHAKE_JDK, $env:JAVA_HOME, (Join-Path $env:USERPROFILE 'tools\jdk-25')) |
    Where-Object { $_ -and (Test-Path -LiteralPath (Join-Path $_ 'bin\java.exe')) } | Select-Object -First 1
$pzDir = if ($env:PZ_DIR) { $env:PZ_DIR } else { 'C:\Program Files (x86)\Steam\steamapps\common\ProjectZomboid' }
& (Join-Path $jdk 'bin\java.exe') -cp (Join-Path $pzDir 'projectzomboid.jar') (Join-Path $root 'tools\LuaCheck.java') (Join-Path $root 'mod\42\media\lua') (Join-Path $root 'tools\lua-globals.txt')
if ($LASTEXITCODE -ne 0) { throw 'Lua check failed' }

$dist = Join-Path $root 'dist'
$stage = Join-Path $dist "ImpactShake-v$version"
if (Test-Path -LiteralPath $stage) { Remove-Item -Recurse -Force -LiteralPath $stage }
New-Item -ItemType Directory -Force -Path $stage | Out-Null

robocopy (Join-Path $root 'mod') (Join-Path $stage 'ImpactShake') /MIR /NJH /NJS /NFL /NDL /NP /XF .keep | Out-Null
if ($LASTEXITCODE -ge 8) { throw "robocopy failed ($LASTEXITCODE)" }
$global:LASTEXITCODE = 0

$patch = Join-Path $stage 'camera-patch'
New-Item -ItemType Directory -Force -Path $patch | Out-Null
Copy-Item -LiteralPath (Join-Path $root 'java\build\impactshake-agent.jar'), (Join-Path $root 'java\install.ps1'),
    (Join-Path $root 'java\Install.bat'), (Join-Path $root 'java\Uninstall.bat') -Destination $patch
Copy-Item -LiteralPath (Join-Path $root 'release\HOW-TO-INSTALL.txt') -Destination $stage

$zip = Join-Path $dist "ImpactShake-v$version.zip"
if (Test-Path -LiteralPath $zip) { Remove-Item -Force -LiteralPath $zip }
# Not Compress-Archive: in Windows PowerShell 5.1 it writes "\" into entry names, which 7-Zip,
# macOS and Linux unpack wrongly. Entries here use "/", and empty folders (mod\common, required
# by Build 42) get their own entry.
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::Open($zip, [System.IO.Compression.ZipArchiveMode]::Create)
try {
    Get-ChildItem -LiteralPath $stage -Recurse -Force | Sort-Object FullName | ForEach-Object {
        $name = $_.FullName.Substring($stage.Length + 1).Replace('\', '/')
        if ($_.PSIsContainer) {
            if (-not (Get-ChildItem -LiteralPath $_.FullName -Force)) { $null = $archive.CreateEntry("$name/") }
        } else {
            $null = [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $_.FullName, $name, [System.IO.Compression.CompressionLevel]::Optimal)
        }
    }
} finally { $archive.Dispose() }
Remove-Item -Recurse -Force -LiteralPath $stage
Write-Host "Release archive: $zip"
