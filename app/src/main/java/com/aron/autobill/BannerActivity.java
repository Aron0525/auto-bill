package com.aron.autobill;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 记账全屏横幅（full-screen intent 的落地页）。
 *
 * <p>为什么要有它：MIUI 对普通横幅有自己的授权链（渠道重要性 + 悬浮通知 +
 * 悬浮窗权限），少一环就只闪图标不弹卡，App 侧查不了也锁不死。而
 * full-screen intent 是系统级的强横幅：屏幕亮着时系统把它当横幅弹出来，
 * 熄屏时直接拉起本页亮屏显示——微信收款语音播报走的同一条通道。
 * 普通横幅照旧发（两套并存），MIUI 什么都不缺的用户看到的第一眼和以前一样。
 *
 * <p>页面本身是透明的，中间浮一张深色金额卡片，2.6 秒自动消失；
 * 点一下进主界面。所以即使熄屏弹起，也只是亮几秒，不打断操作。
 */
public class BannerActivity extends Activity {

    public static final String EXTRA_TITLE = "banner_title";
    public static final String EXTRA_BODY = "banner_body";

    private final Handler auto = new Handler(Looper.getMainLooper());
    private final Runnable bye = new Runnable() {
        @Override public void run() { finish(); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 熄屏时也能显示：全屏意图 + turnScreenOn，API 27 以下做不到，走横幅兜底
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);

        String title = getIntent() == null ? "" : getIntent().getStringExtra(EXTRA_TITLE);
        String body = getIntent() == null ? "" : getIntent().getStringExtra(EXTRA_BODY);

        int dp = Math.round(getResources().getDisplayMetrics().density);

        // 根容器：透明，内容居中偏上（避开底部导航手势区）
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        root.setPadding(dp * 24, dp * 72, dp * 24, 0);

        // 卡片：深色圆角，金额第一眼可见
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp * 24, dp * 20, dp * 24, dp * 20);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0161A21);
        bg.setCornerRadius(dp * 18);
        card.setBackground(bg);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title == null || title.isEmpty() ? "已记账" : title);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(17);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        card.addView(tvTitle);

        TextView tvBody = new TextView(this);
        tvBody.setText(body == null ? "" : body);
        tvBody.setTextColor(0xFFB9C0CC);
        tvBody.setTextSize(13);
        tvBody.setGravity(Gravity.CENTER);
        tvBody.setPadding(0, dp * 6, 0, 0);
        card.addView(tvBody);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        root.addView(card, cardLp);
        setContentView(root);

        // 点卡片进主界面；点空白处直接关掉
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent it = new Intent(BannerActivity.this, MainActivity.class);
                it.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(it);
                finish();
            }
        });
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        auto.postDelayed(bye, 2600);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        auto.removeCallbacks(bye);
    }
}
