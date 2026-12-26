# Windows, PowerShell 7, Java 21. Uses only disposable directories and the IPv4 loopback interface.
[CmdletBinding()]
param(
    [string]$Dist = 'dist/0.5.0',
    [string]$Version = '0.5.0',
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$Instance,
    [switch]$AcceptEula,
    [switch]$ServerOnly,
    [switch]$ClientsOnly,
    [switch]$LobbyCheck,
    [switch]$BotCheck
)
$ErrorActionPreference = 'Stop'
if (!$AcceptEula) { throw 'Read https://www.minecraft.net/eula and use -AcceptEula only if you accept it for this local test server.' }
if ($ServerOnly -and $ClientsOnly) { throw 'Choose one scenario or omit both switches.' }
if ($BotCheck -and ($ServerOnly -or $LobbyCheck)) { throw 'Use -BotCheck separately from -ServerOnly and -LobbyCheck.' }
if (!$ServerOnly -and !$Instance) { throw 'Client tests require -Instance.' }
if (!(Test-Path -LiteralPath "$JavaHome/bin/java.exe")) { throw 'Set -JavaHome to a Java 21 JDK.' }
$env:JAVA_HOME = (Resolve-Path -LiteralPath $JavaHome).Path
$env:MANHUNT_NO_PAUSE = '1'
$root = Split-Path $PSScriptRoot -Parent
& "$root/tools/Verify-Release.ps1" -Dist $Dist -Version $Version
$work = Join-Path $root ('.work/dedicated-' + [Guid]::NewGuid().ToString('N'))
$server = "$work/server"
$client = "$work/client"
Write-Host "Test directory: $work"
[IO.Compression.ZipFile]::ExtractToDirectory((Resolve-Path "$Dist/TaCZ Manhunt-Server-$Version.zip").Path, $server)
[IO.Compression.ZipFile]::ExtractToDirectory((Resolve-Path "$Dist/TaCZ Manhunt-$Version.mrpack").Path, $client)
[IO.File]::WriteAllText("$server/eula.txt", "eula=true`n")
$props = [IO.File]::ReadAllText("$server/server.properties")
if ($props -notmatch '(?m)^online-mode=true\s*$' -or $props -notmatch '(?m)^white-list=true\s*$') {
    throw 'Unexpected authentication or whitelist defaults.'
}
$listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0)
$listener.Start()
try { $port = $listener.LocalEndpoint.Port } finally { $listener.Stop() }
$props = $props -replace '(?m)^server-ip=[^\r\n]*','server-ip=127.0.0.1' -replace '(?m)^server-port=\d+', "server-port=$port"
if ($props -notmatch '(?m)^server-ip=127\.0\.0\.1\s*$' -or !$props.Contains("server-port=$port")) { throw 'Cannot isolate test server' }
if ($BotCheck) {
    # Keep both lanes visible and put ore in a known location on the disposable world.
    $props = $props -replace '(?m)^view-distance=\d+', 'view-distance=4' -replace '(?m)^simulation-distance=\d+', 'simulation-distance=4'
    $props += "`nlevel-type=minecraft:flat`ngenerate-structures=false`n"
    $props += 'generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}]}' + "`n"
}
[IO.File]::WriteAllText("$server/server.properties", $props)

function Invoke-TestServer([string]$Run, [scriptblock]$Action) {
    $start = [Diagnostics.ProcessStartInfo]::new($env:ComSpec, '/d /c Start.bat')
    $start.WorkingDirectory = $server
    $start.CreateNoWindow = $true
    $start.UseShellExecute = $false
    $start.RedirectStandardInput = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    $proc = [Diagnostics.Process]::Start($start)
    $output = $proc.StandardOutput.ReadToEndAsync()
    $errors = $proc.StandardError.ReadToEndAsync()
    $started = [DateTime]::UtcNow
    try {
        while (!$proc.HasExited) {
            Start-Sleep -Milliseconds 500
            $log = Get-Item -LiteralPath "$server/logs/latest.log" -ErrorAction SilentlyContinue
            if ($log -and $log.LastWriteTimeUtc -ge $started -and
                (Select-String -Path $log.FullName -Pattern 'Done \([0-9.,]+s\)!' -Quiet)) { break }
            if (([DateTime]::UtcNow - $started).TotalSeconds -gt 300) { throw 'Server startup exceeded 300 seconds' }
        }
        if ($proc.HasExited) { throw "Server startup failed. See $work/$Run.log" }
        Write-Host "$Run ready on 127.0.0.1:$port"
        $proc.StandardInput.WriteLine('mh status')
        $proc.StandardInput.WriteLine('list')
        & $Action $proc
        if ($proc.HasExited) { throw 'Server exited while running checks' }
        # A live "save-all flush" blocks a whole tick on every dirty region. Let stop
        # perform the blocking flush during normal shutdown, outside the active watchdog.
    } finally {
        if (!$proc.HasExited) { $proc.StandardInput.WriteLine('stop') }
        if (!$proc.WaitForExit(480000)) { throw 'Test server is still saving. Inspect logs before taking further action.' }
        $text = $output.Result + $errors.Result
        [IO.File]::WriteAllText("$work/$Run.log", $text)
        $text -split '\r?\n' | Where-Object { $_ -match 'Done \(|TaCZ Manhunt \||/FATAL|/ERROR|All dimensions are saved|Failed to start' } | Select-Object -Last 12
        if ($proc.ExitCode -ne 0) { Write-Warning "$Run exited with code $($proc.ExitCode)" }
    }
    if ($proc.ExitCode -ne 0 -or !$text.Contains('TaCZ Manhunt |') -or !$text.Contains('All dimensions are saved') -or
        !(Test-Path "$server/arena/level.dat")) { throw "Incomplete $Run. Inspect $work/$Run.log" }
}

if (!$ClientsOnly) {
    $template = "$server/config/taczmanhunt-server.toml"
    $original = [IO.File]::ReadAllText($template).Replace("`r`n","`n")
    Invoke-TestServer 'first' { param($process) Start-Sleep -Seconds 2 }
    Invoke-TestServer 'restart' { param($process) Start-Sleep -Seconds 2 }
    if ([version]$Version -ge [version]'0.3.1' -and [IO.File]::ReadAllText($template).Replace("`r`n","`n") -cne $original) {
        throw 'NeoForge rewrote the supplied rule template'
    }
    Write-Host 'PASS: dedicated server with online mode, save, restart, console and shutdown.'
}
if ($ServerOnly) { return }

# No external accounts. Only the participating offline profiles are whitelisted on loopback.
# UUIDs are Minecraft's UUID.nameUUIDFromBytes("OfflinePlayer:" + name), not user accounts.
$sync = "$work/sync"
[void](New-Item -ItemType Directory -Path $sync)
$players = @(
    @{name='CheckRunner'; uuid='399146a6-caeb-35e1-974a-fee89a091186'},
    @{name='CheckHunter'; uuid='858c4936-aaa6-360e-9464-8deaa68d6255'}
)
if ($BotCheck) { $players = @($players[0]) }
[IO.File]::WriteAllText("$server/whitelist.json", (ConvertTo-Json -InputObject $players))
[IO.File]::WriteAllText("$server/ops.json", (ConvertTo-Json -InputObject @($players[0] + @{level=4; bypassesPlayerLimit=$false})))
$config = "$server/config/taczmanhunt-server.toml"
$settings = [IO.File]::ReadAllText($config)
foreach ($pair in @{headStartSeconds=5; protectionSeconds=2; durationSeconds=600; signalIntervalSeconds=5;
        signalDelaySeconds=2; respawnSeconds=4; incomePer30Seconds=0}.GetEnumerator()) {
    $settings = $settings -replace "(?m)^$($pair.Key) = [0-9]+", "$($pair.Key) = $($pair.Value)"
}
[IO.File]::WriteAllText($config, $settings)
$auth = "$server/server.properties"
if ($props -notmatch '(?m)^server-ip=127\.0\.0\.1\s*$') { throw 'Offline mode requires loopback' }
$mods = @(Get-ChildItem -LiteralPath "$client/overrides/mods" -Filter '*.jar' | ForEach-Object FullName)
$sessions = [Collections.Generic.List[object]]::new()
try {
    [IO.File]::WriteAllText($auth, ($props.Replace('online-mode=true','online-mode=false') + "`nenforce-secure-profile=false`n"))
    $runName = if ($BotCheck) { 'bots' } else { 'multiplayer' }
    $mode = if ($BotCheck) { 'Bots' } else { 'Remote' }
    Invoke-TestServer $runName {
        param($process)
        $process.StandardInput.WriteLine('gamerule doMobSpawning false')
        $process.StandardInput.WriteLine('gamerule doDaylightCycle false')
        $process.StandardInput.WriteLine('time set day')
        $process.StandardInput.WriteLine('difficulty peaceful')
        if ($BotCheck) {
            $process.StandardInput.WriteLine('gamerule mobGriefing true')
            $process.StandardInput.WriteLine('gamerule announceAdvancements false')
            $process.StandardInput.WriteLine('gamerule naturalRegeneration false')
            $process.StandardInput.WriteLine('gamerule sendCommandFeedback false')
        }
        foreach ($profile in $players) {
            $session = & "$PSScriptRoot/Run-Client.ps1" -Instance $Instance -JavaHome $JavaHome -Mods $mods -Mode $mode `
                -TestPlayer $profile.name -SyncDirectory $sync -LocalPort $port -Width 960 -Height 720 -LobbyCheck:$LobbyCheck
            $sessions.Add($session)
        }
        $end = [DateTime]::UtcNow.AddMinutes(7)
        while (($sessions | Where-Object { !$_.Process.HasExited })) {
            if ($process.HasExited) { throw 'Server stopped unexpectedly' }
            if ([DateTime]::UtcNow -gt $end) { throw 'Clients timed out' }
            Start-Sleep -Seconds 1
        }
        foreach ($session in $sessions) {
            $session.Process.WaitForExit()
            $path = $session.Path
            Get-Content "$path/steps.txt" -Tail 6 -Encoding UTF8 -ErrorAction SilentlyContinue
            if ($session.Process.ExitCode -ne 0 -or !(Test-Path "$path/PASS.txt")) {
                throw "Client failed: $path"
            }
        }
        $process.StandardInput.WriteLine('mh status')
        Start-Sleep -Seconds 1
    }
    if (!(Select-String -LiteralPath $config -Pattern '^durationSeconds = 660$' -Quiet)) {
        throw 'The operator setting was not persisted'
    }
    Write-Host 'PASS: OP update persisted after shutdown.'
} finally {
    foreach ($session in $sessions) {
        if (!$session.Process.HasExited) { $session.Process.Kill() }
    }
    [IO.File]::WriteAllText($auth, $props)
    [IO.File]::WriteAllText("$server/ops.json", '[]')
    [IO.File]::WriteAllText("$server/whitelist.json", '[]')
}
Invoke-TestServer 'after-match' {
    param($process)
    $process.StandardInput.WriteLine('whitelist list')
    Start-Sleep -Seconds 2
}
if (!(Select-String -LiteralPath "$work/after-match.log" -SimpleMatch 'TaCZ Manhunt | lobby' -Quiet) -or
    !(Select-String -LiteralPath $config -Pattern '^durationSeconds = 660$' -Quiet) -or
    !(Select-String -LiteralPath $auth -Pattern '^online-mode=true$' -Quiet)) {
    throw 'Unexpected lobby, config or authentication state after restart'
}
if ($BotCheck) {
    # Windows console encodings may replace the ready checkmark with a question mark.
    if (!(Select-String -LiteralPath "$work/bots.log" -Pattern '\[BOT\] R1/runner\S* 83CP\]' -Quiet)) {
        throw 'Expected 80 starting CP and exactly 3 CP for the coal ore'
    }
    if (!(Select-String -LiteralPath $config -Pattern '^botsEnabled = false$' -Quiet)) { throw 'Bots remained enabled after cleanup' }
    Write-Host 'PASS: one client completed both bot roles on a dedicated loopback server.'
} else {
    Write-Host 'PASS: two separate clients completed a dedicated loopback match.'
}
