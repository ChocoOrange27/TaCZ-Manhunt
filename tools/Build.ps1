[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $Instance,
    [string] $JavaHome = $env:JAVA_HOME,
    [string] $Tacz = "libs/official/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar"
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$metadata = [IO.File]::ReadAllText("$root/src/main/resources/META-INF/neoforge.mods.toml")
if ($metadata -cnotmatch '(?m)^version\s*=\s*"([0-9]+\.[0-9]+\.[0-9]+)"\s*$') { throw 'Missing addon version' }
$version = $Matches[1]
if (![IO.File]::ReadAllText("$root/build.gradle").Contains("version = '$version'")) { throw 'Gradle and NeoForge versions differ' }
if (!$JavaHome) { $JavaHome = Split-Path (Split-Path (Get-Command javac.exe).Source -Parent) -Parent }
$lib = (Resolve-Path -LiteralPath (Join-Path $Instance 'libraries')).Path
$neo = "$lib/net/neoforged/neoforge/21.1.268/neoforge-21.1.268"
$minecraft = "$lib/net/minecraft/client/1.21.1-20240808.144430/client-1.21.1-20240808.144430-srg.jar"
$taczJar = (Resolve-Path -LiteralPath $Tacz).Path
if ((Get-FileHash -Algorithm SHA1 -LiteralPath $taczJar).Hash -ne "8237c346cb4c4f5ef34e489d11fca1c4deae0753") { throw "Expected the original TaCZ 1.2.0-hotfix2 jar" }
$paths = @("$neo-client.jar","$neo-universal.jar",$minecraft,$taczJar)
foreach($p in $paths) { if (!(Test-Path -LiteralPath $p)) { throw "Missing library $p" } }
$paths += Get-ChildItem -LiteralPath $lib -Recurse -Filter '*.jar' -File |
    Where-Object { $_.Name -notmatch 'natives|installer|fatjar|^guava-20|neoforge-21|^client-|^server-|^AutoRenamingTool' } |
    ForEach-Object { $_.FullName }
$classes = Join-Path $root ('build/classes/' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force -Path $classes,"$root/build/libs" | Out-Null
$sources = @(Get-ChildItem -LiteralPath "$root/src/main/java" -Recurse -Filter '*.java' -File | ForEach-Object { $_.FullName })
& "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none --release 21 -classpath ($paths -join ';') -d $classes @sources
if ($LASTEXITCODE) { throw "javac failed" }
$output = "$root/build/libs/taczmanhunt-$version.jar"
& "$JavaHome/bin/jar.exe" --create --date=2000-01-01T00:00:00Z --file $output -C $classes . -C "$root/src/main/resources" .
if ($LASTEXITCODE) { throw "jar failed" }
Get-FileHash -Algorithm SHA256 -LiteralPath $output | Format-List

