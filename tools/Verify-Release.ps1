[CmdletBinding()]
param(
    [string] $Dist = 'dist/0.6.0',
    [ValidateSet('0.1.0','0.2.0','0.2.1','0.3.0','0.3.1','0.4.0','0.5.0','0.5.1','0.6.0')][string] $Version = '0.6.0'
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
Add-Type -AssemblyName System.IO.Compression.FileSystem
function Read-ReleaseText([IO.Compression.ZipArchive]$Zip, [string]$Entry) {
    $reader = [IO.StreamReader]::new($Zip.GetEntry($Entry).Open(), [Text.Encoding]::UTF8)
    try { return $reader.ReadToEnd() } finally { $reader.Dispose() }
}
$ta = 'tacz-neoforge-1.21.1-1.2.0-hotfix2.jar'
$mod = "taczmanhunt-$Version.jar"
$root = (Resolve-Path -LiteralPath $Dist).Path
$addon = [IO.Compression.ZipFile]::OpenRead("$root/$mod")
try {
    $metadata = Read-ReleaseText $addon 'META-INF/neoforge.mods.toml'
    if ($metadata -cnotmatch '(?m)^modId\s*=\s*"taczmanhunt"\s*$' -or
        $metadata -cnotmatch ('(?m)^version\s*=\s*"' + [regex]::Escape($Version) + '"\s*$')) {
        throw "Wrong addon metadata. Expected TaCZ Manhunt $Version."
    }
    if ($Version -ne '0.1.0' -and !$addon.GetEntry('dev/manhunt/client/SettingsScreen.class')) {
        throw 'Missing the settings screen.'
    }
    if ($Version -in @('0.5.0','0.5.1','0.6.0')) {
        foreach ($class in @('BotCover','BotLoadout','BotTerrain','client/LocalPlans')) {
            if (!$addon.GetEntry("dev/manhunt/$class.class")) { throw "Missing class $class" }
        }
    }
    if ($Version -in @('0.4.0','0.5.0','0.5.1','0.6.0')) {
        foreach ($class in @('BotSquad','HuntBot','BotBrain','BotGun','BotMiner','client/BotRenderer')) {
            if (!$addon.GetEntry("dev/manhunt/$class.class")) { throw "Missing bot class $class" }
        }
        foreach ($role in 'hunter','runner') {
            if (!$addon.GetEntry("assets/taczmanhunt/textures/entity/$role.png")) { throw "Missing bot skin $role" }
        }
    }
    if ($Version -in @('0.3.0','0.3.1','0.4.0','0.5.0','0.5.1','0.6.0')) {
        foreach ($class in @('ArmsMarket', 'Catalog', 'MobRewards', 'client/OfferRow')) {
            if (!$addon.GetEntry("dev/manhunt/$class.class")) { throw "Missing shop class $class" }
        }
    }
    if ($Version -ne '0.1.0') {
        $zh = Read-ReleaseText $addon 'assets/taczmanhunt/lang/zh_cn.json' | ConvertFrom-Json -AsHashtable
        $en = Read-ReleaseText $addon 'assets/taczmanhunt/lang/en_us.json' | ConvertFrom-Json -AsHashtable
        if (Compare-Object @($zh.Keys) @($en.Keys) -CaseSensitive) { throw 'Missing UI translations' }
        foreach ($key in $zh.Keys) {
            # Languages can have different numbers of literal percent signs.
            $cnFormat = [regex]::Matches($zh[$key].Replace('%%',''), '%[sd]') | ForEach-Object Value
            $usFormat = [regex]::Matches($en[$key].Replace('%%',''), '%[sd]') | ForEach-Object Value
            if (($cnFormat -join '') -cne ($usFormat -join '')) { throw "Translation arguments differ for $key" }
        }
    }
} finally { $addon.Dispose() }
$expected = @{
    $ta = 'B7E1CE718AE38D62FA20D50708038265128350C1F9B363C21CA084613C8D6CE1'
    $mod = (Get-FileHash -Algorithm SHA256 -LiteralPath "$root/$mod").Hash
}
$client = [IO.Compression.ZipFile]::OpenRead("$root/TaCZ Manhunt-$Version.mrpack")
$server = [IO.Compression.ZipFile]::OpenRead("$root/TaCZ Manhunt-Server-$Version.zip")
try {
    foreach ($zip in @($client,$server)) {
        $prefix = if ($zip -eq $client) { 'overrides/mods/' } else { 'mods/' }
        $keys = @($zip.Entries | ForEach-Object FullName)
        if ($keys -match '(^|/)taczmanhunt-plans\.json') { throw 'Private presets in distribution' }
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
        $info.formatVersion -ne 1 -or $info.versionId -cne $Version -or $info.files.Count -ne 0 -or
        $client.Entries.Count -ne 4) { throw "Unexpected client metadata" }
    foreach ($file in @('start.sh','Start.bat','Arena.java','config/taczmanhunt-server.toml','server.properties','README.md',
        'libraries/net/neoforged/neoforge/21.1.268/unix_args.txt','libraries/net/neoforged/neoforge/21.1.268/win_args.txt')) {
        if (!$server.GetEntry($file)) { throw "Missing $file" }
    }
    Write-Output 'OK  Metadata, launch scripts and package boundaries'
    if ($Version -eq '0.6.0') {
        $items = Read-ReleaseText $server 'ATTACHMENTS.md'
        $expected = [IO.File]::ReadAllText((Resolve-Path "$PSScriptRoot/../docs/ATTACHMENTS.md").Path)
        if ($items.Replace("`r`n","`n") -cne $expected.Replace("`r`n","`n") -or !$items.Contains('1816')) {
            throw 'Incorrect attachment guide in server archive'
        }
    }
    if ($Version -in @('0.3.0','0.3.1','0.4.0','0.5.0','0.5.1','0.6.0')) {
        $arms = Read-ReleaseText $server 'ARSENAL.md'
        $expectedGuide = [IO.File]::ReadAllText((Resolve-Path "$PSScriptRoot/../docs/ARSENAL.md").Path)
        if ($Version -eq '0.6.0' -and $arms.Replace("`r`n","`n") -cne $expectedGuide.Replace("`r`n","`n")) {
            throw 'Incorrect arsenal guide in server archive'
        }
    }
    if ($Version -ne '0.1.0') {
        $guide = Read-ReleaseText $server 'SETTINGS.md'
        $rules = Read-ReleaseText $server 'config/taczmanhunt-server.toml'
        $ruleKeys = @([regex]::Matches($rules,'(?m)^([A-Za-z]\w*)\s*=') | ForEach-Object { $_.Groups[1].Value })
        $count = if ($Version -in @('0.5.0','0.5.1','0.6.0')) { 66 } elseif ($Version -eq '0.4.0') { 59 } else { 54 }
        if ($ruleKeys.Count -ne $count -or ($ruleKeys | Sort-Object -Unique).Count -ne $count) {
            throw 'Incomplete or duplicate server rules'
        }
        foreach ($key in $ruleKeys) {
            if (!$zh.Contains("taczmanhunt.ui.rule.$key") -or !$zh.Contains("taczmanhunt.ui.rule.$key.help") -or
                    !$guide.Contains($key)) { throw "Rule missing from screen or guide: $key" }
            if ($Version -in @('0.5.0','0.5.1','0.6.0')) {
                $label = $zh["taczmanhunt.ui.rule.$key"]
                $help = $zh["taczmanhunt.ui.rule.$key.help"].Replace('%%','%')
                if (!$rules.Contains("# $label · $help")) { throw "NeoForge will rewrite the comment for $key" }
            }
        }
        Write-Output "OK  $($ruleKeys.Count) server options and $($zh.Count) bilingual UI strings"
    }
} finally { $client.Dispose(); $server.Dispose() }
