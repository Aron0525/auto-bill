package com.aron.autobill;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;

import com.aron.autobill.core.Prefs;

/**
 * 小米焦点通知 / 超级岛的能力探测。
 *
 * <p>两个不同的门槛，必须分开判断：
 * <ol>
 *   <li>系统有没有这个能力 —— 读 {@code notification_focus_protocol}，
 *       0 = 没有（非小米或 OS1 之前），1/2 = 焦点通知卡片，3+ = 有岛。
 *       只读 Settings，不花钱，随时可查。</li>
 *   <li>这个 App 有没有权限用 —— 调 SystemUI 的 ContentProvider
 *       {@code canShowFocus}。<b>这一步是跨进程调用，会阻塞</b>，
 *       只能放后台线程，所以结果缓存进 Prefs，发通知时读缓存。</li>
 * </ol>
 *
 * <p>为什么非要先查权限才肯塞参数：没在小米开放平台开通「小米超级岛」服务的
 * 应用，系统会走 XMS 鉴权并返回 scope mismatch（errorCode -300），
 * FocusPlugin 打 onAuthFailed 后按 {@code filterWhenNoPermission} 降级。
 * 与其递一份注定被拒的负载，不如老老实实走普通横幅，等用户开通后自动切换。
 */
final class FocusProbe {

    /** 缓存有效期：一天。用户在系统设置里开关焦点通知权限，一天内能反映到 */
    private static final long CACHE_TTL_MS = 24L * 3600 * 1000;

    private FocusProbe() {}

    /** 焦点通知协议版本：0 = 不支持，1 = OS1，2 = OS2，3+ = OS3/OS4（有岛） */
    static int protocol(Context ctx) {
        try {
            return Settings.System.getInt(ctx.getContentResolver(),
                    "notification_focus_protocol", 0);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 系统属性 persist.sys.feature.island，反射读（隐藏 API，失败即 false） */
    static boolean islandSupported() {
        try {
            Class<?> c = Class.forName("android.os.SystemProperties");
            java.lang.reflect.Method m = c.getDeclaredMethod("getBoolean",
                    String.class, boolean.class);
            Object v = m.invoke(null, "persist.sys.feature.island", false);
            return v instanceof Boolean && (Boolean) v;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 本应用是否具备上焦点通知的资格。<b>阻塞调用，禁止在主线程调用。</b>
     *
     * <p>只允许用自己的包名查询，传别人的包名会被系统抛 SecurityException，
     * 所以这里的 package 参数写死取自己。
     */
    static boolean canShowFocus(Context ctx) {
        try {
            Uri uri = Uri.parse("content://miui.statusbar.notification.public");
            Bundle args = new Bundle();
            args.putString("package", ctx.getPackageName());
            Bundle out = ctx.getContentResolver().call(uri, "canShowFocus", null, args);
            return out != null && out.getBoolean("canShowFocus", false);
        } catch (Throwable t) {
            // 非小米系统没有这个 Provider，抛 IllegalArgumentException/UnknownUri 都算不支持
            return false;
        }
    }

    /** 读缓存，过期或从未探测过则返回 false（保守：不确定就当没权限） */
    static boolean cachedCanShow(Context ctx) {
        long at = Prefs.focusProbeAt(ctx);
        if (at <= 0 || System.currentTimeMillis() - at > CACHE_TTL_MS) return false;
        return Prefs.focusCanShow(ctx);
    }

    /** 后台探测一次并写缓存，回调在主线程 */
    interface OnProbed {
        void onProbed(boolean canShow);
    }

    static void probeAsync(final Context appCtx, final OnProbed cb) {
        new Thread(new Runnable() {
            @Override public void run() {
                final boolean ok = canShowFocus(appCtx);
                Prefs.setFocusCanShow(appCtx, ok);
                Prefs.setFocusProbeAt(appCtx, System.currentTimeMillis());
                if (cb != null) {
                    new android.os.Handler(appCtx.getMainLooper()).post(new Runnable() {
                        @Override public void run() { cb.onProbed(ok); }
                    });
                }
            }
        }, "focus-probe").start();
    }

    /**
     * 进程内只探测一次。
     *
     * <p>为什么必须在通知监听服务启动时也调一次：用户可能一两个月不打开 App，
     * 只在后台被记账。如果只在 Activity 里探测，缓存永远是空的，
     * 焦点通知就永远不生效 —— 用户会以为这功能是坏的。
     */
    static void probeOnceAsync(Context ctx) {
        if (probedThisProcess) return;
        probedThisProcess = true;
        probeAsync(ctx.getApplicationContext(), null);
    }

    private static volatile boolean probedThisProcess;

    /**
     * 发通知前的最终判断：能力 + 权限 + 用户开关三者都满足才用焦点通知。
     *
     * @return true 表示可以塞 miui.focus.param
     */
    static boolean usable(Context ctx) {
        if (!Prefs.focusIslandEnabled(ctx)) return false;
        if (!com.aron.autobill.core.FocusIsland.supportsFocus(protocol(ctx))) return false;
        return cachedCanShow(ctx);
    }

    /** 给设置页用的一句话状态，说清「为什么现在不是焦点通知」 */
    static String diagnose(Context ctx) {
        int p = protocol(ctx);
        if (p <= 0) return "本机系统没有焦点通知能力（非 HyperOS 或版本过低）";
        if (!Prefs.focusIslandEnabled(ctx)) return "你手动关闭了焦点通知，当前走普通横幅";
        long at = Prefs.focusProbeAt(ctx);
        if (at <= 0) return "尚未检测，点右侧重新检测";
        if (System.currentTimeMillis() - at > CACHE_TTL_MS) return "检测结果已过期，点右侧重新检测";
        if (!Prefs.focusCanShow(ctx)) {
            return "系统未授权：需在小米开放平台开通「小米超级岛」服务，"
                    + "并让本应用通过场景审核（协议 " + p + "）";
        }
        return "已就绪：焦点通知协议 " + p
                + (islandSupported() ? "，支持超级岛" : "，仅焦点通知卡片");
    }
}
