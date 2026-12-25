[CmdletBinding()]
param([string] $Dist = 'dist')
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
Add-Type -AssemblyName System.IO.Compression.FileSystem
$ta = 'tacz-neoforge-1.21.1-1.2.0-hotfix2.jar'
$mod = 'taczmanhunt-0.1.0.jar'
$root = (Resolve-Path -LiteralPath $Dist).Path
$expected = @{
    $ta = 'B7E1CE718AE38D62FA20D50708038265128350C1F9B363C21CA084613C8D6CE1'
    $mod = (Get-FileHash -Algorithm SHA256 -LiteralPath "$root/$mod").Hash
}
$client = [IO.Compression.ZipFile]::OpenRead("$root/TaCZ Manhunt-0.1.0.mrpack")
$server = [IO.Compression.ZipFile]::OpenRead("$root/TaCZ Manhunt-Server-0.1.0.zip")
try {
    foreach ($zip in @($client,$server)) {
        $prefix = if ($zip -eq $client) { 'overrides/mods/' } else { 'mods/' }
        $keys = @($zip.Entries | ForEach-Object FullName)
        if (@($keys | Where-Object { $_.StartsWith($prefix) }).Count -ne 2) { throw "Unexpected mods" }
        if ($keys -match '(^/|\\|(^|/)\.\.(/|$)|(^|/)(eula\.txt|saves|logs|playerdata|ops\.json|whitelist\.json|usercache\.json)(/|$))') {
            throw "Unsafe or private archive entry"
        }
        foreach ($name in $expected.Keys) {
            $stream = $zip.GetEntry($prefix + $name).Open()
            try { $hash = (Get-FileHash -InputStream $stream -Algorithm SHA256).Hash } finally { $stream.Dispose() }
            if ($hash -ne $expected[$name]) { throw "Inconsistent mod $name" }
            Write-Output "OK  $prefix$name  $hash"
        }
    }
    $reader = [IO.StreamReader]::new($client.GetEntry('modrinth.index.json').Open())
    try { $info = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
    if ($info.dependencies.neoforge -ne '21.1.268' -or $info.dependencies.minecraft -ne '1.21.1' -or
        $info.formatVersion -ne 1 -or $client.Entries.Count -ne 4) { throw "Unexpected client metadata" }
    foreach ($file in @('start.sh','Start.bat','Arena.java','config/taczmanhunt-server.toml','server.properties','README.md',
        'libraries/net/neoforged/neoforge/21.1.268/unix_args.txt','libraries/net/neoforged/neoforge/21.1.268/win_args.txt')) {
        if (!$server.GetEntry($file)) { throw "Missing $file" }
    }
    Write-Output 'OK  Metadata, launch scripts and package boundaries'
} finally { $client.Dispose(); $server.Dispose() }
