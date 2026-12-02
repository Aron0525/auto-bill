package com.aron.autobill.core;

import android.content.Context;
import android.content.SharedPreferences;

/** 应用配置（SharedPreferences 存储） */
public class Prefs {

    private static final String FILE = "autobill_prefs";

    /** 自动记账总开关（关闭后无障碍服务不再解析落账） */
    public static boolean autoEnabled(Context c) {
        return sp(c).getBoolean("auto_enabled", true);
    }

    public static void setAutoEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("auto_enabled", v).apply();
    }

    /** 记账提醒顶部通知开关 */
    public static boolean notifyEnabled(Context c) {
        return sp(c).getBoolean("notify_enabled", true);
    }

    public static void setNotifyEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("notify_enabled", v).apply();
    }

    // ==================== 小米焦点通知 / 超级岛 ====================

    /**
     * 焦点通知开关（默认开）。
     *
     * <p>默认开是安全的：真正用不用还要过系统鉴权（canShowFocus），
     * 没开通小米开放平台服务的机器上这个开关等于空转，不会让通知变差。
     */
    public static boolean focusIslandEnabled(Context c) {
        return sp(c).getBoolean("focus_island_enabled", true);
    }

    public static void setFocusIslandEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("focus_island_enabled", v).apply();
    }

    /** canShowFocus 的缓存结果。false 有两种含义：没权限，或从未探测过 */
    public static boolean focusCanShow(Context c) {
        return sp(c).getBoolean("focus_can_show", false);
    }

    public static void setFocusCanShow(Context c, boolean v) {
        sp(c).edit().putBoolean("focus_can_show", v).apply();
    }

    /** 上次探测时间戳，0 = 从未探测 */
    public static long focusProbeAt(Context c) {
        return sp(c).getLong("focus_probe_at", 0L);
    }

    public static void setFocusProbeAt(Context c, long ts) {
        sp(c).edit().putLong("focus_probe_at", ts).apply();
    }

    /** 远程更新地址（update.json 的 URL），默认空 = 从未配置过 */
    public static String updateUrl(Context c) {
        return sp(c).getString("update_url", "");
    }

    public static void setUpdateUrl(Context c, String url) {
        sp(c).edit().putString("update_url", url == null ? "" : url).apply();
    }

    // ==================== 消息来源开关（默认只听微信/支付宝）====================

    /**
     * 用户对某个来源 App 的监听覆盖。
     *
     * @return -1 = 未指定（用 SourcePolicy 出厂默认：微信/支付宝开，其余关）；
     *         0 = 不监听，1 = 监听
     */
    public static int listenOverride(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return -1;
        return sp(c).getInt("listen_" + pkg, -1);
    }

    public static void setListenOverride(Context c, String pkg, int v) {
        if (pkg == null || pkg.isEmpty()) return;
        if (v < 0) {
            sp(c).edit().remove("listen_" + pkg).apply();
        } else {
            sp(c).edit().putInt("listen_" + pkg, v).apply();
        }
    }

    /** 有多少个来源被用户自定义过 */
    public static int customListenCount(Context c) {
        int n = 0;
        for (String k : sp(c).getAll().keySet()) {
            if (k.startsWith("listen_")) n++;
        }
        return n;
    }

    public static void clearListenOverrides(Context c) {
        SharedPreferences.Editor e = sp(c).edit();
        for (String k : sp(c).getAll().keySet()) {
            if (k.startsWith("listen_")) e.remove(k);
        }
        e.apply();
    }

    // ==================== 应用级读屏开关 ====================

    /**
     * 用户在设置页为某个 App 指定的读屏级别。
     *
     * @return -1 = 未指定（用 ScreenPolicy 的出厂默认）；
     *         0 = 信任，1 = 需凭证，2 = 不读屏
     *
     * 为什么要让用户覆盖：出厂默认只是我的猜测。
     * 用户说「我只用支付宝付钱，别的购物 App 都别读屏」，
     * 那就该按用户说的办 —— 这是最终裁决权。
     */
    public static int screenLevel(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return -1;
        return sp(c).getInt("screen_lv_" + pkg, -1);
    }

    public static void setScreenLevel(Context c, String pkg, int level) {
        if (pkg == null || pkg.isEmpty()) return;
        if (level < 0) {
            sp(c).edit().remove("screen_lv_" + pkg).apply();
        } else {
            sp(c).edit().putInt("screen_lv_" + pkg, level).apply();
        }
    }

    /** 是否有任何用户覆盖（用于设置页显示「已自定义 N 项」） */
    public static int customScreenCount(Context c) {
        int n = 0;
        for (String k : sp(c).getAll().keySet()) {
            if (k.startsWith("screen_lv_")) n++;
        }
        return n;
    }

    /** 清空全部读屏自定义，恢复出厂默认 */
    public static void clearScreenLevels(Context c) {
        SharedPreferences.Editor e = sp(c).edit();
        for (String k : sp(c).getAll().keySet()) {
            if (k.startsWith("screen_lv_")) e.remove(k);
        }
        e.apply();
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
