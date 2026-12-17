#!/usr/bin/env bash
# 大肥鱼 · 服务端缓存清理
# 装到 crontab：17 */6 * * * /opt/fishclean/clean.sh
# 目的：转码缓存和 AstrBot 附件目录都会一直长大，不定时清会把盘吃满。
set -u

CACHE="${FISH_CACHE:-/opt/fishaudio/cache}"
ATTACH="${FISH_ATTACH:-/opt/astrbot/data/attachments}"
LOG="${FISH_LOG:-/opt/fishclean/clean.log}"
KEEP_DAYS="${FISH_KEEP_DAYS:-3}"

mkdir -p "$(dirname "$LOG")"

# 转码后的 mp3
find "$CACHE" -type f -name '*.mp3' -mtime +"$KEEP_DAYS" -delete 2>/dev/null

# AstrBot 附件里的音频大文件（图片不动，避免聊天记录里的图挂掉）
find "$ATTACH" -maxdepth 1 -type f \
     \( -name '*.wav' -o -name '*.mp3' -o -name '*.amr' -o -name '*.silk' -o -name '*.m4a' \) \
     -mtime +"$KEEP_DAYS" -delete 2>/dev/null

echo "$(date '+%F %T') cleaned  cache=$(du -sh "$CACHE" 2>/dev/null | cut -f1) attach=$(du -sh "$ATTACH" 2>/dev/null | cut -f1)" >> "$LOG"
tail -n 500 "$LOG" > "$LOG.tmp" 2>/dev/null && mv "$LOG.tmp" "$LOG"
