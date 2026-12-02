package com.aron.autobill;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.aron.autobill.core.Prefs;
import com.aron.autobill.core.SourcePolicy;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;

/**
 * 消息来源设置：逐个 App 决定「要不要监听它的通知/屏幕文字」。
 *
 * 出厂默认只有微信和支付宝开着 —— 这是用户明确要求的收敛：
 * 「别的都不听，我要用时自己开」。开关同时作用于通知通道和无障碍通道，
 * 避免关了通知监听却从读屏漏进来。
 */
public class SourceAppsActivity extends AppCompatActivity {

    private LinearLayout list;
    private TextView tvSummary;
    private final List<String> pkgs = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_source_apps);

        list = findViewById(R.id.ll_source_list);
        tvSummary = findViewById(R.id.tv_source_summary);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_reset_sources).setOnClickListener(v -> confirmReset());

        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        pkgs.clear();
        pkgs.addAll(SourcePolicy.knownPackages());

        list.removeAllViews();
        int onCount = 0;
        for (String p : pkgs) {
            if (SourcePolicy.enabled(p, Prefs.listenOverride(this, p))) onCount++;
        }
        tvSummary.setText("当前监听 " + onCount + " 个来源"
                + (Prefs.customListenCount(this) > 0
                    ? "（" + Prefs.customListenCount(this) + " 项已自定义）" : ""));

        // 默认开的排前面，其余按中文名
        List<String> sorted = new ArrayList<>();
        for (String p : pkgs) if (SourcePolicy.defaultEnabled(p)) sorted.add(p);
        for (String p : pkgs) if (!SourcePolicy.defaultEnabled(p)) sorted.add(p);

        for (String p : sorted) list.addView(buildRow(p));
    }

    private View buildRow(final String pkg) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(13), dp(14), dp(13));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.bottomMargin = dp(1);
        row.setLayoutParams(rp);
        row.setBackgroundColor(ContextCompat.getColor(this, R.color.card));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String name = SourcePolicy.label(pkg);
        TextView tvName = new TextView(this);
        tvName.setText(name);
        tvName.setTextSize(15);
        tvName.setTextColor(ContextCompat.getColor(this, R.color.ink));
        texts.addView(tvName);

        TextView tvSub = new TextView(this);
        boolean custom = Prefs.listenOverride(this, pkg) >= 0;
        tvSub.setText((SourcePolicy.defaultEnabled(pkg) ? "默认开" : "默认关")
                + (custom ? " · 已自定义" : "")
                + " · " + pkg);
        tvSub.setTextSize(10);
        tvSub.setTextColor(ContextCompat.getColor(this, R.color.ink_sub));
        tvSub.setPadding(0, dp(2), 0, 0);
        texts.addView(tvSub);
        row.addView(texts);

        final boolean on = SourcePolicy.enabled(pkg, Prefs.listenOverride(this, pkg));
        MaterialSwitch sw = new MaterialSwitch(this);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Prefs.setListenOverride(this, pkg,
                    isChecked ? SourcePolicy.OVERRIDE_ON : SourcePolicy.OVERRIDE_OFF);
            tvSub.setText((SourcePolicy.defaultEnabled(pkg) ? "默认开" : "默认关")
                    + " · 已自定义 · " + pkg);
            reload();
            Toast.makeText(this, name + (isChecked ? " · 已开启监听" : " · 已关闭监听"),
                    Toast.LENGTH_SHORT).show();
        });
        row.addView(sw);

        // 整行点击也能切换，开关命中区太小的时候更好点
        row.setOnClickListener(v -> {
            boolean now = SourcePolicy.enabled(pkg, Prefs.listenOverride(this, pkg));
            Prefs.setListenOverride(this, pkg,
                    now ? SourcePolicy.OVERRIDE_OFF : SourcePolicy.OVERRIDE_ON);
            reload();
        });

        return row;
    }

    private void confirmReset() {
        int n = Prefs.customListenCount(this);
        if (n == 0) {
            Toast.makeText(this, "已经是默认设置（只听微信/支付宝）", Toast.LENGTH_SHORT).show();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("恢复默认来源？")
                .setMessage("将清除 " + n + " 个自定义开关，只保留微信和支付宝。")
                .setPositiveButton("恢复", (d, w) -> {
                    Prefs.clearListenOverrides(this);
                    reload();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
