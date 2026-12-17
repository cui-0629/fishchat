# 服务端（可选）

手表端的聊天本身只需要一个能访问的 AstrBot WebChat 接口。这一层是**为了听歌**才需要的：
机器人发来的歌是 40MB 级 wav，手表带宽只有 ~160KB/s，直接播必卡。中间加个转码桥，把歌现转成 32k 单声道 mp3（一首约 900KB），7 秒左右就能开播。

## 目录

| 文件 | 作用 |
| --- | --- |
| `transcode_bridge.py` | 转码 + 缓存 + 提供 `/a/<文件名>.mp3` |
| `fishaudio.service` | systemd 单元 |
| `nginx-fish.conf` | nginx 反代片段（`/fish/` 聊天、`/fish/a/` 音频） |
| `clean.sh` | 定时清缓存 |

## 装法

```bash
mkdir -p /opt/fishaudio /opt/fishclean
cp transcode_bridge.py /opt/fishaudio/
cp fishaudio.service /etc/systemd/system/
cp clean.sh /opt/fishclean/ && chmod +x /opt/fishclean/clean.sh

systemctl daemon-reload && systemctl enable --now fishaudio
crontab -e      # 加一行：17 */6 * * * /opt/fishclean/clean.sh
```

把 `nginx-fish.conf` 里的两个 `location` 拼进站点配置，`nginx -t && systemctl reload nginx`。

## 自检

```bash
systemctl status fishaudio
curl -sI "http://127.0.0.1/fish/a/某个文件.mp3"     # 期望 200 + Content-Type: audio/mpeg
ls -lh /opt/fishaudio/cache/
```

## 两个坑

1. ffmpeg 输出临时文件后缀必须像 `.mp3`（脚本里用 `.tmp.mp3`），用 `.part` 会报
   `Unable to find a suitable output format`。
2. App 请求的 URL 后缀必须是 `.mp3`。内容其实是 mp3，但如果地址写成 `.wav`，
   手表的 MediaPlayer 会按 wav 解析，卡在「缓冲中」。脚本已支持按 stem 反查源文件。
