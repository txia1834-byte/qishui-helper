package cn.bai.qishuihelper;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.TextView;

public class MainActivity extends Activity {
    private TextView tvStatus, tvHint, tvDot;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        tvStatus = findViewById(R.id.tvStatus);
        tvHint = findViewById(R.id.tvHint);
        tvDot = findViewById(R.id.tvDot);

        findViewById(R.id.btnRun).setOnClickListener(v -> {
            if (!isEnabled()) { openA11y(); return; }
            AdClickService.STOPPED = false;
            try { startForegroundService(new Intent(this, AdClickService.class)); } catch (Exception ignored) {}
            Intent q = getPackageManager().getLaunchIntentForPackage(AdClickService.PKG);
            if (q != null) {
                q.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(q);
            }
        });
        findViewById(R.id.btnStop).setOnClickListener(v -> AdClickService.STOPPED = true);
        findViewById(R.id.btnA11y).setOnClickListener(v -> openA11y());
    }

    private void openA11y() {
        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    @Override protected void onResume() {
        super.onResume();
        boolean on = isEnabled();
        if (on) {
            try { startForegroundService(new Intent(this, AdClickService.class)); } catch (Exception ignored) {}
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
        }
        boolean connected = AdClickService.CONNECTED;
        if (!on) {
            tvStatus.setText("未开启");
            tvDot.setTextColor(getColor(R.color.textMuted));
            tvHint.setText("点下面按钮去系统里开启无障碍服务，然后回到这里点「一键运行」。");
        } else if (!connected) {
            tvStatus.setText("未运行");
            tvDot.setTextColor(0xFFF59E0B);
            tvHint.setText("系统把服务停掉了（装新版后会这样）：去 无障碍 → 汽水广告助手，关掉再打开一次即可。");
        } else {
            tvStatus.setText("已开启");
            tvDot.setTextColor(getColor(R.color.primary));
            tvHint.setText("已就绪。点「一键运行」会自动跳进汽水音乐并循环领取；切到其他 App 时不会点击。");
        }
    }

    private boolean isEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return enabled != null && (enabled.contains(getPackageName() + "/" + AdClickService.class.getName())
                || enabled.contains("AdClickService"));
    }
}
