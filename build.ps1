# 大肥鱼 · 手工构建（不依赖 Gradle）
# 用法：pwsh -File build.ps1        （Windows）
# 需要：JDK 8+（javac / keytool 在 PATH 里）、Android SDK（build-tools + 任一 platform）
$ErrorActionPreference = "Stop"
$proj = $PSScriptRoot

$VERSION = "1.2.0"
$VCODE   = 3
$APKNAME = "大肥鱼-$VERSION.apk"

# ---------- 找 SDK ----------
$cands = @($env:ANDROID_SDK_ROOT, $env:ANDROID_HOME,
           (Join-Path $env:LOCALAPPDATA "Android\Sdk"),
           "C:\Android\Sdk",
           (Join-Path $HOME "Android\Sdk"))
$sdk = $null
foreach ($c in $cands) {
    if ($c -and (Test-Path (Join-Path $c "build-tools"))) { $sdk = $c; break }
}
if (-not $sdk) { throw "找不到 Android SDK，请设置环境变量 ANDROID_SDK_ROOT" }

$btDir = Get-ChildItem (Join-Path $sdk "build-tools") -Directory |
         Sort-Object Name -Descending | Select-Object -First 1
if (-not $btDir) { throw "SDK 里没有 build-tools" }
$bt = $btDir.FullName

$plat = Get-ChildItem (Join-Path $sdk "platforms") -Directory |
        Sort-Object { [int]($_.Name -replace 'android-', '') } -Descending | Select-Object -First 1
if (-not $plat) { throw "SDK 里没有 platform" }
$jar = Join-Path $plat.FullName "android.jar"

$exe = ".exe"
if (-not (Test-Path (Join-Path $bt "aapt2$exe"))) { $exe = "" }   # 非 Windows 下的 SDK
$aapt2    = Join-Path $bt "aapt2$exe"
$d8       = if (Test-Path (Join-Path $bt "d8.bat")) { Join-Path $bt "d8.bat" } else { Join-Path $bt "d8" }
$zipalign = Join-Path $bt "zipalign$exe"
$apksign  = if (Test-Path (Join-Path $bt "apksigner.bat")) { Join-Path $bt "apksigner.bat" } else { Join-Path $bt "apksigner" }

# ---------- 签名文件 ----------
$ks = Join-Path $proj "debug.keystore"
$ALIAS = "fishchat"
if (-not (Test-Path $ks)) {
    Write-Host "[0/6] 生成签名文件 debug.keystore"
    & keytool -genkeypair -keystore $ks -alias $ALIAS -keyalg RSA -keysize 2048 `
        -validity 10000 -storepass android -keypass android `
        -dname "CN=FishChat, OU=Watch, O=Fish, L=NA, S=NA, C=CN"
    if ($LASTEXITCODE -ne 0) { throw "keytool 失败" }
} else {
    # 已有 keystore 时用里面真实存在的条目名
    $line = & keytool -list -keystore $ks -storepass android 2>$null | Select-String "PrivateKeyEntry" | Select-Object -First 1
    if ($line) { $ALIAS = ($line.ToString() -split ",")[0].Trim() }
}

$src = Join-Path $proj "app\src\main"
$out = Join-Path $proj "build"
$dist = Join-Path $proj "dist"

if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force "$out\gen", "$out\classes", "$out\dex", $dist | Out-Null

Write-Host "[1/6] aapt2 compile"
& $aapt2 compile --dir "$src\res" -o "$out\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "[2/6] aapt2 link"
& $aapt2 link -o "$out\base.apk" -I $jar --manifest "$src\AndroidManifest.xml" `
    -R "$out\res.zip" --java "$out\gen" --min-sdk-version 26 --target-sdk-version 33 `
    --version-code $VCODE --version-name $VERSION --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[3/6] javac"
$files = @()
$files += (Get-ChildItem "$out\gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$files += (Get-ChildItem "$src\java" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
& javac -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:-options -cp $jar -d "$out\classes" $files
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "[4/6] d8"
& jar cf "$out\classes.jar" -C "$out\classes" .
& $d8 --lib $jar --min-api 26 --release --output "$out\dex" "$out\classes.jar"
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "[5/6] pack dex + align"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$out\base.apk", 'Update')
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$out\dex\classes.dex", "classes.dex",
    [System.IO.Compression.CompressionLevel]::NoCompression) | Out-Null
$zip.Dispose()
& $zipalign -f 4 "$out\base.apk" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "[6/6] sign"
& $apksign sign --ks $ks --ks-pass pass:android --key-pass pass:android --ks-key-alias $ALIAS `
    --out "$out\fish.apk" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "sign failed" }
& $apksign verify "$out\fish.apk"

$final = Join-Path $dist $APKNAME
Copy-Item "$out\fish.apk" $final -Force
Write-Host ("OK -> " + $final + "  " + [math]::Round((Get-Item $final).Length / 1kb, 1) + " KB")
