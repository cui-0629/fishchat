package com.fish.chat;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** 手表端：按住说话 → 语音转文字 → 发给服务器上的大肥鱼 → 流式显示回复。 */
public class MainActivity extends Activity {

    private static final int BG = 0xFF070B10;
    private static final int PANEL = 0xFF121A22;
    private static final int ACCENT = 0xFF25D0C0;
    private static final int TXT = 0xFFE6F1F3;
    private static final int DIM = 0xFF6B7A85;
    private static final int MINE_BG = 0xFF1B5C55;
    private static final int MINE_TX = 0xFFDDF7F2;
    private static final int WARN = 0xFFE8584F;
    private static final int IDLE_BG = 0xFF22303A;

    private Config cfg;
    private FishClient client;
    private Recorder recorder;
    private File wavFile;
    private MediaPlayer player;
    private String lastSong;
    private TextView songBubble;

    private LinearLayout feed;
    private LinearLayout rootView;
    private FrameLayout stage;
    private View sheet;
    private ScrollView scroll;
    private TextView status;
    private TextView talk;
    private TextView reply;
    private TextView hint;
    /** 圆屏手表（如 Watch 4 圆表）：内容要往里缩，方表为 false。 */
    private boolean isRound;

    private String sessionId;
    private volatile boolean busy;
    private boolean recording;
    private final Handler ui = new Handler(Looper.getMainLooper());

    /**
     * 屏幕自适应：所有方表（320~500 像素宽）都能用。
     *
     * 做法是把 densityDpi 按「短边相对 186dp」缩放，改完之后全 App 的 dp / sp
     * 一起等比放大或缩小，不用在每个 View 上写系数。
     * 372×430（OPPO Watch 2）算 1.0 基准；小表缩到 0.86，大表放到 1.18。
     */
    @Override
    protected void attachBaseContext(Context base) {
        Context c = fitScreen(base);
        super.attachBaseContext(c);
    }

    private static Context fitScreen(Context base) {
        try {
            DisplayMetrics dm = base.getResources().getDisplayMetrics();
            float shortDp = Math.min(dm.widthPixels, dm.heightPixels) / dm.density;
            float s = shortDp / 186f;
            if (s < 0.86f) s = 0.86f;
            if (s > 1.18f) s = 1.18f;
            if (Math.abs(s - 1f) < 0.04f) return base;
            Configuration cfg = new Configuration(base.getResources().getConfiguration());
            cfg.densityDpi = Math.round(cfg.densityDpi * s);
            return base.createConfigurationContext(cfg);
        } catch (Throwable t) {
            return base;
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        cfg = Config.load(this);
        try {
            isRound = getResources().getConfiguration().isScreenRound();
        } catch (Throwable ignore) { }
        client = new FishClient(cfg);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        try {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } catch (Throwable ignore) { }
        wavFile = new File(getCacheDir(), "q.wav");
        cleanCache();
        build();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 11);
        }
        connect();
        debugEntry();
        if (!cfg.ready()) {
            // 还没配过接口：直接把设置面板掀起来
            rootView.postDelayed(new Runnable() {
                public void run() {
                    openSheet();
                    toast("先填服务器地址和 token");
                }
            }, 800);
        }
    }

    @Override
    protected void onNewIntent(android.content.Intent it) {
        super.onNewIntent(it);
        setIntent(it);
        closeSheet();
        debugEntry();
    }

    /** 每次启动清掉两天前的临时录音，别让缓存一直长。 */    private void cleanCache() {        try {
            File dir = getCacheDir();
            File[] fs = dir.listFiles();
            if (fs == null) return;
            long now = System.currentTimeMillis();
            for (File f : fs) {
                if (now - f.lastModified() > 2L * 24 * 3600 * 1000) f.delete();
            }
        } catch (Exception ignore) { }
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private GradientDrawable pill(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        if (isRound) {
            // 圆表要往里缩一圈，不然文字会被弧边切掉；方表正常留白
            root.setPadding(dp(15), dp(17), dp(15), dp(15));
        } else {
            root.setPadding(dp(8), dp(5), dp(8), dp(7));
        }

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(20)));

        TextView title = new TextView(this);
        title.setText("大肥鱼");
        title.setTextSize(12f);
        title.setTextColor(ACCENT);
        title.getPaint().setFakeBoldText(true);
        // 接口设置的入口藏在这里：长按标题弹出
        title.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                openSheet();
                return true;
            }
        });
        top.addView(title);

        status = new TextView(this);
        status.setText("连接中");
        status.setTextSize(8.5f);
        status.setTextColor(DIM);
        status.setGravity(Gravity.CENTER);
        status.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(status);

        TextView fresh = new TextView(this);
        fresh.setText("新话题");
        fresh.setTextSize(8.5f);
        fresh.setTextColor(DIM);
        fresh.setPadding(dp(4), dp(2), 0, dp(2));
        fresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                newTopic();
            }
        });
        top.addView(fresh);
        root.addView(top);

        scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        feed = new LinearLayout(this);
        feed.setOrientation(LinearLayout.VERTICAL);
        feed.setPadding(0, dp(2), 0, dp(2));
        scroll.addView(feed, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll);

        // 说话的按钮（玩法条已去掉）
        talk = new TextView(this);
        talk.setText("按住 说话");
        talk.setTextSize(11.5f);
        talk.setTextColor(0xFF04201D);
        talk.getPaint().setFakeBoldText(true);
        talk.setGravity(Gravity.CENTER);
        talk.setBackground(pill(ACCENT, 26));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        blp.topMargin = dp(4);
        if (isRound) {
            blp.leftMargin = dp(4);
            blp.rightMargin = dp(4);
        }        talk.setLayoutParams(blp);
        talk.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    if (busy) return true;
                    startRec();
                    return true;
                }
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    if (recording) stopRec(a == MotionEvent.ACTION_CANCEL);
                    return true;
                }
                return false;
            }
        });
        root.addView(talk);

        stage = new FrameLayout(this);
        stage.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(stage);
        rootView = root;
        hint = new TextView(this);
        hint.setText("长按下面的青色按钮，说完松手就发出去。");
        hint.setTextSize(9.5f);
        hint.setTextColor(DIM);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(8), dp(10), dp(8), dp(10));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(6);
        hint.setLayoutParams(hlp);
        feed.addView(hint);
    }

    private void dropHint() {
        if (hint != null && hint.getParent() != null) {
            ((ViewGroup) hint.getParent()).removeView(hint);
        }
    }

    // ---------- 接口设置（长按标题打开） ----------

    private void openSheet() {
        if (sheet != null) return;
        if (recording || busy) {
            toast("先等这一轮说完");
            return;
        }

        final FrameLayout mask = new FrameLayout(this);
        mask.setBackgroundColor(0xF5070B10);
        mask.setPadding(isRound ? dp(14) : dp(5), isRound ? dp(16) : dp(4),
                isRound ? dp(14) : dp(5), isRound ? dp(14) : dp(4));

        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(false);
        sc.setVerticalScrollBarEnabled(false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(3), dp(2), dp(3), dp(4));
        sc.addView(box, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams scp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        scp.bottomMargin = dp(38);
        mask.addView(sc, scp);

        TextView head = new TextView(this);
        head.setText("接口设置");
        head.setTextSize(11f);
        head.setTextColor(ACCENT);
        head.getPaint().setFakeBoldText(true);
        box.addView(head);

        TextView sub = new TextView(this);
        sub.setText("填完点保存，立刻按新接口重连。留空表示不用。");
        sub.setTextSize(7.5f);
        sub.setTextColor(DIM);
        sub.setPadding(0, dp(1), 0, dp(2));
        box.addView(sub);

        final EditText fServer = field(box, "服务器地址",
                cfg.server, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText fToken = field(box, "token",
                cfg.token, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        final EditText fAsrUrl = field(box, "语音识别地址",
                cfg.asrUrl, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText fAsrKey = field(box, "语音识别 key",
                cfg.asrKey, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        final EditText fVol = field(box, "放歌音量 %（0-100）",
                String.valueOf(cfg.volume), InputType.TYPE_CLASS_NUMBER);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        TextView save = btn("保存", ACCENT, 0xFF04201D);
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Config c = new Config();
                c.server = Config.trimSlash(fServer.getText().toString());
                c.token = fToken.getText().toString().trim();
                c.asrUrl = fAsrUrl.getText().toString().trim();
                c.asrKey = fAsrKey.getText().toString().trim();
                int vol = 70;
                try {
                    vol = Integer.parseInt(fVol.getText().toString().trim());
                } catch (Exception ignore) { }
                c.volume = Math.max(0, Math.min(100, vol));
                if (c.server.length() == 0) {
                    toast("服务器地址不能空");
                    return;
                }
                if (!Config.saveToFile(MainActivity.this, c)) {
                    toast("写配置文件失败");
                    return;
                }
                cfg = Config.load(MainActivity.this);
                client = new FishClient(cfg);
                sessionId = null;
                closeSheet();
                connect();
                toast("已保存，按新接口连接");
            }
        });
        row.addView(save);

        TextView cancel = btn("取消", PANEL, TXT);
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closeSheet();
            }
        });
        row.addView(cancel);

        TextView reset = btn("恢复默认", PANEL, DIM);
        reset.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Config.reset(MainActivity.this);
                cfg = Config.load(MainActivity.this);
                client = new FishClient(cfg);
                sessionId = null;
                closeSheet();
                connect();
                openSheet();
                toast("已清空，重新填一遍");
            }
        });
        row.addView(reset);

        TextView path = new TextView(this);
        path.setText("也可以直接改 /sdcard/Android/data/com.fish.chat/files/config.txt");
        path.setTextSize(6.5f);
        path.setTextColor(DIM);
        path.setPadding(0, dp(6), 0, 0);
        box.addView(path);

        FrameLayout.LayoutParams rfp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(32), Gravity.BOTTOM);
        rfp.leftMargin = dp(5);
        rfp.rightMargin = dp(5);
        rfp.bottomMargin = dp(4);
        mask.addView(row, rfp);

        sheet = mask;
        stage.addView(mask, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void closeSheet() {
        if (sheet != null) {
            try {
                ((ViewGroup) sheet.getParent()).removeView(sheet);
            } catch (Exception ignore) { }
            sheet = null;
        }
        try {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager)
                    getSystemService(Context.INPUT_METHOD_SERVICE);
            View f = getCurrentFocus();
            if (im != null && f != null) im.hideSoftInputFromWindow(f.getWindowToken(), 0);
        } catch (Exception ignore) { }
    }

    private EditText field(LinearLayout box, String label, String value, int type) {
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(7.5f);
        l.setTextColor(DIM);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(4);
        l.setLayoutParams(llp);
        box.addView(l);

        EditText e = new EditText(this);
        e.setText(value == null ? "" : value);
        e.setTextSize(8f);
        e.setTextColor(TXT);
        e.setHintTextColor(DIM);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setBackground(pill(PANEL, 7));
        e.setPadding(dp(5), dp(2), dp(5), dp(2));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(28));
        e.setLayoutParams(elp);
        box.addView(e);
        return e;
    }

    private TextView btn(String text, int bg, int fg) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(8.5f);
        b.setTextColor(fg);
        b.setGravity(Gravity.CENTER);
        b.getPaint().setFakeBoldText(true);
        b.setBackground(pill(bg, 9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.rightMargin = dp(3);
        b.setLayoutParams(lp);
        return b;
    }

    private void toast(String m) {
        try {
            Toast.makeText(this, m, Toast.LENGTH_SHORT).show();
        } catch (Exception ignore) { }
    }

    /** 充电界面会盖住屏幕，这里提供把当前界面直接画成图片的调试入口。 */
    private void scheduleShot() {
        final String path = getIntent().getStringExtra("shot");
        if (path == null) return;
        int delay = 4000;
        try {
            String d = getIntent().getStringExtra("shotdelay");
            if (d != null) delay = Integer.parseInt(d.trim()) * 1000;
        } catch (Exception ignore) { }
        rootView.postDelayed(new Runnable() {
            public void run() {
                try {
                    int w = rootView.getWidth() > 0 ? rootView.getWidth() : 372;
                    int h = rootView.getHeight() > 0 ? rootView.getHeight() : 430;
                    // 充电界面盖住时窗口不参与layout，这里强制走一遍测量
                    rootView.measure(
                            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                    rootView.layout(0, 0, w, h);
                    if (scroll != null) scroll.fullScroll(View.FOCUS_DOWN);
                    android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                            Math.max(1, w), Math.max(1, h),
                            android.graphics.Bitmap.Config.ARGB_8888);
                    android.graphics.Canvas c = new android.graphics.Canvas(bmp);
                    rootView.draw(c);
                    java.io.FileOutputStream fos = new java.io.FileOutputStream(new File(path));
                    bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos);
                    fos.close();
                    bmp.recycle();
                    android.util.Log.d("fishsse", "shot saved " + w + "x" + h);
                } catch (Exception e) {
                    android.util.Log.d("fishsse", "shot failed: " + e);
                }
            }
        }, delay);
    }

    // ---------- UI ----------

    private static final java.util.regex.Pattern URL_RE = java.util.regex.Pattern.compile(
            "https?://[^\\s，。；：！？、（）【】《》\"'<>]+");

    /** 手表既点不了也打不开网页，长链接折成一个标记，别把气泡撑满。 */
    private String tidy(String s) {
        if (s == null || s.indexOf("http") < 0) return s;
        java.util.regex.Matcher m = URL_RE.matcher(s);
        StringBuffer sb = new StringBuffer();
        int count = 0;
        while (m.find()) {
            count++;
            m.appendReplacement(sb, "🔗链接");
        }
        m.appendTail(sb);
        String r = sb.toString().replaceAll("[ \\t]{2,}", " ").trim();
        String tail = r.replace("🔗链接", "").replaceAll("[\\s，。、\\-—:：()（）]", "");
        if (count > 0 && tail.length() == 0) {
            return "（它只发了个链接，手表打不开，让它直接说内容）";
        }
        return r;
    }

    private TextView addBubble(String text, boolean mine) {
        if (!mine) text = tidy(text);
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(9.5f);
        tv.setTextColor(mine ? MINE_TX : TXT);
        tv.setLineSpacing(dp(1.5f), 1f);
        tv.setBackground(pill(mine ? MINE_BG : PANEL, 8));
        tv.setPadding(dp(7), dp(5), dp(7), dp(5));
        tv.setTextIsSelectable(true);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = mine ? Gravity.END : Gravity.START;
        lp.topMargin = dp(4);
        if (mine) lp.leftMargin = dp(22);
        else lp.rightMargin = dp(16);
        feed.addView(tv, lp);
        scrollDown();
        return tv;
    }

    private void scrollDown() {
        feed.requestLayout();
        scroll.post(new Runnable() {
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
        scroll.postDelayed(new Runnable() {
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
                android.util.Log.d("fishsse", "feed children=" + feed.getChildCount()
                        + " feedH=" + feed.getHeight() + " scrollH=" + scroll.getHeight()
                        + " y=" + scroll.getScrollY());
            }
        }, 150);
    }

    private void setStatus(final String text, final int color) {
        ui.post(new Runnable() {
            public void run() {
                status.setText(text);
                status.setTextColor(color);
            }
        });
    }

    private void setBusy(final boolean v) {
        busy = v;
        ui.post(new Runnable() {
            public void run() {
                if (v) {
                    talk.setBackground(pill(IDLE_BG, 26));
                    talk.setTextColor(DIM);
                    talk.setText("等一下…");
                } else {
                    talk.setBackground(pill(ACCENT, 26));
                    talk.setTextColor(0xFF04201D);
                    talk.setText("按住 说话");
                }
            }
        });
    }

    // ---------- 连接 ----------

    private void connect() {
        if (!cfg.ready()) {
            setStatus("未设置接口", WARN);
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                if (!client.ping()) {
                    setStatus("连不上服务器", WARN);
                    ui.post(new Runnable() {
                        public void run() {
                            addBubble("服务器没连上，检查一下网络。", false);
                        }
                    });
                    return;
                }
                SharedPreferences sp = getSharedPreferences("cfg", Context.MODE_PRIVATE);
                String sid = sp.getString("session", "");
                if (sid == null || sid.length() == 0) {
                    try {
                        sid = client.newSession();
                        sp.edit().putString("session", sid).apply();
                    } catch (Exception e) {
                        setStatus("会话失败", WARN);
                        return;
                    }
                }
                sessionId = sid;
                setStatus("在线", ACCENT);
            }
        }).start();
    }

    private void newTopic() {
        feed.removeAllViews();
        sessionId = null;
        getSharedPreferences("cfg", Context.MODE_PRIVATE).edit().remove("session").apply();
        setStatus("新话题", DIM);
        if (hint != null) {
            if (hint.getParent() != null) ((ViewGroup) hint.getParent()).removeView(hint);
            feed.addView(hint);
        }
        new Thread(new Runnable() {
            public void run() {
                try {
                    String sid = client.newSession();
                    getSharedPreferences("cfg", Context.MODE_PRIVATE).edit().putString("session", sid).apply();
                    sessionId = sid;
                    setStatus("在线", ACCENT);
                } catch (Exception e) {
                    setStatus("会话失败", WARN);
                }
            }
        }).start();
    }

    // ---------- 录音 ----------

    private void startRec() {
        vibrate(25);
        recorder = new Recorder();
        if (!recorder.start(wavFile)) {
            recorder = null;
            setStatus("没有录音权限", WARN);
            return;
        }
        recording = true;
        talk.setBackground(pill(WARN, 22));
        talk.setTextColor(0xFFFFFFFF);
        talk.setText("松开 发送");
    }

    private void stopRec(boolean cancelled) {
        recording = false;
        talk.setBackground(pill(ACCENT, 26));
        talk.setTextColor(0xFF04201D);
        talk.setText("按住 说话");
        if (recorder == null) return;
        if (cancelled) {
            recorder.cancel();
            recorder = null;
            return;
        }
        File f = recorder.stop();
        recorder = null;
        if (f == null || f.length() < 9000) {
            setStatus("说得太短了", DIM);
            return;
        }
        ask(f);
    }

    // ---------- 识别 + 发送 ----------

    private void ask(final File wav) {
        setBusy(true);
        setStatus("识别中…", DIM);
        new Thread(new Runnable() {
            public void run() {
                String text;
                try {
                    text = client.asr(wav);
                } catch (Exception e) {
                    setBusy(false);
                    setStatus("识别失败", WARN);
                    final String msg = e.getMessage() == null ? "" : e.getMessage();
                    ui.post(new Runnable() {
                        public void run() {
                            addBubble("没听清（" + msg + "）", false);
                        }
                    });
                    return;
                }
                final String q = text == null ? "" : text.trim();
                if (q.length() == 0) {
                    setBusy(false);
                    setStatus("没听清", DIM);
                    return;
                }
                sendText(q);
            }
        }).start();
    }

    private void dropPlaceholder() {
        if (reply != null) {
            feed.removeView(reply);
            reply = null;
        }
    }

    /** 放机器人发来的歌：走服务器上转成 mp3 的通道，手表直接流播。 */
    private void playSong(final String file) {
        lastSong = file;
        // 手表外放默认可能很小，按配置拉到七成
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int pct = cfg.volume <= 0 ? 70 : cfg.volume;
            int want = Math.max(1, Math.min(max, Math.round(max * pct / 100f)));
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) < want) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, want, 0);
            }
        } catch (Exception ignore) { }
        // 服务器给的是转好的 mp3，后缀也用 .mp3，免得播放器按 wav 解析
        final String url = cfg.server + "/a/" + file.replaceAll("\\.[A-Za-z0-9]+$", ".mp3");
        try {
            if (player != null) {
                player.release();
                player = null;
            }
            player = new MediaPlayer();
            player.setAudioStreamType(AudioManager.STREAM_MUSIC);
            player.setDataSource(url);
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer mp) {
                    mp.start();
                    setStatus("放歌中", ACCENT);
                    if (songBubble != null) songBubble.setText("🔊 正在放…");
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) {
                    setStatus("在线", ACCENT);
                    if (songBubble != null) {
                        songBubble.setText("🔊 放完了，点这里再听一遍");
                    }
                }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    setStatus("放不了", WARN);
                    if (songBubble != null) songBubble.setText("🔊 这段没放出来");
                    return true;
                }
            });
            if (songBubble != null) {
                songBubble.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if (lastSong != null) playSong(lastSong);
                    }
                });
            }
            player.prepareAsync();
            setStatus("缓冲中…", DIM);
        } catch (Exception e) {
            android.util.Log.d("fishsse", "play fail " + e);
            setStatus("放不了", WARN);
        }
    }

    private void sendText(final String q) {
        ui.post(new Runnable() {
            public void run() {
                dropHint();
                addBubble(q, true);
                reply = addBubble("…", false);
                reply.setTextColor(DIM);
            }
        });
        // 手表点不了网页，但语音和歌能放，只在真正发出去的文本里说明，气泡上不显示
        final String out = q + "\n（我在手表上看，屏幕很小：别发网页链接；要发东西就直接发语音或者歌，我能听）";
        setStatus("对方正在说…", DIM);
        new Thread(new Runnable() {
            public void run() {
                String lastErr = null;
                for (int attempt = 1; attempt <= 2; attempt++) {
                    if (sessionId == null) {
                        try {
                            sessionId = client.newSession();
                            getSharedPreferences("cfg", Context.MODE_PRIVATE).edit()
                                    .putString("session", sessionId).apply();
                        } catch (Exception e) {
                            android.util.Log.d("fishsse", "newSession failed: " + e);
                            lastErr = "会话失败";
                            sessionId = null;
                            continue;
                        }
                    }
                    final boolean[] ok = {false};
                    final String[] err = {null};
                    final String[] audio = {null};
                    client.send(sessionId, out, new FishClient.Stream() {
                        public void onAudio(final String file) {
                            audio[0] = file;
                        }

                        public void onText(final String full) {
                            // 手表上流式逐字更新容易触发布局抖动，统一等整段再出
                        }

                        public void onDone(final String full) {
                            ok[0] = true;
                            final String song = audio[0];
                            ui.post(new Runnable() {
                                public void run() {
                                    dropPlaceholder();
                                    if (song != null) {
                                        String brief = full == null ? "" : full.trim();
                                        if (brief.length() > 90) brief = brief.substring(0, 90) + "…";
                                        if (brief.length() > 0) addBubble(brief, false);
                                        songBubble = addBubble("🔊 唱了首歌，正在放…", false);
                                        scrollDown();
                                        playSong(song);
                                    } else {
                                        addBubble(full.length() > 0 ? full : "（这条不是文字，手表显示不了）", false);
                                        scrollDown();
                                    }
                                }
                            });
                            setBusy(false);
                            setStatus("在线", ACCENT);
                        }

                        public void onError(final String msg) {
                            err[0] = msg;
                        }
                    });
                    if (ok[0]) return;
                    lastErr = err[0];
                    android.util.Log.d("fishsse", "send fail attempt=" + attempt + " " + lastErr);
                    // 会话多半已失效，重来一次并换新会话
                    sessionId = null;
                }
                final String msg = lastErr == null ? "没有回复" : lastErr;
                ui.post(new Runnable() {
                    public void run() {
                        dropPlaceholder();
                        addBubble("没连上：" + msg, false);
                        scrollDown();
                    }
                });
                setBusy(false);
                setStatus("出错", WARN);
            }
        }).start();
    }

    // ---------- 调试 ----------

    /** adb 调试口：--es q 直接发文字；--es wav 灌一段音频走识别。 */
    private void debugEntry() {
        final String dq = getIntent().getStringExtra("q");
        final String dw = getIntent().getStringExtra("wav");
        scheduleShot();
        final String draw = getIntent().getStringExtra("raw");
        if (draw != null) {
            addBubble(draw, false);
            return;
        }
        if (dq == null && dw == null) return;
        setBusy(true);
        rootView.postDelayed(new Runnable() {
            public void run() {
                new Thread(new Runnable() {
                    public void run() {
                        try {
                            // 等首页把会话建好，避免和 connect 抢
                            for (int i = 0; i < 20 && sessionId == null; i++) {
                                Thread.sleep(500);
                            }
                            if (dq != null && dq.trim().length() > 0) {
                                setStatus("发送中…", DIM);
                                sendText(dq.trim());
                                return;
                            }
                            if (dw != null) {
                                File src = new File(dw);
                                if (!src.exists()) {
                                    setBusy(false);
                                    setStatus("文件不在", WARN);
                                    return;
                                }
                                File tmp = new File(getCacheDir(), "dbg.wav");
                                java.io.FileInputStream in = new java.io.FileInputStream(src);
                                java.io.FileOutputStream out = new java.io.FileOutputStream(tmp);
                                byte[] b = new byte[8192];
                                int n;
                                while ((n = in.read(b)) > 0) out.write(b, 0, n);
                                in.close();
                                out.close();
                                ask(tmp);
                            }
                        } catch (Exception e) {
                            android.util.Log.d("fishsse", "debug failed: " + e);
                            setBusy(false);
                            setStatus("调试失败", WARN);
                        }
                    }
                }).start();
            }
        }, 1200);
    }

    private void vibrate(int ms) {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.vibrate(ms);
        } catch (Exception ignore) { }
    }

    @Override
    protected void onDestroy() {
        if (recorder != null) {
            recorder.cancel();
            recorder = null;
        }
        if (player != null) {
            try {
                player.release();
            } catch (Exception ignore) { }
            player = null;
        }
        super.onDestroy();
    }
}
