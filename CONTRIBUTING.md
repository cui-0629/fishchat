# 参与开发

先说结论：这个项目很小，只有 6 个 Java 文件和几个脚本，改起来不费劲。

## 环境

- JDK 8+、Android SDK（build-tools + 任一 platform）
- 一台 Android 8.1+ 的手表，或者能用模拟器（`-w 372 -h 430 -d 320` 大概能模拟这个屏幕）
- adb

构建见 [BUILDING.md](BUILDING.md)。

## 代码风格

- 不引入 Gradle、AndroidX、第三方库。要加依赖先开 issue 讨论。
- 保持单 Activity、原生 View。手表上 View 树越浅越好。
- 所有 UI 尺寸用 `dp()` 换算，别写死 px（432×372 只是别人的一块屏）。
- 网络和 IO 一律在工作线程，UI 操作 `ui.post(...)`。
- 注释写「为什么」，不写「做了什么」。

## 提交

- 一个 PR 做一件事，commit message 用中文或英文都行，说清意图。
- 改动涉及界面的话，附一张手表截图（`adb exec-out screencap -p > x.png`）。
- 涉及协议字段的改动，同步更新 `docs/PROTOCOL.md`。

## 调试入口

代码里留了几个只给 adb 用的入口，不占界面：

```bash
adb shell am start -n com.fish.chat/.MainActivity --es q "你好"       # 直接发一段文字
adb shell am start -n com.fish.chat/.MainActivity --es wav /data/local/tmp/q.wav  # 灌音频走识别
adb shell am start -n com.fish.chat/.MainActivity --es raw "文本"      # 只上屏，不发请求（验样式用）
```

日志标签：`fishsse`（网络/播放）。

## 不要提交的东西

`.gitignore` 已经挡住了：`build/`、`dist/`、`*.apk`、`*.keystore`、`shots/`、`*.log`。

**别把自己的服务器地址、token、ASR key 提交上来**。`Config.java` 里的默认值必须是空的，这是仓库的硬规则。

## 行为准则

就事论事，不人身攻击，不贴无关的推广链接。
