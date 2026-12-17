# 大肥鱼 · 手表端聊天

把 AstrBot 机器人塞进 Android 手表里：**按住说话 → 语音转文字 → 发给机器人 → 回复整段出现**，机器人发来的歌也能直接在外放里听。

为 OPPO Watch 2（`OW20W2`）写的，Android 8.1、372×430 屏幕实测可用。

**一块表能不能装？** 只要是安卓手表（MinSdk 26）基本都能装：

- **方形表**：按短边自动缩放界面，320×320 的小方表到 500×500 的大方表都试过比例，不会出现字挤成一团或按钮撑出屏幕。
- **圆形表**：检测到圆屏会自动往里缩一圈，文字和按钮避开弧边。
- **分辨率 / 密度**：不写死像素，全部走 dp + 运行时按密度缩放，300~480 dpi 都按同一套视觉比例。

<!-- 仓库里没有 Gradle 依赖，一个 ps1 / sh 脚本就能出 apk，见「构建」 -->

| 主界面 | 聊天 + 放歌 | 点歌播放 |
| --- | --- | --- |
| ![主界面](docs/screenshots/01-home.png) | ![聊天](docs/screenshots/02-chat.png) | ![放歌](docs/screenshots/03-playing.png) |

> 设置面板不提供截图：上面是作者自己的服务器地址和密钥，换成自己的就行，长按标题两秒即可打开。

## 特性

- **按住说话**：底部一个大按钮，说完松手就发。识别走云端 ASR（默认接口兼容 DeepSeek `/v1/tools/asr`），手表本身不需要 `RecognitionService`。
- **整段显示**：关掉流式输出和思考过程——手表逐字刷会被布局拖死，所以等回复完整再上屏。
- **能听歌**：机器人点歌后，把 40MB 的 wav 换成 32k mp3 边下边播，7 秒开播（需要服务端配合，见 [`server/`](server/)）。
- **链接折叠**：手表打不开网页，长 URL 自动折成「🔗链接」，免得长链接撑满气泡。
- **接口可配**：长按左上角标题进设置，服务器地址 / token / ASR 地址与 key / 放歌音量都能改，保存后立刻重连。
- **缓存自清**：每次启动清两天前的临时录音；服务端缓存由 cron 每 6 小时清一次。
- **无第三方依赖**：没有 Gradle、没有 AndroidX、没有联网 SDK，只有 6 个 Java 文件 + 原生 View。

## 快速开始

1. 装 APK（自己编一个，或从 Releases 拿）。
2. 首次打开会自动弹出「接口设置」，填三样东西：
   - **服务器地址**：你的 AstrBot 后台，例如 `http://1.2.3.4:6185`，或者它前面的反代路径
   - **token**：AstrBot 后台签发的 Bearer token
   - **语音识别地址 / key**：默认 `https://api.deepseek.com/v1/tools/asr`，填你自己的 key
3. 返回主界面，状态变成「在线」就能说话了。

设置入口故意做得不显眼：**长按左上角「大肥鱼」四个字**。填错了可以点「恢复默认」回到空配置重填。

也可以不走界面，直接改文件（首次启动会自动生成模板）：

```ini
# /sdcard/Android/data/com.fish.chat/files/config.txt
server=http://1.2.3.4:6185
token=xxxxx
asr_url=https://api.deepseek.com/v1/tools/asr
asr_key=sk-xxxx
volume=70
```

## 工作原理

```
手表 App
  ├─ 录音            16k / 16bit / 单声道 → WAV
  ├─ 语音识别        POST /v1/tools/asr（multipart）→ {"text": ...}
  ├─ 建会话          GET  /api/chat/new_session?platform_id=webchat
  ├─ 发消息          POST /api/chat/send  {session_id, message, flags:{enable_streaming:false}}
  └─ 收回复          SSE：plain / record / complete
                        └─ record → GET /fish/a/<文件>.mp3 → MediaPlayer
```

跟着 AstrBot 的 WebChat 接口走，不碰 QQ 那一侧。所以只要你的 AstrBot 开了 dashboard、拿到了 token，就能用。

几个踩过的坑，代码里都处理了：

- **别开流式**：请求体里带 `flags.enable_streaming=false`、`enable_reasoning=false`，否则手表会被逐字更新拖死。
- **响应要带 Content-Length**：nginx 侧 `proxy_buffering on` + `chunked_transfer_encoding off`，不然 MediaPlayer 会一直「缓冲中」。
- **跳过工具调用事件**：SSE 里 `chain_type` 是 `reasoning` / `tool_call` / `tool_call_result` 的 `plain` 事件不显示，否则工具调用的 JSON 会混进正文。
- **失败自动换会话重试**：`new_session` 偶发 `ProtocolException`，内部重试 3 次；发消息失败会换新会话再来一次。

更细的接口与字段说明见 [`docs/PROTOCOL.md`](docs/PROTOCOL.md)。

## 构建

不需要 Gradle。

```bash
# Linux / macOS
ANDROID_SDK_ROOT=~/Android/Sdk ./build.sh

# Windows
pwsh -File build.ps1
```

产物在 `dist/大肥鱼-<版本>.apk`。

要求：JDK 8+（`javac`、`keytool` 在 PATH 里）、Android SDK 的 `build-tools` 和任意一个 `platform`。首次构建会自动生成 `debug.keystore`（密码 `android`）。细节与手动步骤见 [`BUILDING.md`](BUILDING.md)。

## 服务端（想听歌才需要）

手表带宽只有 ~160KB/s，机器人发的歌是 40MB 级 wav，直接播必卡。仓库里的 [`server/`](server/) 提供了转码桥 + systemd 单元 + nginx 片段 + 清理脚本，装完就能边下边播。只要文字聊天的话可以完全跳过。

## 目录结构

```
app/src/main/
  AndroidManifest.xml
  res/values/strings.xml
  java/com/fish/chat/
    MainActivity.java   界面、录音、气泡、播放、设置面板
    FishClient.java     探活 / 建会话 / 发消息(SSE) / 语音识别
    Net.java            HTTP 封装（12s 连接、90s 读）
    Recorder.java       16k 单声道 WAV 录音
    Json.java           迷你 JSON 解析
    Config.java         配置读写（界面 / config.txt / SharedPreferences）
server/                 可选：转码桥、systemd、nginx、清理脚本
docs/                   截图、协议说明
```

## 常见问题

**为什么回复要等整段？** 手表屏幕小、布局重排代价高，逐字刷会卡在第一次测量的宽度上。宁可多等两秒。

**为什么只能填自己的服务器？** App 不自带任何公共后端，也不内置别人的 token。每个人填自己的。

**充着电看不见界面？** OPPO Watch 的充电动画会全屏盖住所有应用，拿起来或等它结束就好，不是卡死。

**手表连不上服务器？** 先确认服务器地址在手表所在网络里真的能通。很多手表走蓝牙代理，只有 80/443 出得去，这种情况下用 nginx 把后台反代到 80。

**能用别的机器人吗？** 只要接口是 AstrBot 的 WebChat 那一套就能用；换别的后端要改 `FishClient`。

## 隐私

App 会把你说的话录音上传到你配置的语音识别服务，把识别结果发给你的机器人服务器。除此之外不采集任何东西，没有统计、没有上报、没有账号体系。详见 [`PRIVACY.md`](PRIVACY.md)。

注意：token 和 ASR key 以明文存在手表上（`config.txt` 与 SharedPreferences），别在共用设备上填长期有效的凭证。

## 贡献

欢迎 issue / PR。提交前请看一眼 [`CONTRIBUTING.md`](CONTRIBUTING.md)。

## 源码

- GitHub：<https://github.com/cui-0629/fishchat>
- Gitee：<https://gitee.com/xvanxvan/fishchat>

## 许可

[MIT](LICENSE)

## 致谢

- [AstrBot](https://github.com/AstrBotDevs/AstrBot) —— 机器人本体与 WebChat 接口
- [NapCat](https://github.com/NapNeko/NapCatQQ) —— QQ 侧协议端
- ffmpeg —— 服务端转码
