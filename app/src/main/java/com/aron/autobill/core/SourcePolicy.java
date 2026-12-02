package com.aron.autobill.core;

/**
 * 消息来源准入 —— 决定「哪些 App 的通知 / 屏幕文字会被监听」。
 *
 * ==================== 为什么要这一层 ====================
 *
 * 用户原话：「现在只需要监听微信和支付宝的消息，其他基本上都不需要监听。
 *            这些默认都关闭，如果我有需要，我会自行打开。」
 *
 * 旧逻辑是「不限包名，靠正文里的支付语义词放行」。好处是装任何新 App 都能自动适配，
 * 代价是无关 App 的通知也进解析 —— 用户看到的是「一堆不该记的都被记了」。
 *
 * 现在把裁决权交回用户：默认白名单只有微信 + 支付宝，其余一律不监听；
 * 用户想加哪个 App，在设置页打开即可（Prefs.listenOverride）。
 *
 * ==================== 两道通道都要过这一闸 ====================
 *
 * 通知监听（BillNotificationListener）和无障碍（AutoBillAccessibilityService）
 * 是两条独立采集路径。只在其中一条加开关，另一条仍会漏进来，
 * 所以准入判断放这里，两边共用同一份规则。
 */
public final class SourcePolicy {

    private SourcePolicy() {}

    /** 用户覆盖值：-1 = 用出厂默认，0 = 关，1 = 开 */
    public static final int OVERRIDE_DEFAULT = -1;
    public static final int OVERRIDE_OFF = 0;
    public static final int OVERRIDE_ON = 1;

    /** 出厂默认开启的来源：只有微信和支付宝 */
    private static final String[] DEFAULT_ON = {
            "com.tencent.mm",                   // 微信
            "com.eg.android.AlipayGphone",      // 支付宝
    };

    /** 出厂默认是否开启（未覆盖时使用） */
    public static boolean defaultEnabled(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        for (String p : DEFAULT_ON) if (p.equals(pkg)) return true;
        return false;
    }

    /**
     * 最终准入：用户覆盖优先，没覆盖就看出厂默认。
     *
     * @param pkg      来源包名
     * @param override 用户覆盖值，见 OVERRIDE_*
     */
    public static boolean enabled(String pkg, int override) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (override == OVERRIDE_ON) return true;
        if (override == OVERRIDE_OFF) return false;
        return defaultEnabled(pkg);
    }

    /** 默认开启的包名，设置页用来标注「默认开」 */
    public static String[] defaultOnPackages() {
        return DEFAULT_ON.clone();
    }

    /** 可配置的来源列表：复用应用表的包名（微信/支付宝已在其中） */
    public static java.util.List<String> knownPackages() {
        return ScreenPolicy.knownPackages();
    }

    /** 中文展示名，未收录退回包名 */
    public static String label(String pkg) {
        String s = ScreenPolicy.label(pkg);
        return (s == null || s.isEmpty()) ? (pkg == null ? "" : pkg) : s;
    }
}
