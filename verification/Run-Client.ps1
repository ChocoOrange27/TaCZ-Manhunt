<#
    Local, disposable Windows x64 Minecraft 1.21.1 client check.
    Uses an existing complete NeoForge instance's libraries and assets (read only).
    No launcher credentials or LAN publication. Remote mode only targets the local test server.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Instance,
    [string]$Version = '1.21.1-NeoForge_21.1.268',
    [string]$JavaHome = $env:JAVA_HOME,
    [string[]]$Mods = @(),
    [ValidateSet('Smoke','Match','Signals','Settings','Dragon','Market','SoloBots','SoloTactics','Terrain','Interactive','Remote','Bots')][string]$Mode = 'Smoke',
    [ValidateSet('CheckRunner','CheckHunter')][string]$TestPlayer = 'CheckRunner',
    [ValidateRange(1,65535)][int]$LocalPort,
    [string]$SyncDirectory,
    [switch]$LobbyCheck,
    [ValidateSet('zh_cn','en_us')][string]$Language = 'zh_cn',
    [ValidateRange(960,2560)][int]$Width = 1280,
    [ValidateRange(720,1440)][int]$Height = 720,
    [ValidateRange(1,4)][int]$Scale = 3,
    [switch]$DefaultTimers,
    [ValidateRange(60,1200)][int]$TimeoutSeconds = 420
)
$ErrorActionPreference = 'Stop'
if (!$JavaHome) { $JavaHome = Split-Path (Split-Path (Get-Command javac.exe).Source -Parent) -Parent }
$java = Join-Path $JavaHome 'bin/java.exe'
$javac = Join-Path $JavaHome 'bin/javac.exe'
$jar = Join-Path $JavaHome 'bin/jar.exe'
$instanceRoot = (Resolve-Path -LiteralPath $Instance).Path
$libraries = Join-Path $instanceRoot 'libraries'
$assets = Join-Path $instanceRoot 'assets'
# PCL uses the pack title as the profile ID on a clean drag-and-drop installation.
if (!$PSBoundParameters.ContainsKey('Version') -and
        !(Test-Path -LiteralPath "$instanceRoot/versions/$Version/$Version.json") -and
        (Test-Path -LiteralPath "$instanceRoot/versions/TaCZ Manhunt/TaCZ Manhunt.json")) {
    $Version = 'TaCZ Manhunt'
}
$versionBase = Join-Path $instanceRoot "versions/$Version/$Version"
$json = Get-Content -LiteralPath "$versionBase.json" -Raw -Encoding utf8 | ConvertFrom-Json
if ($json.mainClass -ne 'cpw.mods.bootstraplauncher.BootstrapLauncher') {
    throw 'Expected a NeoForge 1.21.1 instance with merged version JSON.'
}
$scenario = $Mode -in @('Match', 'Signals', 'Settings', 'Dragon', 'Market', 'SoloBots', 'SoloTactics', 'Terrain')
$remote = $Mode -in @('Remote', 'Bots')
if ($Mode -eq 'Bots' -and $TestPlayer -ne 'CheckRunner') { throw 'Bots uses only the local OP test profile.' }
if ($remote -and (!$LocalPort -or !$SyncDirectory -or $Mods.Count -ne 2)) {
    throw 'Remote mode requires a local port, coordination directory and the two release mods.'
}
$editsConfig = $Mode -in @('Settings', 'Dragon')
if ($scenario -and $Mods.Count -lt 2) { throw "$Mode requires both TaCZ and the built addon." }
if ($Mode -eq 'Signals' -and $DefaultTimers) { throw 'Signals is a 30-second timer scenario.' }
$root = Join-Path (Split-Path $PSScriptRoot -Parent) '.work/multi'
$session = Join-Path $root ('run-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
Write-Host "Test directory: $session"
[void](New-Item -ItemType Directory -Path "$session/mods","$session/natives","$session/classes" -Force)
foreach ($mod in $Mods) {
    if ((Get-Item -LiteralPath $mod).Length -lt 1) { throw "Empty JAR: $mod" }
    Copy-Item -LiteralPath $mod -Destination "$session/mods"
}
$paths = foreach ($lib in $json.libraries) {
    $path = $lib.downloads.artifact.path
    if (!$path -or $path -match 'linux|macos|objc-bridge|natives-windows-(x86|arm64)') { continue }
    $file = Join-Path $libraries $path
    if (!(Test-Path -LiteralPath $file)) { throw "Missing library: $file" }
    $file
}
$cp = (@($paths | Select-Object -Unique) + "$versionBase.jar") -join ';'
$manifestGame = @($json.arguments.game | Where-Object { $_ -is [string] })
$fmlArgs = $manifestGame[([Array]::IndexOf($manifestGame, '--fml.neoForgeVersion'))..($manifestGame.Length - 1)]
$neo = $fmlArgs[1]
if ($neo -ne '21.1.268' -or $fmlArgs -notcontains '1.21.1') {
    throw 'Expected Minecraft 1.21.1 with NeoForge 21.1.268.'
}
$neoform = $fmlArgs[([Array]::IndexOf($fmlArgs,'--fml.neoFormVersion') + 1)]
$neoRoot = "$libraries/net/neoforged/neoforge/$neo/neoforge-$neo"
$client = "$libraries/net/minecraft/client/1.21.1-$neoform/client-1.21.1-$neoform-srg.jar"
$compileCp = "$neoRoot-client.jar;$neoRoot-universal.jar;$client;$cp;$session/mods/*"
$sources = (Get-ChildItem -LiteralPath "$PSScriptRoot/src" -Recurse -Filter '*.java').FullName
if ($remote) { $sources = @("$PSScriptRoot/remote/RemoteCheck.java") }
if ($scenario) {
    $type = if ($Mode -eq 'Signals') { 'Match' } else { $Mode }
    $sources = @($sources) + "$PSScriptRoot/match/PanelScenario.java" + "$PSScriptRoot/match/$type.java"
    if ($Mode -eq 'Settings') { $sources += "$PSScriptRoot/match/Pistols.java" }
}
& $javac --release 21 -proc:none -encoding UTF-8 -cp $compileCp -d "$session/classes" $sources
if ($LASTEXITCODE) { throw 'Test mod compilation failed' }
& $jar --create --file "$session/mods/manhunt_check.jar" -C "$session/classes" . -C "$PSScriptRoot/resources" .
if ($LASTEXITCODE) { throw 'Test mod packaging failed' }
$settings = @(
    'version:3955', "lang:$Language", 'onboardAccessibility:false', 'tutorialStep:none',
    'pauseOnLostFocus:false', 'soundCategory_master:0.0', 'renderDistance:4', 'simulationDistance:5',
    'enableVsync:false', 'maxFps:45', 'graphicsMode:0', 'particles:2', "guiScale:$Scale"
)
Set-Content -LiteralPath "$session/options.txt" -Value $settings -Encoding Ascii
if ($Mode -in @('Match', 'Signals') -and !$DefaultTimers) {
    [void](New-Item -ItemType Directory -Path "$session/defaultconfigs" -Force)
    $config = @(
        'headStartSeconds=12', 'respawnSeconds=4', 'protectionSeconds=2',
        'signalIntervalSeconds=5', 'signalDelaySeconds=2'
    )
    if ($Mode -eq 'Signals') { $config += 'durationSeconds=30' }
    Set-Content -LiteralPath "$session/defaultconfigs/taczmanhunt-server.toml" -Encoding Ascii -Value $config
}
$variables = @{
    'natives_directory' = "$session/natives"; 'launcher_name' = 'ManhuntCheck'; 'launcher_version' = '1'
    'classpath' = $cp; 'classpath_separator' = ';'; 'library_directory' = $libraries; 'version_name' = $Version
}
$jvmArgs = foreach ($item in $json.arguments.jvm) {
    if ($item -isnot [string]) { continue }
    foreach ($key in $variables.Keys) { $item = $item.Replace('${' + $key + '}', $variables[$key]) }
    $item
}
$extra = @()
$join = @('--disableMultiplayer')
$name = 'CheckRunner'
$id = 'b379cb5c3cb54c83aa65a91160a5c41b'
if ($remote) {
    $name = $TestPlayer
    if ($name -eq 'CheckHunter') { $id = '03a2bf25e4514ad78f8f099a214743cd' }
    $extra = @("-Dmanhunt.sync=$((Resolve-Path $SyncDirectory).Path)", "-Dmanhunt.lobbyCheck=$($LobbyCheck.IsPresent)")
    $join = @('--quickPlayMultiplayer', "127.0.0.1:$LocalPort")
}
$argv = @(
    '-Xms512m', '-Xmx3g', '-XX:ActiveProcessorCount=4', "-Dmanhunt.check=$Mode", '-Dfile.encoding=UTF-8'
) + $extra + $jvmArgs + @(
    'cpw.mods.bootstraplauncher.BootstrapLauncher', '--username', $name, '--version', $Version,
    '--gameDir', $session, '--assetsDir', $assets, '--assetIndex', $json.assetIndex.id, '--uuid',
    $id, '--accessToken', 'LOCAL_TEST_ONLY', '--userType', 'legacy',
    '--versionType', 'release', '--width', $Width, '--height', $Height
) + $join + $fmlArgs
$commandLine = ($argv | ForEach-Object { '"' + $_ + '"' }) -join ' '
if ($commandLine.Length -gt 32500) { throw 'Java command line is too long. Use a shorter instance path.' }
$process = Start-Process -FilePath $java -ArgumentList $commandLine -WorkingDirectory $session -PassThru -WindowStyle Hidden `
    -RedirectStandardOutput "$session/console.log" -RedirectStandardError "$session/errors.log"
Write-Host "Test client process: $($process.Id)"
if ($remote) { return [PSCustomObject]@{ Name=$name; Process=$process; Path=$session } }
if ($Mode -eq 'Interactive') { return }
if (!$process.WaitForExit($TimeoutSeconds * 1000)) {
    $process.Kill()
    throw "Test client exceeded $TimeoutSeconds seconds. See $session/console.log"
}
$process.WaitForExit()
if (Test-Path "$session/logs/latest.log") { Get-Content "$session/logs/latest.log" -Tail 24 -Encoding UTF8 }
else { Get-Content "$session/console.log" -Tail 24 }
Get-Content "$session/errors.log" -Tail 10
if ($process.ExitCode -ne 0 -or !(Test-Path "$session/PASS.txt")) {
    if (Test-Path "$session/steps.txt") { Get-Content "$session/steps.txt" -Tail 8 -Encoding UTF8 }
    if (Test-Path "$session/FAIL.txt") {
        $failure = Get-Content -LiteralPath "$session/FAIL.txt" -Raw -Encoding UTF8
        throw "$Mode scenario failed. $failure. Inspect $session"
    }
    throw "Client exited with code $($process.ExitCode) without a successful test. Inspect $session"
}
if ($editsConfig) {
    $expected = Get-FileHash -LiteralPath "$session/verified-settings.toml" -Algorithm SHA256
    $persisted = Get-FileHash -LiteralPath "$session/config/taczmanhunt-server.toml" -Algorithm SHA256
    if ($expected.Hash -ne $persisted.Hash) { throw 'Saved settings changed during shutdown.' }
    Write-Host "Verified settings after shutdown: $($persisted.Hash)"
}
Get-Content "$session/PASS.txt"
