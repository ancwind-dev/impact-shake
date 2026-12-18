<#
.SYNOPSIS
    Builds the ImpactShake Java agent (java\build\impactshake-agent.jar) and tests it against the
    installed game.

.DESCRIPTION
    The agent adds a few methods to the game's zombie.iso.IsoCamera while the game loads it, so Lua can
    move the camera (see src\impactshake\Agent.java). The test (test\AgentTest.java) starts a JVM with
    the agent and the real projectzomboid.jar, then calls the new methods from Lua (the game's Kahlua).

    Needs JDK 25+ (IMPACTSHAKE_JDK, JAVA_HOME or %USERPROFILE%\tools\jdk-25): the game runs on Java 25
    and the agent uses java.lang.classfile.
    PZ_DIR overrides the game folder (default: Steam's default library).
#>
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot

$jdk = @($env:IMPACTSHAKE_JDK, $env:JAVA_HOME, (Join-Path $env:USERPROFILE 'tools\jdk-25')) |
    Where-Object { $_ -and (Test-Path -LiteralPath (Join-Path $_ 'bin\javac.exe')) } | Select-Object -First 1
if (-not $jdk) { throw 'JDK 25+ not found: set IMPACTSHAKE_JDK or JAVA_HOME' }

$pzDir = if ($env:PZ_DIR) { $env:PZ_DIR } else { 'C:\Program Files (x86)\Steam\steamapps\common\ProjectZomboid' }
$pzJar = Join-Path $pzDir 'projectzomboid.jar'
if (-not (Test-Path -LiteralPath $pzJar)) { throw "Game not found: $pzJar (set PZ_DIR)" }

$out = Join-Path $root 'build'
$classes = Join-Path $out 'classes'
if (Test-Path -LiteralPath $out) { Remove-Item -Recurse -Force -LiteralPath $out }
New-Item -ItemType Directory -Force -Path $classes | Out-Null

$sources = Get-ChildItem -LiteralPath (Join-Path $root 'src') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
# --release 25: the game's Java; class files must not be newer.
& (Join-Path $jdk 'bin\javac.exe') --release 25 -encoding UTF-8 -Xlint:all -cp $pzJar -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

$manifest = Join-Path $out 'MANIFEST.MF'
Set-Content -LiteralPath $manifest -Encoding ascii -Value "Premain-Class: impactshake.Agent`r`n"
$jar = Join-Path $out 'impactshake-agent.jar'
& (Join-Path $jdk 'bin\jar.exe') --create --file $jar --manifest $manifest -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'jar failed' }
Remove-Item -Recurse -Force -LiteralPath $classes, $manifest

# from the game folder: Kahlua reads stdlib.lua from the working directory
Push-Location -LiteralPath $pzDir
try { & (Join-Path $jdk 'bin\java.exe') "-javaagent:$jar" --enable-native-access=ALL-UNNAMED -cp $pzJar (Join-Path $root 'test\AgentTest.java') (Split-Path -Parent $root) }
finally { Pop-Location }
if ($LASTEXITCODE -ne 0) { throw 'AgentTest failed: do not install this build' }
Write-Host "Built $jar"
