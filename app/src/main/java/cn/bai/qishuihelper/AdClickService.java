package cn.bai.qishuihelper;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.accessibilityservice.GestureDescription;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

/**
 * 无障碍服务：只在汽水音乐前台时工作。
 * 1) 控件树里找 content-desc 含「金币入口」的节点 -> 点它打开金币面板
 * 2) 广告页/弹窗没有可读控件文本，改走「截屏 + ML Kit 中文 OCR」：
 *    领取成功 > 领取奖励 > 继续领 > 跳过，命中即点
 */
public class AdClickService extends AccessibilityService {
    private static final String TAG = "QishuiHelper";
    public static final String PKG = "com.luna.music";
    /** 「停止」按钮置 true，ticker 空转不点击；「一键运行」清回 false */
    public static volatile boolean STOPPED = false;
    /** 无障碍服务是否真的连上了（系统在 APK 更新后会停掉旧绑定） */
    public static volatile boolean CONNECTED = false;
    private static final long COOLDOWN_MS = 1200;
    private static final long TICK_MS = 700;
    private static final int NOTIF_ID = 1;
    private static final String CHANNEL_ID = "keepalive";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextRecognizer ocr;
    private boolean busy = false;
    private long lastActionAt = 0;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            try { tick(); } catch (Exception e) { Log.w(TAG, "tick: " + e); }
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        ocr = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        handler.post(ticker);
        CONNECTED = true;
        ensureForeground();
        Log.i(TAG, "service connected");
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        ensureForeground();
        try { return super.onStartCommand(intent, flags, startId); } catch (Exception e) { return START_STICKY; }
    }

    private void ensureForeground() {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID, "保活", NotificationManager.IMPORTANCE_LOW));
            Notification n = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("汽水广告助手运行中")
                .setContentText("只在汽水音乐前台时自动点广告")
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setOngoing(true)
                .build();
            startForeground(NOTIF_ID, n);
        } catch (Exception e) {
            Log.w(TAG, "startForeground failed: " + e);
        }
    }

    @Override public void onDestroy() {
        CONNECTED = false;
        handler.removeCallbacksAndMessages(null);
        if (ocr != null) ocr.close();
        super.onDestroy();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override public void onInterrupt() {}

    private void tick() {
        if (STOPPED) return;
        if (busy) return;
        if (SystemClock.elapsedRealtime() - lastActionAt < COOLDOWN_MS) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        String pkg = (root == null || root.getPackageName() == null) ? "null" : root.getPackageName().toString();
        if (!PKG.equals(pkg)) return;

        AccessibilityNodeInfo coin = findByDesc(root, "金币入口");
        if (coin != null && clickNode(coin)) {
            mark("金币入口(node)");
            return;
        }

        busy = true;
        takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
            @Override public void onSuccess(ScreenshotResult sr) {
                HardwareBuffer hb = sr.getHardwareBuffer();
                Bitmap wrapped = Bitmap.wrapHardwareBuffer(hb, sr.getColorSpace());
                Bitmap bmp = wrapped == null ? null : wrapped.copy(Bitmap.Config.ARGB_8888, false);
                hb.close();
                if (bmp == null) { busy = false; return; }
                ocr.process(InputImage.fromBitmap(bmp, 0))
                    .addOnSuccessListener(AdClickService.this::onOcr)
                    .addOnFailureListener(e -> { Log.w(TAG, "ocr: " + e); busy = false; });
            }

            @Override public void onFailure(int code) {
                Log.w(TAG, "screenshot failed " + code);
                busy = false;
            }
        });
    }

    private void onOcr(Text text) {
        busy = false;
        int bestPrio = 0;
        Rect bestBox = null;
        String bestLabel = null;
        Rect anchor = null;
        StringBuilder dbg = new StringBuilder();
        for (Text.TextBlock block : text.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                // ML Kit 常把简体认成繁体（領/賺），先归一
                String s = line.getText().replace(" ", "").replace("\n", "")
                    .replace("領", "领").replace("賺", "赚");
                Rect box = line.getBoundingBox();
                if (dbg.length() < 240) dbg.append(s).append('|');
                if (box == null || box.width() <= 0) continue;
                // 倒计时文案「34秒后可领取奖励X」里也含「领取奖励」，必须先排除
                if (s.matches(".*\\d+\\s*秒后.*")) continue;
                int prio = 0;
                // 弹窗「领取奖励」优先于右上角仍显示的「领取成功」，否则会一直点领取成功不进弹窗
                if (s.contains("领取奖励")) prio = 1;
                else if (s.contains("领取成功")) prio = 2;
                else if (s.contains("继续领")) prio = 3;
                else if (s.equals("跳过")) prio = 4;
                else if (s.equals("继续观看")) prio = 5;
                if (prio != 0 && (bestPrio == 0 || prio < bestPrio)) {
                    bestPrio = prio; bestBox = box; bestLabel = s;
                }
                // 按钮是白字绿底，ML Kit 常把「继续领」认错（如读成 国C191令0），
                // 用同一行左边文案「再看N次领第N天VIP」当锚点推按钮位置
                if (s.contains("再看") && (s.contains("领") || s.contains("VIP"))) anchor = box;
            }
        }
        if (bestBox == null && anchor != null) {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            tap((int) (dm.widthPixels * 0.861f), anchor.bottom + (int) (dm.heightPixels * 0.019f), "继续领(锚点)");
            return;
        }
        if (bestBox == null) {
            // 停在金币面板但没认出按钮：自己轻微滑一下（上下交替，最多 3 次），等价于用户手滑一下
            String all = dbg.toString();
            boolean panel = all.contains("金币收益") || all.contains("去提现") || all.contains("做任务") || all.contains("再看");
            if (panel && nudges < 3) nudgeScroll();
            return;
        }
        tap(bestBox.centerX(), bestBox.centerY(), bestLabel);
    }

    private int nudges = 0;

    /** 面板卡住时轻轻滑一下（上下交替），触发页面重绘后 OCR 往往就能认出「继续领」 */
    private void nudgeScroll() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int x = dm.widthPixels / 2;
        int y1 = (int) (dm.heightPixels * 0.42f);
        int y2 = (int) (dm.heightPixels * 0.50f);
        if ((nudges & 1) == 1) { int t = y1; y1 = y2; y2 = t; }
        nudges++;
        Path p = new Path();
        p.moveTo(x, y1);
        p.lineTo(x, y2);
        GestureDescription gd = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(p, 0, 250))
            .build();
        dispatchGesture(gd, null, null);
        lastActionAt = SystemClock.elapsedRealtime();
        Log.i(TAG, "nudge scroll " + nudges);
    }

    private void tap(int x, int y, String label) {
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription gd = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(p, 0, 60))
            .build();
        dispatchGesture(gd, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) { mark(label); }
            @Override public void onCancelled(GestureDescription g) { Log.w(TAG, "gesture cancelled"); }
        }, null);
    }

    private void mark(String label) {
        nudges = 0;
        lastActionAt = SystemClock.elapsedRealtime();
        Log.i(TAG, "tap " + label);
    }

    private AccessibilityNodeInfo findByDesc(AccessibilityNodeInfo node, String needle) {
        if (node == null) return null;
        CharSequence d = node.getContentDescription();
        if (d != null && d.toString().contains(needle)) return node;
        CharSequence t = node.getText();
        if (t != null && t.toString().contains(needle)) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo hit = findByDesc(node.getChild(i), needle);
            if (hit != null) return hit;
        }
        return null;
    }

    private boolean clickNode(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo cur = n;
        while (cur != null && !cur.isClickable()) cur = cur.getParent();
        if (cur == null) return false;
        if (cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        Rect r = new Rect();
        cur.getBoundsInScreen(r);
        if (r.width() > 0) {
            tap(r.centerX(), r.centerY(), "node-fallback");
            return true;
        }
        return false;
    }
}
