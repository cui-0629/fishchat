# 协议与接口说明

这里记这个 App 实际用到的接口、字段和踩过的坑，方便对着 AstrBot 的源码/版本排查。

## 基地址

所有请求打到一个基地址，App 里就是「服务器地址」那一栏，例如：

```
http://1.2.3.4:8080/fish                  # 经 nginx 反代
http://1.2.3.4:6185                      # 或直连 AstrBot dashboard
```

反代的好处是可以统一走 80/443、顺便把音频也挂在同一个域名下。

## 1. 探活

```
GET /api/v1/chat/configs
Authorization: Bearer <token>
```

用来判断服务器在不在、token 对不对。返回 200 就算通。

## 2. 建会话

```
GET /api/chat/new_session?platform_id=webchat
Authorization: Bearer <token>
```

注意是 **GET**，不是 POST。返回里的 `data.session_id` 就是要用的会话 id。

这个接口偶发 `ProtocolException`（连接被掐），App 里重试 3 次。

## 3. 发消息（SSE）

```
POST /api/chat/send
Authorization: Bearer <token>
Content-Type: application/json

{
  "session_id": "xxxx",
  "message": "你好",
  "flags": { "enable_streaming": false, "enable_reasoning": false }
}
```

响应是 `text/event-stream`。手表侧只关心这几种事件：

| 事件 | 内容 | 处理 |
| --- | --- | --- |
| `session_id` | 会话 id | 记下来 |
| `plain` | `data` 是文本片段 | 累加；但 `chain_type` 为 `reasoning` / `tool_call` / `tool_call_result` 的**跳过** |
| `record` | `data` 形如 `[RECORD]20261217131652859_e9c0.wav` | 记下文件名，准备播放 |
| `attachment_saved` | `data.id`、`data.type=record` | 同上，另一种携带方式 |
| `complete` / `end` | 结束 | 把累加文本上屏 |

为什么必须关流式：`enable_streaming=false` 时服务端一次性返回完整结果，App 只在 `complete` 后建一个气泡。开着流式，手表会逐字 `setText`，布局反复测量，最终卡在第一次算出的宽度上。

为什么必须关思考过程：开着的话，`reasoning` 的片段也会以 `plain` 事件下发，屏幕上会出现一大段「思考中」。

## 4. 语音识别

```
POST https://api.deepseek.com/v1/tools/asr
Authorization: Bearer <asr_key>
Content-Type: multipart/form-data

file=<16k 单声道 16bit WAV>
```

返回 `{"text": "..."}`。任何兼容这个形状的服务都能填进来（OpenAI 的 `/v1/audio/transcriptions` 返回 `{"text":...}`，改一下地址即可）。

手表系统里没有 `RecognitionService`（OPPO Watch 2 的 ROM 没带），所以本地识别不可行，必须走云。

## 5. 音频

```
GET <base>/a/<文件名>.mp3
```

App 会把 `record` 事件里的文件名换成 `.mp3` 后缀再请求，由服务端的转码桥现场转码并缓存。请求必须带 `.mp3` 后缀，否则 MediaPlayer 按 wav 解析会卡在「缓冲中」。

转码参数：单声道、22050Hz、32kbps。一首 4 分钟的约 900KB，蓝牙代理带宽下 7 秒左右能开播。

## 6. 鉴权

token 是 AstrBot 后台签发的 JWT（HS256），payload 大致是：

```json
{"username": "astrbot", "exp": 2112755730}
```

App 把它塞进 `Authorization: Bearer <token>`。过期了就重新签一个，粘到设置里。

## 已知边界

- 只支持单轮「说一句、等一句」，不做并发。
- 不处理图片、表情包（手表也显示不了）。
- 工具调用过程的中间结果不展示，只展示最终 `plain` 文本和音频。
- 服务端版本不同，SSE 事件名可能有差异；这份说明对应 AstrBot 4.28.x。
