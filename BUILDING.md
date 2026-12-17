# 构建说明

这个工程故意不用 Gradle：整个 App 只有 6 个 Java 文件、一个 Manifest、一个 `strings.xml`，手工调一遍 `aapt2 → javac → d8 → zipalign → apksigner` 不到 10 秒，省掉一整套构建系统的体积和升级负担。

## 环境

| 需要 | 版本 | 说明 |
| --- | --- | --- |
| JDK | 8 或更高 | 需要 `javac`、`jar`、`keytool` 在 PATH 里 |
| Android SDK | build-tools ≥ 30、任意 platform | 脚本会自动挑最新的 build-tools 和 platform |
| 磁盘 | 几 MB | 没有依赖下载 |

SDK 路径按这个顺序找：`ANDROID_SDK_ROOT` → `ANDROID_HOME` → `%LOCALAPPDATA%\Android\Sdk`（Windows）/ `~/Android/Sdk`（Linux、macOS）。

## 一条命令

```bash
./build.sh                    # Linux / macOS
pwsh -File .\build.ps1        # Windows
```

输出：`dist/大肥鱼-<版本>.apk`。

脚本第一次跑会自动 `keytool -genkeypair` 生成 `debug.keystore`（alias `fishchat`，store/key 密码都是 `android`）。如果你已经有自己的 keystore，放进来命名 `debug.keystore`，脚本会读里面第一个 `PrivateKeyEntry` 当别名。

## 手动步骤

想自己拼一遍或者接 CI，按顺序：

```bash
SDK=$ANDROID_SDK_ROOT
BT=$SDK/build-tools/<版本>
JAR=$SDK/platforms/android-<api>/android.jar
SRC=app/src/main

# 1. 编译资源
$BT/aapt2 compile --dir $SRC/res -o build/res.zip

# 2. 链接 + 生成 R.java
$BT/aapt2 link -o build/base.apk -I $JAR --manifest $SRC/AndroidManifest.xml \
  -R build/res.zip --java build/gen \
  --min-sdk-version 26 --target-sdk-version 33 \
  --version-code 2 --version-name 1.1.0 --auto-add-overlay

# 3. 编译 Java
find build/gen $SRC/java -name '*.java' > build/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -cp $JAR -d build/classes @build/sources.txt

# 4. 转 dex
(cd build/classes && jar cf ../classes.jar .)
$BT/d8 --lib $JAR --min-api 26 --release --output build/dex build/classes.jar

# 5. 塞进 apk 并对齐
cp build/base.apk build/withdex.apk
(cd build/dex && zip -q -X ../withdex.apk classes.dex)
$BT/zipalign -f 4 build/withdex.apk build/aligned.apk

# 6. 签名
$BT/apksigner sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias fishchat --out build/fish.apk build/aligned.apk
$BT/apksigner verify build/fish.apk
```

Windows 下把 `$BT/xxx` 换成 `$BT\xxx.exe`，`find` 换成 `Get-ChildItem -Recurse -Filter *.java`。

## 为什么是这个参数组合

- `--min-sdk-version 26`：手表系统是 Android 8.1（API 27），26 留一点余量，同时避开了 24 以下的兼容坑。
- `--target-sdk-version 33`：够用且不用处理 Android 14 的前台服务限制。
- `-source 8 -target 8`：手表上的 ART 对 Java 8 字节码最稳，`d8` 后续还会再降级一次。
- `--release`：让 d8 做完整优化，dex 更小、启动更快。
- `--auto-add-overlay`：没有多套资源目录，但加上不会有副作用，省得以后加语言时漏掉。

## 调试图标与 debuggable

`AndroidManifest.xml` 里 `android:debuggable="true"` 是为了现场调试（`run-as`、logcat、`am start --es` 调试口）。要发正式版请改成 `false`，并换掉 `debug.keystore`。

## 版本号

改两个地方：`build.ps1` / `build.sh` 顶部的 `VERSION`、`VCODE`。`CHANGELOG.md` 记得同步。
