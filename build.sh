#!/usr/bin/env bash
# 大肥鱼 · 手工构建（Linux / macOS，不依赖 Gradle）
# 需要：JDK 8+（javac / keytool）、Android SDK（build-tools + 任一 platform）
set -euo pipefail
cd "$(dirname "$0")"

VERSION="1.1.0"
VCODE=2
APKNAME="大肥鱼-${VERSION}.apk"

SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
[ -d "$SDK/build-tools" ] || { echo "找不到 Android SDK，请设置 ANDROID_SDK_ROOT"; exit 1; }
BT="$SDK/build-tools/$(ls -1 "$SDK/build-tools" | sort -V | tail -1)"
PLAT="$(ls -1 "$SDK/platforms" | grep '^android-' | sort -t- -k2 -n | tail -1)"
JAR="$SDK/platforms/${PLAT}/android.jar"
SRC="app/src/main"
OUT="build"
DIST="dist"

KS="debug.keystore"
ALIAS="fishchat"
if [ ! -f "$KS" ]; then
  echo "[0/6] 生成签名文件 debug.keystore"
  keytool -genkeypair -keystore "$KS" -alias "$ALIAS" -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass android -keypass android \
    -dname "CN=FishChat, OU=Watch, O=Fish, L=NA, S=NA, C=CN"
else
  ALIAS="$(keytool -list -keystore "$KS" -storepass android 2>/dev/null \
          | grep 'PrivateKeyEntry' | head -1 | cut -d, -f1 | tr -d ' ')"
  [ -n "$ALIAS" ] || ALIAS="fishchat"
fi

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$DIST"

echo "[1/6] aapt2 compile"
"$BT/aapt2" compile --dir "$SRC/res" -o "$OUT/res.zip"

echo "[2/6] aapt2 link"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$JAR" --manifest "$SRC/AndroidManifest.xml" \
  -R "$OUT/res.zip" --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 33 \
  --version-code "$VCODE" --version-name "$VERSION" --auto-add-overlay

echo "[3/6] javac"
find "$OUT/gen" "$SRC/java" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:-options -cp "$JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "[4/6] d8"
( cd "$OUT/classes" && jar cf "../classes.jar" . )
"$BT/d8" --lib "$JAR" --min-api 26 --release --output "$OUT/dex" "$OUT/classes.jar"

echo "[5/6] pack dex + align"
cp "$OUT/base.apk" "$OUT/withdex.apk"
( cd "$OUT/dex" && zip -q -X "../withdex.apk" classes.dex )
"$BT/zipalign" -f 4 "$OUT/withdex.apk" "$OUT/aligned.apk"

echo "[6/6] sign"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias "$ALIAS" --out "$OUT/fish.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify "$OUT/fish.apk"

cp "$OUT/fish.apk" "$DIST/$APKNAME"
echo "OK -> $DIST/$APKNAME ($(du -k "$DIST/$APKNAME" | cut -f1) KB)"
