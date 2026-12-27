[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $Runtime,
    [string] $Mod = 'build/libs/taczmanhunt-0.6.0.jar',
    [string] $Tacz = 'libs/official/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar',
    [string] $Output = 'dist/0.6.0/TaCZ Manhunt-Server-0.6.0.zip'
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$root = Split-Path $PSScriptRoot -Parent
$runtimeRoot = (Resolve-Path -LiteralPath $Runtime).Path
$target = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Output)
if ([IO.Path]::GetExtension($target) -ne '.zip') { throw 'Expected .zip output' }
if ([IO.Path]::GetDirectoryName($target) -eq [IO.Path]::Combine($root, 'dist')) {
    throw 'The dist root contains the 0.1.0 release. Choose dist/0.6.0/ for new builds.'
}
$modPath = (Resolve-Path -LiteralPath $Mod).Path
$addon = [IO.Compression.ZipFile]::OpenRead($modPath)
try {
    $reader = [IO.StreamReader]::new($addon.GetEntry('META-INF/neoforge.mods.toml').Open())
    try { $metadata = $reader.ReadToEnd() } finally { $reader.Dispose() }
    if ($metadata -cnotmatch '(?m)^modId\s*=\s*"taczmanhunt"\s*$' -or
        $metadata -cnotmatch '(?m)^version\s*=\s*"0\.6\.0"\s*$' -or !$addon.GetEntry('dev/manhunt/Manhunt.class')) {
        throw 'Expected TaCZ Manhunt 0.6.0.'
    }
} finally { $addon.Dispose() }
if ((Get-FileHash -Algorithm SHA512 -LiteralPath $Tacz).Hash -ne 'f234fc10d5b36f32a0b3aabbfeb0d3e0e749cebf558e5115356d009622274d6a558933e3d386005cb251ac637eb103a0c072a952dec5399ed1a1d554ada1bf40') { throw 'Mismatched TaCZ' }

# The allowlist is derived from both NeoForge launch profiles. Do not copy an installed world.
$entries = [ordered]@{}
$neoforge = 'libraries/net/neoforged/neoforge/21.1.268'
foreach ($os in @('win','unix')) {
    $profile = "$neoforge/$($os)_args.txt"
    $entries[$profile] = "$runtimeRoot/$profile"
    foreach ($match in [regex]::Matches([IO.File]::ReadAllText($entries[$profile]), 'libraries/[A-Za-z0-9_./+-]+\.jar')) {
        $entryName = $match.Value
        if ($entryName.Contains('..')) { throw 'Unsafe runtime entry' }
        $entries[$entryName] = "$runtimeRoot/$entryName"
    }
}
foreach ($entryName in @("$neoforge/neoforge-21.1.268-server.jar", "$neoforge/neoforge-21.1.268-universal.jar",
    'libraries/net/minecraft/server/1.21.1-20240808.144430/server-1.21.1-20240808.144430-srg.jar',
    'libraries/net/minecraft/server/1.21.1-20240808.144430/server-1.21.1-20240808.144430-extra.jar')) {
    $entries[$entryName] = "$runtimeRoot/$entryName"
}
foreach ($entryName in @('Start.bat','start.sh','Arena.java','user_jvm_args.txt','server.properties','config/taczmanhunt-server.toml')) {
    $entries[$entryName] = "$root/server/$entryName"
}
$entries['README.md'] = "$root/docs/SERVER.md"
$entries['SETTINGS.md'] = "$root/docs/SETTINGS.md"
$entries['ARSENAL.md'] = "$root/docs/ARSENAL.md"
$entries['ATTACHMENTS.md'] = "$root/docs/ATTACHMENTS.md"
$entries['mods/taczmanhunt-0.6.0.jar'] = $modPath
$entries['mods/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar'] = (Resolve-Path -LiteralPath $Tacz).Path
New-Item -ItemType Directory -Force -Path (Split-Path $target -Parent) | Out-Null
$staged = $target + '.' + [guid]::NewGuid().ToString('N') + '.partial'
$zip = [IO.Compression.ZipFile]::Open($staged,'Create')
try {
    foreach ($name in $entries.Keys) {
        $item = $zip.CreateEntry($name, [IO.Compression.CompressionLevel]::NoCompression)
        $item.LastWriteTime = [DateTimeOffset]::new(2000, 1, 1, 0, 0, 0, [TimeSpan]::Zero)
        $source = [IO.File]::OpenRead($entries[$name])
        $sink = $item.Open()
        try { $source.CopyTo($sink) } finally { $source.Dispose(); $sink.Dispose() }
    }
} finally { $zip.Dispose() }
$zip = [IO.Compression.ZipFile]::OpenRead($staged)
try {
    if ($zip.Entries.Count -ne $entries.Count -or $entries.Count -lt 80) { throw 'Invalid runtime' }
    foreach ($name in $entries.Keys) {
        $stream = $zip.GetEntry($name).Open()
        try { $digest = (Get-FileHash -InputStream $stream -Algorithm SHA256).Hash } finally { $stream.Dispose() }
        if ($digest -ne (Get-FileHash -Algorithm SHA256 -LiteralPath $entries[$name]).Hash) { throw "Corrupt file: $name" }
    }
} finally { $zip.Dispose() }
Move-Item -LiteralPath $staged -Destination $target -Force
Write-Output "Verified $($entries.Count) entries"
Get-FileHash -Algorithm SHA256 -LiteralPath $target | Format-List
