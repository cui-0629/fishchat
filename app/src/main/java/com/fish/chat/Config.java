package com.fish.chat;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;

/**
 * 接口配置：服务器地址 / 鉴权 token / 语音识别。
 * <p>
 * 这里是「开箱默认值」，仓库里一律留空，使用者自己填：
 * 1) 长按 App 左上角标题，弹出设置界面直接填；
 * 2) 或者改 /sdcard/Android/data/com.fish.chat/files/config.txt（app 会自动生成模板）。
 * 文件存在时以文件为准。
 */
public class Config {

    /** 服务器地址，例如 http://1.2.3.4:6185 或它前面的反代路径（不带结尾斜杠）。 */
    public String server = "";
    /** 后台签发的 token（Authorization: Bearer xxx），只用来读写聊天接口。 */
    public String token = "";

    /** 语音识别接口，兼容返回 {"text": "..."} 的服务（DeepSeek / OpenAI / 自建）。 */
    public String asrUrl = "https://api.deepseek.com/v1/tools/asr";
    public String asrKey = "";

    /** 放歌时把外放音量拉到的百分比。 */
    public int volume = 70;

    public boolean ready() {
        return server != null && server.trim().length() > 0;
    }

    public static Config load(Context c) {
        Config f = new Config();
        File ext = extFile(c);
        if (ext != null && ext.isFile()) {
            applyFile(f, ext);
            return f;
        }
        SharedPreferences sp = c.getSharedPreferences("cfg", Context.MODE_PRIVATE);
        f.server = sp.getString("server", f.server);
        f.token = sp.getString("token", f.token);
        f.asrUrl = sp.getString("asrUrl", f.asrUrl);
        f.asrKey = sp.getString("asrKey", f.asrKey);
        f.server = trimSlash(f.server);
        writeTemplate(ext, f);
        return f;
    }

    /** /sdcard/Android/data/com.fish.chat/files/config.txt，不需要存储权限。 */
    public static File extFile(Context c) {
        try {
            File dir = c.getExternalFilesDir(null);
            return dir == null ? null : new File(dir, "config.txt");
        } catch (Exception e) {
            return null;
        }
    }

    private static void applyFile(Config f, File file) {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.length() == 0 || line.startsWith("#")) continue;
                int i = line.indexOf('=');
                if (i <= 0) continue;
                String k = line.substring(0, i).trim().toLowerCase();
                String v = line.substring(i + 1).trim();
                if (k.equals("server") || k.equals("url")) f.server = trimSlash(v);
                else if (k.equals("token")) f.token = v;
                else if (k.equals("asr_url") || k.equals("asr")) f.asrUrl = v;
                else if (k.equals("asr_key")) f.asrKey = v;
                else if (k.equals("volume")) {
                    try {
                        f.volume = Math.max(0, Math.min(100, Integer.parseInt(v)));
                    } catch (Exception ignore) { }
                }
            }
            r.close();
        } catch (Exception ignore) { }
    }

    private static void writeTemplate(File ext, Config f) {
        if (ext == null || ext.isFile()) return;
        save(ext, f);
    }

    /** 把当前这套写进配置文件（覆盖）。成功返回 true。 */
    public static boolean saveToFile(Context c, Config f) {
        File ext = extFile(c);
        if (ext == null) return false;
        return save(ext, f);
    }

    /** 删掉配置文件，下次加载回到内置默认。 */
    public static void reset(Context c) {
        try {
            File ext = extFile(c);
            if (ext != null && ext.isFile()) ext.delete();
        } catch (Exception ignore) { }
    }

    private static boolean save(File ext, Config f) {
        try {
            File dir = ext.getParentFile();
            if (dir != null && !dir.isDirectory()) dir.mkdirs();
            StringBuilder sb = new StringBuilder();
            sb.append("# 大肥鱼手表端 接口配置\n");
            sb.append("# 改完重启 App 生效。文件存在时以这里为准，删掉就回到内置默认。\n");
            sb.append("# 每行 key=value，# 开头是注释；等号右边留空表示这一项不用。\n");
            sb.append("# server 填 AstrBot 后台地址，可以是 http://IP:6185 或它前面的反代路径\n");
            sb.append("server=").append(trimSlash(f.server)).append("\n");
            sb.append("# token 是后台签发的 Bearer token\n");
            sb.append("token=").append(f.token == null ? "" : f.token.trim()).append("\n");
            sb.append("# 语音识别：返回 {\"text\":\"...\"} 的接口都能用\n");
            sb.append("asr_url=").append(f.asrUrl == null ? "" : f.asrUrl.trim()).append("\n");
            sb.append("asr_key=").append(f.asrKey == null ? "" : f.asrKey.trim()).append("\n");
            sb.append("# 放歌时的外放音量百分比 0-100\n");
            sb.append("volume=").append(f.volume).append("\n");
            FileOutputStream o = new FileOutputStream(ext);
            o.write(sb.toString().getBytes("UTF-8"));
            o.flush();
            o.close();
            return ext.isFile() && ext.length() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    public void save(Context c) {
        c.getSharedPreferences("cfg", Context.MODE_PRIVATE).edit()
                .putString("server", trimSlash(server))
                .putString("token", token == null ? "" : token.trim())
                .putString("asrUrl", asrUrl == null ? "" : asrUrl.trim())
                .putString("asrKey", asrKey == null ? "" : asrKey.trim())
                .apply();
    }

    public static String trimSlash(String s) {
        if (s == null) return "";
        s = s.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }
}
