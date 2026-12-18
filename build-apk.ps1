param(
  [string]$Root = $PSScriptRoot,
  [switch]$Install
)
# Build APK without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
$ErrorActionPreference = 'Continue'

# Локальные пути/пароль подписи — в build.local.ps1 (не коммитится).
$localConfig = Join-Path $PSScriptRoot "build.local.ps1"
if (Test-Path $localConfig) { . $localConfig }

$sdk        = "$env:LOCALAPPDATA\Android\Sdk"
$bt         = Join-Path $sdk "build-tools\36.0.0"
$androidJar = Join-Path $sdk "platforms\android-36\android.jar"
if (-not (Test-Path $androidJar)) { $androidJar = Join-Path $sdk "platforms\android-37.0\android.jar" }
# ZXing: официальный jar остаётся в репозитории для сверки контрольной суммы,
# а в сборку (если он сгенерирован `python tools/trim_zxing.py`) идёт урезанный —
# только QR-декодер и энкодер, без Aztec/PDF417/DataMatrix/Maxicode/1D и client/result.
$zxingJar = Join-Path $PSScriptRoot "libs\core-3.5.3-qr.jar"
if (-not (Test-Path $zxingJar)) {
  $zxingJar = Join-Path $PSScriptRoot "libs\core-3.5.3.jar"
}
$jdk = if ($env:JAVA_HOME) { $env:JAVA_HOME } elseif ($jdk) { $jdk } else { throw "JAVA_HOME не задан (или укажите $jdk в build.local.ps1)" }

$aapt2     = Join-Path $bt "aapt2.exe"
$d8        = Join-Path $bt "d8.bat"
$zipalign  = Join-Path $bt "zipalign.exe"
$apksigner = Join-Path $bt "apksigner.bat"
$javac     = Join-Path $jdk "bin\javac.exe"
$jar       = Join-Path $jdk "bin\jar.exe"
$keytool   = Join-Path $jdk "bin\keytool.exe"

$env:JAVA_HOME = $jdk
$env:PATH = "$jdk\bin;$env:PATH"

$work = Join-Path $env:TEMP "sgoapk"
if (Test-Path $work) { Remove-Item $work -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$work\out\gen", "$work\out\classes", "$work\out\dex" | Out-Null
Copy-Item (Join-Path $Root "android") $work -Recurse -Force

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
Get-ChildItem "$work\android" -Recurse -Include *.java,*.xml | ForEach-Object {
  $t = [System.IO.File]::ReadAllText($_.FullName).TrimStart([char]0xFEFF)
  [System.IO.File]::WriteAllText($_.FullName, $t, $utf8NoBom)
}

Write-Host "1/7 aapt2 compile" -ForegroundColor Cyan
# Шаг 1. Компиляция ресурсов (layout, drawable, values).
& $aapt2 compile --dir "$work\android\res" -o "$work\out\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "2/7 aapt2 link" -ForegroundColor Cyan
# Шаг 2. Сборка ресурсов в базовый APK и R.java.
& $aapt2 link -o "$work\out\base.apk" -I $androidJar --manifest "$work\android\AndroidManifest.xml" `
  --java "$work\out\gen" --min-sdk-version 24 --target-sdk-version 34 "$work\out\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "3/7 javac" -ForegroundColor Cyan
$sources = @(Get-ChildItem "$work\android\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$sources += @(Get-ChildItem "$work\out\gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
# Шаг 3. Компиляция Java 8 в байткод.
& $javac -nowarn -source 8 -target 8 -encoding UTF-8 -classpath "$androidJar;$zxingJar" -d "$work\out\classes" @sources 2>&1 | Write-Host
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "4/7 d8" -ForegroundColor Cyan
& $jar cf "$work\out\classes.jar" -C "$work\out\classes" .
# Шаг 4. Конвертация классов в DEX.
& $d8 --min-api 24 --lib $androidJar --output "$work\out\dex" "$work\out\classes.jar" "$zxingJar" 2>&1 | Write-Host
if ($LASTEXITCODE -ne 0 -or -not (Test-Path "$work\out\dex\classes.dex")) { throw "d8 failed" }

Write-Host "5/7 add classes.dex" -ForegroundColor Cyan
Add-Type -AssemblyName System.IO.Compression.FileSystem
Copy-Item "$work\out\base.apk" "$work\out\unaligned.apk" -Force
$zip = [System.IO.Compression.ZipFile]::Open("$work\out\unaligned.apk", 'Update')
$exist = $zip.GetEntry("classes.dex")
if ($exist) { $exist.Delete() }
$e = $zip.CreateEntry("classes.dex", [System.IO.Compression.CompressionLevel]::Optimal)
$stream = $e.Open()
$bytes = [System.IO.File]::ReadAllBytes("$work\out\dex\classes.dex")
$stream.Write($bytes, 0, $bytes.Length)
$stream.Close()
$zip.Dispose()

Write-Host "6/7 zipalign" -ForegroundColor Cyan
# Шаг 5. Выравнивание APK.
& $zipalign -f 4 "$work\out\unaligned.apk" "$work\out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "7/7 sign" -ForegroundColor Cyan
# Пароль локального ключа подписи можно переопределить переменной окружения.
# Локальный dev-пароль; для релиза задайте FRESHSGO_KS_PASS и не публикуйте keystore.
$ksPass = if ($env:FRESHSGO_KS_PASS) { $env:FRESHSGO_KS_PASS } elseif ($ksPass) { $ksPass } else { throw "Задайте FRESHSGO_KS_PASS (или $ksPass в build.local.ps1)" }
$ks = Join-Path $Root "build\sgo.keystore"
New-Item -ItemType Directory -Force -Path (Join-Path $Root "build") | Out-Null
if (-not (Test-Path $ks)) {
  & $keytool -genkeypair -keystore $ks -storepass $ksPass -keypass $ksPass `
    -alias sgo -keyalg RSA -keysize 2048 -validity 20000 `
    -dname "CN=SGO Diary,O=SGO,C=RU" 2>&1 | Write-Host
}
$final = Join-Path $Root "build\sgo-diary.apk"
# Шаг 6. Подпись APK (v2/v3).
& $apksigner sign --ks $ks --ks-pass pass:$ksPass --key-pass pass:$ksPass `
  --out $final "$work\out\aligned.apk" 2>&1 | Write-Host
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

& $apksigner verify --print-certs $final 2>&1 | Select-Object -First 3 | Write-Host
Get-Item $final | Select-Object FullName, Length

if ($Install) {
  $adb = if ($adb) { $adb } else { "adb" }
  & $adb install -r $final
}
