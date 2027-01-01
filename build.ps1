param(
    [int]$DevPage = -1,
    [string]$ExtraArgs = "",
    [switch]$NoLaunch,
    [switch]$SkipDex,
    [switch]$NoInstall
)
$ErrorActionPreference = 'Continue'

$root = 'C:\Users\dawei\Documents\deepseek-harness\default-workspace\dsh-planet'
$jar = 'D:\MindustryDSH\jre\desktop.jar'
$cls = Join-Path $root 'build\classes'
$dexOut = Join-Path $root 'build\dex'

# 1. compile sources (always full rebuild: the project is small)
if (Test-Path $cls) { Remove-Item -Recurse -Force $cls }
New-Item -ItemType Directory -Force -Path $cls | Out-Null
$files = Get-ChildItem (Join-Path $root 'src') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& javac --release 17 -encoding UTF-8 -cp $jar -d $cls $files 2>&1 | Out-String
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Copy-Item (Join-Path $root 'mod.hjson') $cls -Force
Copy-Item (Join-Path $root 'icon.png') $cls -Force
$scriptsDst = Join-Path $cls 'scripts'
New-Item -ItemType Directory -Force -Path $scriptsDst | Out-Null
Copy-Item (Join-Path $root 'scripts\main.js') $scriptsDst -Force
$langSrc = Join-Path $root 'assets\lang'
if (Test-Path $langSrc) {
    $langDst = Join-Path $cls 'assets\lang'
    New-Item -ItemType Directory -Force -Path $langDst | Out-Null
    Copy-Item (Join-Path $langSrc '*') $langDst -Force
}
$spritesSrc = Join-Path $root 'sprites'
if (Test-Path $spritesSrc) {
    $spritesDst = Join-Path $cls 'sprites'
    New-Item -ItemType Directory -Force -Path $spritesDst | Out-Null
    Copy-Item (Join-Path $spritesSrc '*') $spritesDst -Force
}

# 2. classes.dex for the Android fallback
if (-not $SkipDex) {
    if (Test-Path $dexOut) { Remove-Item -Recurse -Force $dexOut }
    New-Item -ItemType Directory -Force -Path $dexOut | Out-Null
    $classFiles = Get-ChildItem $cls -Recurse -Filter *.class | ForEach-Object { $_.FullName }
    & java -cp "$env:TEMP\r8-8.3.37.jar" com.android.tools.r8.D8 --release --min-api 21 --lib $jar --output $dexOut @classFiles 2>&1 | Out-Null
    if (-not (Test-Path (Join-Path $dexOut 'classes.dex'))) { throw 'D8 produced no classes.dex' }
    Copy-Item (Join-Path $dexOut 'classes.dex') $cls -Force
}

# 3. package
$release = Join-Path $root 'release'
New-Item -ItemType Directory -Force -Path $release | Out-Null
$zip = Join-Path $release 'CustomWorkshop-1.47.82.zip'
if (Test-Path $zip) { Remove-Item -Force $zip }
& jar --create --file $zip -C $cls . 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'jar failed' }
if (-not $SkipDex) {
    $entries = & jar tf $zip
    if (-not ($entries -contains 'classes.dex') -or -not ($entries -contains 'scripts/main.js')) {
        throw 'Android package is missing classes.dex or scripts/main.js'
    }
}

# 3b. source package (includes cover assets and the cover generator)
$stage = Join-Path $root 'build\srcstage'
if (Test-Path $stage) { Remove-Item -Recurse -Force $stage }
New-Item -ItemType Directory -Force -Path (Join-Path $stage 'META-INF') | Out-Null
Copy-Item (Join-Path $root 'README.md') $stage -Force
Copy-Item (Join-Path $root 'icon.png') $stage -Force
Copy-Item (Join-Path $root 'mod.hjson') $stage -Force
Copy-Item (Join-Path $root 'scripts') $stage -Recurse -Force
Copy-Item (Join-Path $root 'src') $stage -Recurse -Force
Copy-Item (Join-Path $root 'assets') $stage -Recurse -Force
if (Test-Path (Join-Path $root 'sprites')) {
    Copy-Item (Join-Path $root 'sprites') $stage -Recurse -Force
}
Copy-Item (Join-Path $root 'tools') $stage -Recurse -Force
[IO.File]::WriteAllText((Join-Path $stage 'META-INF\MANIFEST.MF'), "Manifest-Version: 1.0`r`nCreated-By: dsh-planet`r`n`r`n", [Text.UTF8Encoding]::new($false))
$srcZip = Join-Path $release 'CustomWorkshop-1.47.82-source.zip'
if (Test-Path $srcZip) { Remove-Item -Force $srcZip }
& jar --create --file $srcZip -C $stage . 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'source jar failed' }

if ($NoInstall) {
    Write-Output 'release packages built only; installed mod and running game were not touched'
    return
}

# 4. install (release file keeps the English name)
Get-Process Mindustry -ErrorAction SilentlyContinue | Stop-Process -Force
Start-Sleep -Milliseconds 900
Remove-Item 'D:\MindustryDSH\saves\mods\CustomWorkshop-*.zip' -Force -ErrorAction SilentlyContinue
Remove-Item 'D:\MindustryDSH\saves\mods\dsh-planet.zip' -Force -ErrorAction SilentlyContinue
Copy-Item $zip ("D:\MindustryDSH\saves\mods\" + (Split-Path $zip -Leaf)) -Force
Write-Output ("zip {0:N0} bytes installed" -f (Get-Item $zip).Length)

# 5. launcher args
$vmArgs = @(
    '-Dhttps.protocols=TLSv1.2,TLSv1.1,TLSv1',
    '-XX:+ShowCodeDetailsInExceptionMessages',
    '-XX:+UseCompactObjectHeaders',
    '--enable-native-access=ALL-UNNAMED'
)
if ($DevPage -ge 0) { $vmArgs += "-Ddshplanet.dev=$DevPage" }
if ($ExtraArgs -ne "") { $vmArgs += $ExtraArgs.Split(';') }

$json = @"
{
  "jrePath": "jre",
  "classPath": [
    "jre/desktop.jar"
  ],
  "mainClass": "mindustry.desktop.DesktopLauncher",
  "useZgcIfSupportedOs": false,
  "vmArgs": [
$(($vmArgs | ForEach-Object { '    "' + $_ + '"' }) -join ",`n")
  ]
}
"@
[IO.File]::WriteAllText('D:\MindustryDSH\Mindustry.json', $json, [Text.UTF8Encoding]::new($false))

if (-not $NoLaunch) {
    Get-Process Mindustry -ErrorAction SilentlyContinue | Stop-Process -Force
    Start-Sleep -Milliseconds 900
    Start-Process -FilePath 'D:\MindustryDSH\Mindustry.exe' -WorkingDirectory 'D:\MindustryDSH'
    Start-Sleep -Seconds 18
    Get-Process Mindustry -ErrorAction SilentlyContinue | Select-Object Id, MainWindowTitle | Format-Table -AutoSize | Out-String
}
