<#
.SYNOPSIS
    Copies ImpactShake into the game's mod folders.

.DESCRIPTION
    .\deploy.ps1             copy mod\ to %USERPROFILE%\Zomboid\mods\ImpactShake for testing
    .\deploy.ps1 -Workshop   stage it in %USERPROFILE%\Zomboid\Workshop\ImpactShake for upload
                             (with the agent jar, Install.bat/Uninstall.bat and install.ps1 in Contents\mods\ImpactShake\camera-patch)

    The game loads mods from BOTH Zomboid\mods and Zomboid\Workshop\*\Contents\mods, and two copies of
    the same mod id conflict. Each mode therefore removes the other copy.

    The Lua is checked first with the game's own compiler (tools\LuaCheck.java).
    The camera patch (Java agent) is separate: java\build.ps1, then java\install.ps1.

    PZ_USER_DIR overrides the Zomboid user folder (default: %USERPROFILE%\Zomboid), PZ_DIR the game.
#>
param([switch]$Workshop)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$modId = 'ImpactShake'
$src = Join-Path $root 'mod'
$userDir = if ($env:PZ_USER_DIR) { $env:PZ_USER_DIR } else { Join-Path $env:USERPROFILE 'Zomboid' }

function Mirror([string]$from, [string]$to) {
    New-Item -ItemType Directory -Force -Path $to | Out-Null
    robocopy $from $to /MIR /NJH /NJS /NFL /NDL /NP /XF .keep | Out-Null
    if ($LASTEXITCODE -ge 8) { throw "robocopy failed ($LASTEXITCODE): $from -> $to" }
    $global:LASTEXITCODE = 0
}

$jdk = @($env:IMPACTSHAKE_JDK, $env:JAVA_HOME, (Join-Path $env:USERPROFILE 'tools\jdk-25')) |
    Where-Object { $_ -and (Test-Path -LiteralPath (Join-Path $_ 'bin\java.exe')) } | Select-Object -First 1
$pzDir = if ($env:PZ_DIR) { $env:PZ_DIR } else { 'C:\Program Files (x86)\Steam\steamapps\common\ProjectZomboid' }
$pzJar = Join-Path $pzDir 'projectzomboid.jar'
if ($jdk -and (Test-Path -LiteralPath $pzJar)) {
    & (Join-Path $jdk 'bin\java.exe') -cp $pzJar (Join-Path $root 'tools\LuaCheck.java') (Join-Path $src '42\media\lua') (Join-Path $root 'tools\lua-globals.txt')
    if ($LASTEXITCODE -ne 0) { throw 'Lua check failed, nothing was copied' }
} else {
    Write-Warning 'Lua check skipped: JDK 25+ or projectzomboid.jar not found'
}

$local = Join-Path $userDir "mods\$modId"
$wsItem = Join-Path $userDir "Workshop\$modId"

if ($Workshop) {
    $jar = Join-Path $root 'java\build\impactshake-agent.jar'
    if (-not (Test-Path -LiteralPath $jar)) { throw 'Run java\build.ps1 first: the Workshop copy carries the agent' }
    if (Test-Path -LiteralPath $local) { Remove-Item -Recurse -Force -LiteralPath $local; Write-Host "Removed local copy $local" }
    $dest = Join-Path $wsItem "Contents\mods\$modId"
    Mirror $src $dest
    $patch = Join-Path $dest 'camera-patch'
    New-Item -ItemType Directory -Force -Path $patch | Out-Null
    Copy-Item -Force -LiteralPath $jar, (Join-Path $root 'java\install.ps1'), (Join-Path $root 'java\Install.bat'), (Join-Path $root 'java\Uninstall.bat') -Destination $patch
    foreach ($f in @('workshop.txt', 'preview.png')) {
        $file = Join-Path $root "workshop\$f"
        if (Test-Path -LiteralPath $file) { Copy-Item -Force -LiteralPath $file -Destination $wsItem }
        else { Write-Warning "workshop\$f is missing" }
    }
    Write-Host "Staged for upload in $wsItem"
} else {
    if (Test-Path -LiteralPath $wsItem) { Remove-Item -Recurse -Force -LiteralPath $wsItem; Write-Host "Removed staged Workshop copy $wsItem" }
    Mirror $src $local
    Write-Host "Deployed to $local"
}
