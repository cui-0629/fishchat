package com.fish.chat;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** 大肥鱼：语音识别走 DeepSeek，聊天走服务器上的 AstrBot WebChat 接口。 */
public final class FishClient {

    public interface Stream {
        /** 机器人发来的音频文件名，例如 20261217131652859_e9c0.wav，可能没有。 */
        void onAudio(String file);

        void onText(String full);

        void onDone(String full);

        void onError(String message);
    }

    private final Config cfg;

    public FishClient(Config cfg) {
        this.cfg = cfg;
    }

    private Map<String, String> auth() {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Authorization", "Bearer " + Config.trimSlash(cfg.token));
        return h;
    }

    /** 服务器是否活着 + token 是否有效。 */
    public boolean ping() {
        try {
            Net.get(cfg.server + "/api/v1/chat/configs", auth());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public String newSession() throws IOException {
        IOException last = null;
        for (int i = 0; i < 3; i++) {
            try {
                String r = Net.get(cfg.server + "/api/chat/new_session?platform_id=webchat", auth());
                Map<String, Object> data = Json.obj(Json.obj(Json.parse(r)).get("data"));
                String id = Json.str(data, "session_id");
                if (id != null && id.length() > 0) return id;
                throw new IOException("会话创建失败");
            } catch (IOException e) {
                last = e;
                try { Thread.sleep(600); } catch (Exception ignore) { }
            }
        }
        throw last == null ? new IOException("会话创建失败") : last;
    }

    public String asr(File wav) throws IOException {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Authorization", "Bearer " + cfg.asrKey);
        String r = Net.postMultipart(cfg.asrUrl, h, "file", wav, "audio/wav", "a.wav");
        return Json.str(Json.obj(Json.parse(r)), "text");
    }

    public void send(String sessionId, String text, final Stream cb) {
        String body = "{\"session_id\":" + Json.quote(sessionId)
                + ",\"message\":" + Json.quote(text)
                + ",\"flags\":{\"enable_streaming\":false,\"enable_reasoning\":false}}";
        final StringBuilder sb = new StringBuilder();
        final boolean[] ended = {false};
        try {
            Net.postJsonStream(cfg.server + "/api/chat/send", auth(), body, new Net.Sink() {
                public boolean onLine(String line) {
                    if (line == null || line.length() == 0) return true;
                    if (!line.startsWith("data:")) return true;
                    String payload = line.substring(5).trim();
                    if (payload.length() == 0) return true;
                    Map<String, Object> m = Json.obj(Json.parse(payload));
                    String type = Json.str(m, "type");
                    if (type == null) return true;

                    if ("plain".equals(type)) {
                        String chain = Json.str(m, "chain_type");
                        if ("reasoning".equals(chain) || "tool_call".equals(chain)
                                || "tool_call_result".equals(chain)) return true; // 思考过程和工具调用不要
                        Object d = m.get("data");
                        if (d instanceof String) {
                            sb.append((String) d);
                            android.util.Log.d("fishsse", "plain+" + ((String) d).length() + " total=" + sb.length());
                            cb.onText(sb.toString());
                        }
                        return true;
                    }
                    if ("complete".equals(type)) {
                        Object d = m.get("data");
                        android.util.Log.d("fishsse", "complete: " + d);
                        if (d instanceof String && ((String) d).length() > 0) {
                            sb.setLength(0);
                            sb.append((String) d);
                            cb.onText(sb.toString());
                        }
                        return true;
                    }
                    if ("record".equals(type) || "file".equals(type)) {
                        Object d = m.get("data");
                        if (d instanceof String) {
                            String raw = (String) d;
                            int i = raw.lastIndexOf(']');
                            String name = i >= 0 ? raw.substring(i + 1).trim() : raw.trim();
                            if (name.length() > 0) {
                                android.util.Log.d("fishsse", "audio " + name);
                                cb.onAudio(name);
                            }
                        }
                        return true;
                    }
                    if ("end".equals(type)) {
                        ended[0] = true;
                        cb.onDone(sb.toString());
                        return false;
                    }
                    if ("error".equals(type)) {
                        ended[0] = true;
                        cb.onError(String.valueOf(m.get("data")));
                        return false;
                    }
                    return true;
                }
            });
            if (!ended[0]) {
                if (sb.length() > 0) cb.onDone(sb.toString());
                else cb.onError("没有收到回复");
            }        } catch (Exception e) {
            String msg = e.getMessage() == null ? "网络错误" : e.getMessage();
            if (msg.contains("401") || msg.contains("403")) msg = "token 失效了";
            cb.onError(msg);
        }
    }
}
