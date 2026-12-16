<#
.SYNOPSIS
    Installs (or removes) the ImpactShake camera patch: a Java agent for Project Zomboid.

.DESCRIPTION
    .\install.ps1              copy impactshake-agent.jar to <game>\impactshake\ and add
                               "-javaagent:impactshake/impactshake-agent.jar" to vmArgs in
                               ProjectZomboid64.json, after every other -javaagent (such as pzopt's)
    .\install.ps1 -Uninstall   take both out again

    No game file is replaced: the agent adds a few methods to the game's IsoCamera in memory while the
    game starts (since 42.23 the game jar is signed, a replaced IsoCamera.class no longer loads).
    Every player who wants the shake needs this; a dedicated server does not.

    Only one line is added to ProjectZomboid64.json, the rest of the file stays as it is; a copy of the
    file before the change is kept as ProjectZomboid64.json.impactshake-backup.
    A Steam update or "Verify integrity of game files", and tools that rewrite this file (pzopt), may
    drop the line, or put another agent after ours: then the mod says "camera patch not installed" in
    game; run this script again (it also moves our line behind the other agents). pzopt adding its own
    -D/-XX flags after our line on every launch is fine: only the order of the agents matters.

    The jar is taken from next to this script, or from java\build after build.ps1.

    The game folder is found in every Steam library (Steam's libraryfolders.vdf). To point at it
    yourself: .\install.ps1 -GameDir "D:\Games\ProjectZomboid" (or set PZ_DIR).
    Players can simply double-click Install.bat / Uninstall.bat next to this script.
#>
param([switch]$Uninstall, [string]$GameDir)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot

trap {
    $e = $_.Exception
    while ($e.InnerException) { $e = $e.InnerException }
    if ($e -is [System.UnauthorizedAccessException]) {
        Write-Host ''
        Write-Host 'No permission to write into the game folder.' -ForegroundColor Red
        Write-Host 'Right-click Install.bat and choose "Run as administrator".' -ForegroundColor Red
    } else {
        Write-Host ''
        Write-Host "ERROR: $($_.Exception.Message)" -ForegroundColor Red
    }
    exit 1
}

# Project Zomboid folders in all Steam libraries.
function Find-GameDirs {
    $steamDirs = @()
    foreach ($key in 'HKCU:\Software\Valve\Steam', 'HKLM:\SOFTWARE\WOW6432Node\Valve\Steam', 'HKLM:\SOFTWARE\Valve\Steam') {
        try {
            $p = Get-ItemProperty -LiteralPath $key -ErrorAction Stop
            foreach ($v in @($p.SteamPath, $p.InstallPath)) { if ($v) { $steamDirs += ($v -replace '/', '\') } }
        } catch { }
    }
    $steamDirs += 'C:\Program Files (x86)\Steam', 'C:\Program Files\Steam'
    $libraries = @()
    foreach ($steam in ($steamDirs | Select-Object -Unique)) {
        $libraries += $steam
        $vdf = Join-Path $steam 'steamapps\libraryfolders.vdf'
        if (Test-Path -LiteralPath $vdf) {
            foreach ($m in [regex]::Matches([System.IO.File]::ReadAllText($vdf), '"path"\s+"([^"]+)"')) {
                $libraries += $m.Groups[1].Value -replace '\\\\', '\'
            }
        }
    }
    $libraries | Select-Object -Unique | ForEach-Object { Join-Path $_ 'steamapps\common\ProjectZomboid' } |
        Where-Object { Test-Path -LiteralPath (Join-Path $_ 'ProjectZomboid64.json') } | Select-Object -Unique
}

$pzDir = if ($GameDir) { $GameDir } elseif ($env:PZ_DIR) { $env:PZ_DIR } else { @(Find-GameDirs) | Select-Object -First 1 }
if (-not $pzDir -or -not (Test-Path -LiteralPath (Join-Path $pzDir 'ProjectZomboid64.json'))) {
    throw 'Project Zomboid (ProjectZomboid64.json) not found. Run: .\install.ps1 -GameDir "<folder with ProjectZomboid64.exe>"'
}
Write-Host "Game folder: $pzDir"
$json = Join-Path $pzDir 'ProjectZomboid64.json'

$agentDir = Join-Path $pzDir 'impactshake'
$arg = '-javaagent:impactshake/impactshake-agent.jar'
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Test-Json([string]$text) {
    try { $null = $text | ConvertFrom-Json; return $true } catch { return $false }
}

# Index of the "]" that closes the top-level "vmArgs" array (brace depth 1), or -1.
function Find-TopVmArgsEnd([string]$text) {
    $depth = 0; $inString = $false; $inArgs = $false
    for ($i = 0; $i -lt $text.Length; $i++) {
        $c = $text[$i]
        if ($inString) {
            if ($c -eq '\') { $i++ } elseif ($c -eq '"') { $inString = $false }
            continue
        }
        if ($inArgs) {
            if ($c -eq '"') { $inString = $true } elseif ($c -eq ']') { return $i }
            continue
        }
        if ($c -eq '{') { $depth++ }
        elseif ($c -eq '}') { $depth-- }
        elseif ($c -eq '"') {
            if ($depth -eq 1) {
                $m = [regex]::Match($text.Substring($i), '^"vmArgs"\s*:\s*\[')
                if ($m.Success) { $inArgs = $true; $i += $m.Length - 1; continue }
            }
            $inString = $true
        }
    }
    return -1
}

# The text without our -javaagent entry (and its comma), or $null if that would not be valid JSON.
function Remove-Arg([string]$text) {
    $quoted = '"' + [regex]::Escape($arg) + '"'
    $new = [regex]::Replace($text, ',\s*' + $quoted, '')                     # not the first entry
    if ($new -eq $text) {
        $new = [regex]::Replace($text, '[ \t]*' + $quoted + '\s*,?[ \t]*(\r?\n)?', '') # the first one
    }
    if (Test-Json $new) { return $new } else { return $null }
}

$text = [System.IO.File]::ReadAllText($json)

if ($Uninstall) {
    if ($text.Contains($arg)) {
        $new = Remove-Arg $text
        if ($null -eq $new) { throw "Could not remove the agent from $json cleanly; remove the line with $arg by hand" }
        [System.IO.File]::WriteAllText($json, $new, $utf8)
        Write-Host "Removed $arg from $json"
    }
    if (Test-Path -LiteralPath $agentDir) { Remove-Item -Recurse -Force -LiteralPath $agentDir; Write-Host "Removed $agentDir" }
    Write-Host 'ImpactShake camera patch removed'
    return
}

$jar = @((Join-Path $root 'impactshake-agent.jar'), (Join-Path $root 'build\impactshake-agent.jar')) |
    Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $jar) { throw 'impactshake-agent.jar not found: run build.ps1 first' }

New-Item -ItemType Directory -Force -Path $agentDir | Out-Null
Copy-Item -Force -LiteralPath $jar -Destination (Join-Path $agentDir 'impactshake-agent.jar')
Write-Host "Copied the agent to $agentDir"

if (-not (Test-Json $text)) { throw "$json is not valid JSON, not touching it" }
$original = $text

# Our agent must come AFTER every other -javaagent: agents transform classes in this order, and an
# agent that ships its own whole IsoCamera (pzopt does) would otherwise throw away the methods we add.
# Other arguments after ours do not matter (pzopt appends its own -D/-XX flags on every launch).
$vmArgs = @(($text | ConvertFrom-Json).vmArgs)
$ours = [Array]::IndexOf($vmArgs, $arg)
$lastOther = -1
for ($i = 0; $i -lt $vmArgs.Count; $i++) {
    if ($vmArgs[$i] -like '-javaagent:*' -and $vmArgs[$i] -ne $arg) { $lastOther = $i }
}
if ($ours -ge 0 -and $ours -gt $lastOther) {
    Write-Host "$json already has $arg after the other agents"
    Write-Host 'ImpactShake camera patch installed. Start the game through Steam as usual.'
    return
}
if ($text.Contains($arg)) {
    # There, but before another agent: take it out and add it again at the end.
    $text = Remove-Arg $text
    if ($null -eq $text) { throw "Could not move $arg to the end of vmArgs in $json; do it by hand" }
}
$end = Find-TopVmArgsEnd $text
if ($end -lt 0) { throw "No top-level vmArgs in $json; add `"$arg`" to it by hand" }
$last = $end - 1
while ($last -ge 0 -and [char]::IsWhiteSpace($text[$last])) { $last-- }
$nl = if ($text.Contains("`r`n")) { "`r`n" } else { "`n" }
$lineStart = $text.LastIndexOf("`n", [Math]::Max($last, 0)) + 1
$indent = [regex]::Match($text.Substring($lineStart), '^[ \t]*').Value
if ($text[$last] -eq '[') {
    $indent = '  '
    $new = $text.Substring(0, $last + 1) + $nl + $indent + '"' + $arg + '"' + $text.Substring($last + 1)
} else {
    $new = $text.Substring(0, $last + 1) + ',' + $nl + $indent + '"' + $arg + '"' + $text.Substring($last + 1)
}
if (-not (Test-Json $new)) { throw "Editing $json would break it; add `"$arg`" to the end of its vmArgs by hand" }
if (-not $original.Contains($arg)) { Copy-Item -Force -LiteralPath $json -Destination "$json.impactshake-backup" }
[System.IO.File]::WriteAllText($json, $new, $utf8)
Write-Host "Added $arg at the end of vmArgs in $json (backup: $json.impactshake-backup)"
Write-Host 'ImpactShake camera patch installed. Start the game through Steam as usual.'
