[CmdletBinding()]
param(
    [string] $Mod = 'build/libs/taczmanhunt-0.6.0.jar',
    [string] $Tacz = 'libs/official/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar',
    [string] $Output = 'dist/0.6.0/TaCZ Manhunt-0.6.0.mrpack',
    [switch] $VerifyOnly
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$mc = '1.21.1'
$neo = '21.1.268'
$taczVersion = '1.2.0-hotfix2'
# Modrinth SzzJttH8 / ynVt8gti, primary file (also CurseForge 10115790).
$taczDigest = 'f234fc10d5b36f32a0b3aabbfeb0d3e0e749cebf558e5115356d009622274d6a558933e3d386005cb251ac637eb103a0c072a952dec5399ed1a1d554ada1bf40'
$utf8 = [Text.UTF8Encoding]::new($false, $true)
$modPath = (Resolve-Path -LiteralPath $Mod).ProviderPath
$taczPath = (Resolve-Path -LiteralPath $Tacz).ProviderPath
$target = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Output)
if ([IO.Path]::GetExtension($target) -ne '.mrpack' -or $target -in @($modPath, $taczPath) -or
    [IO.Directory]::Exists($target)) { throw 'Choose a separate .mrpack output file.' }
$legacyDir = [IO.Path]::Combine((Split-Path $PSScriptRoot -Parent), 'dist')
if (!$VerifyOnly -and [IO.Path]::GetDirectoryName($target) -eq $legacyDir) {
    throw 'The dist root contains the 0.1.0 release. Choose dist/0.6.0/ for new builds.'
}

function Read-PackText($Archive, [string] $Name) {
    $entry = $Archive.GetEntry($Name)
    if (!$entry -or $entry.Length -gt 1MB) { throw "Missing or oversized $Name" }
    $reader = [IO.StreamReader]::new($entry.Open(), $utf8)
    try { $reader.ReadToEnd() } finally { $reader.Dispose() }
}

function Add-PackText($Archive, [string] $Name, [string] $Value) {
    $entry = $Archive.CreateEntry($Name)
    $entry.LastWriteTime = [DateTimeOffset]::new(2000, 1, 1, 0, 0, 0, [TimeSpan]::Zero)
    $writer = [IO.StreamWriter]::new($entry.Open(), $utf8)
    try { $writer.Write($Value) } finally { $writer.Dispose() }
}

# Only package the two explicit inputs. Never scan a player's instance.
if ((Get-FileHash -LiteralPath $taczPath -Algorithm SHA512).Hash -ne $taczDigest) {
    throw 'Expected the official, unmodified TaCZ NeoForge 1.21.1 1.2.0-hotfix2 runtime JAR.'
}
$modDigest = (Get-FileHash -LiteralPath $modPath -Algorithm SHA512).Hash.ToLowerInvariant()
$addon = [IO.Compression.ZipFile]::OpenRead($modPath)
try {
    $toml = Read-PackText $addon 'META-INF/neoforge.mods.toml'
    if ($toml -cnotmatch '(?m)^modId\s*=\s*"taczmanhunt"\s*$' -or
        $toml -cnotmatch '(?m)^version\s*=\s*"([a-zA-Z0-9][a-zA-Z0-9.+-]*)"\s*$') {
        throw 'Expected a built TaCZ Manhunt JAR with a declared version.'
    }
    $version = $Matches[1]
    if (!$VerifyOnly -and $version -cne '0.6.0') { throw 'Expected TaCZ Manhunt 0.6.0.' }
    if ($version -eq '0.6.0' -and !$addon.GetEntry('dev/manhunt/client/SettingsScreen.class')) {
        throw 'Missing the 0.6.0 settings screen.'
    }
    $ranges = @{ minecraft = "[$mc]"; neoforge = "[$neo,21.2)"; tacz = "[$taczVersion]" }
    foreach ($id in $ranges.Keys) {
        $range = [regex]::Escape($ranges[$id])
        $pattern = '(?ms)^\[\[dependencies\.taczmanhunt\]\]\s*modId\s*=\s*"' + $id +
            '"\s*type\s*=\s*"required"\s*versionRange\s*=\s*"' + $range + '"'
        if ($toml -cnotmatch $pattern) { throw "Review the pinned dependency for $id." }
    }
    foreach ($name in @('dev/manhunt/Manhunt.class', 'dev/manhunt/Arsenal.class',
            'dev/manhunt/HuntServer.class', 'dev/manhunt/client/ManhuntClient.class',
            'assets/taczmanhunt/lang/zh_cn.json', 'assets/taczmanhunt/lang/en_us.json')) {
        if (!$addon.GetEntry($name)) { throw "Incomplete Manhunt JAR. Missing $name" }
    }
    foreach ($entry in $addon.Entries) {
        if ($entry.Name -and $entry.FullName -cnotmatch '^(META-INF/(MANIFEST\.MF|neoforge\.mods\.toml)|pack\.mcmeta|dev/manhunt/(client/)?[\w$]+\.class|assets/taczmanhunt/lang/(zh_cn|en_us)\.json|assets/taczmanhunt/textures/entity/(hunter|runner)\.png)$') {
            throw "Unexpected file in the addon JAR. Review before packaging: $($entry.FullName)"
        }
    }
} finally { $addon.Dispose() }

$modEntry = "overrides/mods/taczmanhunt-$version.jar"
$taczEntry = "overrides/mods/tacz-neoforge-$mc-$taczVersion.jar"
$noticeEntry = 'overrides/TaCZ-Manhunt-NOTICE.txt'
$spec = [ordered]@{
    formatVersion = 1
    game = 'minecraft'
    versionId = $version
    name = 'TaCZ Manhunt'
    summary = 'Press B to join a side and select a kit. Requires a matching server.'
    files = @()
    dependencies = [ordered]@{ minecraft = $mc; neoforge = $neo }
}
$manifest = $spec | ConvertTo-Json -Depth 4
$notice = @"
TaCZ Manhunt $version | Minecraft $mc | NeoForge $neo | Java 21
Press B for teams, loadouts, supplies and results.
TaCZ Manhunt is an independent addon. GPL-3.0-only. SHA-512: $modDigest

Original TaCZ $taczVersion JAR, unchanged. Personal use package.
Serene Wave Studio | Timeless Squad | NeoForge contributors MUKSC/TACZ-1.21.1
Upstream license declaration: GPL3 / CC BY-NC-ND 4.0
Release: https://modrinth.com/mod/timeless-and-classics-zero/version/ynVt8gti
Source: https://github.com/MCModderAnchor/TACZ/tree/3d994ee93683a0e6f6234bb07b49bd1fb26e26a2
SHA-512: $taczDigest
"@
$notice = $notice.Replace("`r`n", "`n")

function Test-ManhuntPack([string] $File) {
    $zip = [IO.Compression.ZipFile]::OpenRead($File)
    try {
        $index = Read-PackText $zip 'modrinth.index.json' | ConvertFrom-Json
        if ($zip.Entries.Count -ne 4 -or $index.formatVersion -ne 1 -or $index.game -cne 'minecraft' -or
            $index.versionId -cne $version -or $index.name -cne $spec.name -or $index.summary -cne $spec.summary -or
            @(Get-Member -InputObject $index -MemberType NoteProperty).Count -ne $spec.Count -or
            $index.files -isnot [array] -or $index.files.Count -ne 0 -or
            $index.dependencies.minecraft -cne $mc -or $index.dependencies.neoforge -cne $neo -or
            @(Get-Member -InputObject $index.dependencies -MemberType NoteProperty).Count -ne 2 -or
            (Read-PackText $zip $noticeEntry) -cne $notice) { throw 'Invalid mrpack layout, dependencies or notice.' }
        foreach ($pair in @(@($modEntry, $modDigest), @($taczEntry, $taczDigest))) {
            $stream = $zip.GetEntry($pair[0]).Open()
            try {
                if ((Get-FileHash -InputStream $stream -Algorithm SHA512).Hash -ne $pair[1]) {
                    throw "JAR checksum mismatch: $($pair[0])"
                }
            } finally { $stream.Dispose() }
        }
    } finally { $zip.Dispose() }
}

if ($VerifyOnly) {
    Test-ManhuntPack $target
} else {
    $folder = [IO.Path]::GetDirectoryName($target)
    [void][IO.Directory]::CreateDirectory($folder)
    $temp = [IO.Path]::Combine($folder, [IO.Path]::GetRandomFileName())
    $zip = [IO.Compression.ZipFile]::Open($temp, [IO.Compression.ZipArchiveMode]::Create)
    try {
        try {
            Add-PackText $zip 'modrinth.index.json' $manifest
            Add-PackText $zip $noticeEntry $notice
            foreach ($pair in @(@($modPath, $modEntry), @($taczPath, $taczEntry))) {
                $entry = $zip.CreateEntry($pair[1], [IO.Compression.CompressionLevel]::NoCompression)
                $entry.LastWriteTime = [DateTimeOffset]::new(2000, 1, 1, 0, 0, 0, [TimeSpan]::Zero)
                $dest = $entry.Open()
                try {
                    $source = [IO.File]::OpenRead($pair[0])
                    try { $source.CopyTo($dest) } finally { $source.Dispose() }
                } finally { $dest.Dispose() }
            }
        } finally { $zip.Dispose() }
        Test-ManhuntPack $temp
        Move-Item -LiteralPath $temp -Destination $target -Force
    } finally {
        if ([IO.File]::Exists($temp)) { [IO.File]::Delete($temp) }
    }
}
Get-FileHash -LiteralPath $target -Algorithm SHA256 | Format-List
