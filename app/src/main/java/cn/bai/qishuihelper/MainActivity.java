package cn.bai.qishuihelper;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private TextView status;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(48, 96, 48, 48);

        TextView title = new TextView(this);
        title.setText("汽水广告助手");
        title.setTextSize(26);
        ll.addView(title);

        status = new TextView(this);
        status.setTextSize(16);
        status.setPadding(0, 32, 0, 32);
        ll.addView(status);

        Button run = new Button(this);
        run.setText("一键运行");
        run.setTextSize(22);
        run.setOnClickListener(v -> {
            if (!isEnabled()) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                return;
            }
            AdClickService.STOPPED = false;
            try { startForegroundService(new Intent(this, AdClickService.class)); } catch (Exception ignored) {}
            Intent q = getPackageManager().getLaunchIntentForPackage(AdClickService.PKG);
            if (q != null) {
                q.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(q);
            }
        });
        ll.addView(run);

        Button stop = new Button(this);
        stop.setText("停止");
        stop.setOnClickListener(v -> AdClickService.STOPPED = true);
        ll.addView(stop);

        Button btn = new Button(this);
        btn.setText("打开无障碍设置");
        btn.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        ll.addView(btn);

        setContentView(ll);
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
        status.setText(on
            ? "状态：已开启\n打开汽水音乐，播放页右上角金币入口会自动点开，之后「继续领 → 广告 → 领取成功 → 领取奖励」全自动循环。\n关闭本应用的无障碍服务即可停用。"
            : "状态：未开启\n1. 点下面按钮，打开系统无障碍设置\n2. 找到「汽水广告助手」→ 开启（小米/红米若提示受限设置，按系统指引先允许）\n3. 回到汽水音乐，停在播放页即可");
    }

    private boolean isEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return enabled != null && (enabled.contains(getPackageName() + "/" + AdClickService.class.getName())
                || enabled.contains("AdClickService"));
    }
}
