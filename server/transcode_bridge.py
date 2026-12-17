#!/usr/bin/env python3
"""
大肥鱼 · 音频转码桥

手表带宽只有一百多 KB/s，AstrBot 发来的歌曲往往是 40MB 级的 wav，直接播会卡死。
这个小服务把 /a/<文件名>.mp3 的请求换成 ffmpeg 现场转码后的低码率 mp3，
并缓存到本地，第二次请求直接吐缓存。

用法（也可以用环境变量）：
    python3 transcode_bridge.py --attach /opt/astrbot/data/attachments \
        --cache /var/cache/fishaudio --port 6198 --ar 22050 --bitrate 32k

然后让 nginx 把 /fish/a/ 反代到 127.0.0.1:6198/a/。
"""
import argparse
import os
import subprocess
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import unquote

EXTS = (".wav", ".mp3", ".ogg", ".amr", ".silk", ".m4a", ".aac", ".flac")
CFG = {}


def find_src(name):
    """请求名可能是 x.mp3，源文件其实是 x.wav，按 stem 反查。"""
    p = os.path.join(CFG["attach"], name)
    if os.path.isfile(p):
        return p
    stem = os.path.splitext(name)[0]
    for e in EXTS:
        q = os.path.join(CFG["attach"], stem + e)
        if os.path.isfile(q):
            return q
    return None


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def do_GET(self):
        if not self.path.startswith("/a/"):
            self.send_error(404)
            return
        name = os.path.basename(unquote(self.path[3:].split("?")[0]))
        if not name:
            self.send_error(404)
            return
        src = find_src(name)
        if not src:
            self.send_error(404)
            return

        stem = os.path.splitext(name)[0]
        mp3 = os.path.join(CFG["cache"], stem + ".mp3")
        if not os.path.isfile(mp3):
            # 注意临时文件后缀必须是 .mp3 结尾，否则 ffmpeg 认不出格式
            tmp = os.path.join(CFG["cache"], stem + ".tmp.mp3")
            r = subprocess.run(
                ["ffmpeg", "-y", "-i", src, "-vn", "-ac", "1",
                 "-ar", str(CFG["ar"]), "-b:a", CFG["bitrate"], tmp],
                capture_output=True,
            )
            if r.returncode != 0 or not os.path.isfile(tmp):
                self.send_error(500, r.stderr.decode("utf-8", "ignore")[-400:])
                return
            os.replace(tmp, mp3)

        size = os.path.getsize(mp3)
        self.send_response(200)
        self.send_header("Content-Type", "audio/mpeg")
        self.send_header("Content-Length", str(size))
        self.end_headers()
        try:
            with open(mp3, "rb") as f:
                while True:
                    b = f.read(65536)
                    if not b:
                        break
                    self.wfile.write(b)
        except Exception:
            pass

    def log_message(self, *a):
        pass


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--attach", default="/opt/astrbot/data/attachments", help="AstrBot 附件目录")
    ap.add_argument("--cache", default="/var/cache/fishaudio", help="转码缓存目录")
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=6198)
    ap.add_argument("--ar", type=int, default=22050, help="采样率，越低越省流量")
    ap.add_argument("--bitrate", default="32k", help="mp3 码率")
    a = ap.parse_args()

    CFG.update(attach=a.attach, cache=a.cache, ar=a.ar, bitrate=a.bitrate)
    os.makedirs(CFG["cache"], exist_ok=True)
    print("serving on http://%s:%d/a/  attach=%s cache=%s" % (a.host, a.port, a.attach, a.cache))
    ThreadingHTTPServer((a.host, a.port), Handler).serve_forever()


if __name__ == "__main__":
    main()
