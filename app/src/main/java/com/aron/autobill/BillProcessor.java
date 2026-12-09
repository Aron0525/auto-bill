package com.aron.autobill;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import com.aron.autobill.core.BillStore;
import com.aron.autobill.core.BillParser;
import com.aron.autobill.core.Category;
import com.aron.autobill.core.PendingStore;
import com.aron.autobill.model.Bill;
import com.aron.autobill.model.ParseResult;

/**
 * 落账核心 —— 通知通道和屏幕通道共用。
 *
 * 抽出来的原因：两条通道的去重、置信度分档、落库、通知用户
 * 逻辑必须完全一致，各写一遍迟早会走偏。
 *
 * 置信度三档（这是「自动记账效果差」的直接药方）：
 *   >= 80        直接入账，顶部横幅提示
 *   50 ~ 79      入账但标记待确认（账本里浅色底）
 *   <  50        **进待确认队列，不入账**，用户在 App 里一键确认
 *
 * 旧逻辑是 < 50 直接 return 丢掉 —— 「宁可不记，不可错记」的
 * 精神没错，但用户完全不知道漏了什么，这才是「效果差」的主观来源。
 */
public final class BillProcessor {

    private static final String TAG = "AutoBillProc";

    /**
     * 入账硬门槛：低于它不入账，但会进待确认队列。
     *
     * 数值取自 NotifPolicy —— 策略层要把低可信通知压到「门槛之下」，
     * 两边各写一个 50 就会差一（压到 50、判断 < 50，结果照样入账）。
     */
    public static final int CONF_AUTO = com.aron.autobill.core.NotifPolicy.CONF_AUTO;
    /** 高置信度：直接入账且无需用户复核 */
    public static final int CONF_CERTAIN = 80;
    /** 语义去重窗口：同一笔跨通道（通知→屏幕→短信）合并 */
    private static final long DEDUP_WINDOW_MS = 5 * 60 * 1000L;

    private BillProcessor() {}

    /**
     * 处理一条采集到的文本。
     *
     * @param ctx     上下文
     * @param store   账本
     * @param parser  解析器
     * @param pkg     来源包名
     * @param raw     采集到的原文
     * @param channel 通道名（notification / screen）
     */
    public static void process(Context ctx, BillStore store, BillParser parser,
                               String pkg, String raw, String channel) {
        if (raw == null || raw.trim().isEmpty()) return;
        settle(ctx, store, parser.parse(raw, pkg), raw, pkg, channel,
                System.currentTimeMillis());
    }

    /**
     * 通知通道专用：**分字段**解析，精度高于拼成单串。
     *
     * 真机实测：title = "微信支付"、text = "支付成功 ¥128.50 收款方：星巴克"。
     * 拼成一段后「微信」会被当商户名，分字段则不会。
     * 同一个 App 同一条通知，走这条路的结果严格优于 process()。
     */
    public static void processNotification(Context ctx, BillStore store, BillParser parser,
                                           String pkg, String title, String text,
                                           String bigText, String channel) {
        processNotification(ctx, store, parser, pkg, title, text, bigText, channel, 100, true);
    }

    /**
     * 带策略的通知通道。
     *
     * @param confCap           置信度上限（NotifPolicy 判定为低可信时压到 50 以下，进待确认队列）
     * @param titleAsMerchant   标题能否当商户名（聊天会话/群名一律 false）
     */
    public static void processNotification(Context ctx, BillStore store, BillParser parser,
                                           String pkg, String title, String text,
                                           String bigText, String channel,
                                           int confCap, boolean titleAsMerchant) {
        processNotification(ctx, store, parser, pkg, title, text, bigText, channel,
                confCap, titleAsMerchant, System.currentTimeMillis());
    }

    /**
     * 带交易时间的一条通知。
     *
     * @param ts 交易发生时间。断线补捞时传通知自己的 postTime，
     *           否则昨天 23:58 的付款会被记成今天 00:03（跨天、跨月都算错）。
     */
    public static void processNotification(Context ctx, BillStore store, BillParser parser,
                                           String pkg, String title, String text,
                                           String bigText, String channel,
                                           int confCap, boolean titleAsMerchant, long ts) {
        String body = (bigText != null && !bigText.trim().isEmpty()) ? bigText
                : (text == null ? "" : text);
        String raw = ((title == null ? "" : title) + " " + body).replaceAll("\\s+", " ").trim();
        if (body.trim().isEmpty() && (title == null || title.trim().isEmpty())) return;

        ParseResult r = parser.parseNotification(title, text, bigText, pkg,
                confCap, titleAsMerchant);
        // 标题不可信时（群聊），把标题兜底出来的商户清掉，避免记成「工作群」
        if (!titleAsMerchant && r != null && title != null
                && title.equals(r.merchant)) {
            r.merchant = "";
            r.confidence = Math.min(r.confidence, 45);
        }
        settle(ctx, store, r, raw, pkg, channel, ts);
    }

    /**
     * 占位符：有交易但金额不在通知里。
     *
     * 微信转账/红包的通知栏只有「[转账]」，金额要点进 App 才看得到。
     * 这时不能记账（金额未知），也不能丢弃（用户需要知道这笔钱）。
     * 发一条提示，点开就是微信/支付宝，用户自己看金额后可以补录。
     */
    public static void notifyPlaceholder(Context ctx, String pkg, String title, String text) {
        try {
            android.app.NotificationManager nm =
                    (android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Ensure.channel(ctx, nm);

            String app = BillParser.platformName(pkg);
            Intent open = new Intent(ctx, AddBillActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            open.putExtra("hint_app", app);
            open.putExtra("hint_text", text == null ? "" : text);
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(
                    ctx, 0x706c, open,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT
                            | android.app.PendingIntent.FLAG_IMMUTABLE);

            android.app.Notification.Builder b = Ensure.builder(ctx)
                    .setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle("有笔" + app + "交易，金额未显示")
                    .setContentText("点此补记金额（通知里只有「" + brief(text) + "」）")
                    .setContentIntent(pi)
                    .setAutoCancel(true);
            nm.notify(Ensure.PLACEHOLDER_ID, b.build());
        } catch (Throwable t) {
            Log.w(TAG, "待补全通知失败: " + t);
        }
    }

    private static String brief(String s) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > 14 ? t.substring(0, 14) + "…" : t;
    }

    /** 解析之后的公共落账路径 —— 两条入口只差「怎么解析」，落账必须完全一致 */
    private static void settle(Context ctx, BillStore store, ParseResult r,
                               String raw, String pkg, String channel, long ts) {
        if (r == null || !r.ok) {
            Log.i(TAG, "✗ 解析失败[" + channel + "] " + truncate(raw));
            return;
        }

        // ---- 低于入账门槛：进待确认队列，不丢弃 ----
        if (r.confidence < CONF_AUTO) {
            PendingStore pending = new PendingStore(ctx);
            long id = pending.add(r, raw, pkg, channel);
            Log.i(TAG, "? 待确认[" + channel + "] 置信度=" + r.confidence
                    + " ¥" + String.format("%.2f", r.amountFen / 100.0)
                    + " " + r.merchant + " → 队列#" + id);
            notifyPending(ctx, r, id);
            return;
        }

        // ts 来自调用方：正常通知是「现在」，断线补捞是通知自己的 postTime
        String category = Category.classifyFor(r, raw);

        // ---- 第三道闸：时间维度去重（跨通道，语义级）----
        Bill similar = store.findSimilar(r.type, r.amountFen, r.merchant,
                ts - DEDUP_WINDOW_MS, ts + 60_000L);
        if (similar != null) {
            if (r.confidence > similar.confidence) {
                store.bumpConfidence(similar.id, r.confidence);
            }
            Log.i(TAG, "· 重复(语义)[" + channel + "] "
                    + (r.type == 2 ? "收入" : "支出")
                    + " ¥" + String.format("%.2f", r.amountFen / 100.0)
                    + " " + r.merchant + " 已存在 #" + similar.id);
            return;
        }

        // ---- 落库 ----
        boolean needConfirm = r.confidence < CONF_CERTAIN;
        Bill bill = new Bill(ts, pkg, r.merchant, r.amountFen, r.type, raw, category,
                r.note == null ? "" : r.note, r.confidence);
        bill.pending = needConfirm ? 1 : 0;
        boolean inserted = store.insert(bill);

        String dir = r.type == 2 ? "收入" : "支出";
        if (inserted) {
            Log.i(TAG, "✔ 记账[" + channel + "] " + dir
                    + " ¥" + String.format("%.2f", r.amountFen / 100.0)
                    + " " + r.merchant + " [" + category + "] 置信度=" + r.confidence
                    + (needConfirm ? " (待确认)" : ""));
            showBillNotification(ctx, bill, category, needConfirm);
            // 常驻通知上的计数变化，是「监听真的在干活」的可见证据。
            // 付了钱但数字不动，用户当场就知道有问题，不用等一周才发现账本缺了一截。
            KeepAliveService.refresh(ctx);
            ctx.sendBroadcast(new Intent("com.aron.autobill.BILL_ADDED").setPackage(ctx.getPackageName()));
        } else {
            Log.i(TAG, "· 重复(指纹)[" + channel + "] " + dir + " " + r.merchant);
        }
    }

    /** 低置信度：发一条「发现疑似交易」通知，点开去确认 */
    private static void notifyPending(Context ctx, ParseResult r, long pendingId) {
        try {
            android.app.NotificationManager nm =
                    (android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Ensure.channel(ctx, nm);

            Intent open = new Intent(ctx, MainActivity.class);
            open.putExtra("pending_id", pendingId);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(
                    ctx, (int) (pendingId & 0x7fffffff), open,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT
                            | android.app.PendingIntent.FLAG_IMMUTABLE);

            String dir = r.type == 2 ? "收入" : "支出";
            String detail = String.format("%s ¥%.2f",
                    r.merchant == null || r.merchant.isEmpty() ? "未识别商户" : r.merchant,
                    r.amountFen / 100.0);
            android.app.Notification.Builder b = Ensure.builder(ctx)
                    .setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle("疑似" + dir + "，待确认")
                    .setContentText(detail)
                    .setStyle(new android.app.Notification.BigTextStyle().bigText(detail))
                    .setCategory(android.app.Notification.CATEGORY_MESSAGE)
                    .setPriority(android.app.Notification.PRIORITY_HIGH)
                    .setVisibility(android.app.Notification.VISIBILITY_PUBLIC)
                    .setContentIntent(pi)
                    .setAutoCancel(true);
            nm.notify(Ensure.PENDING_ID, b.build());
        } catch (Throwable t) {
            Log.w(TAG, "待确认通知失败: " + t);
        }
    }

    /** 入账成功横幅（仿微信收款到账） */
    private static void showBillNotification(Context ctx, Bill bill, String category, boolean pending) {
        // 尊重设置页的「记账顶部提醒」开关 —— 旧版这里漏判，关了开关照样弹。
        if (!com.aron.autobill.core.Prefs.notifyEnabled(ctx)) return;
        try {
            android.app.NotificationManager nm =
                    (android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Ensure.channel(ctx, nm);

            String dir = bill.type == 2 ? "收入" : "支出";
            String amount = String.format("¥%.2f", bill.amountFen / 100.0);
            // 金额放进标题：横幅只露一两行，商户名可以点开看，金额必须第一眼看到。
            String title = (pending ? "待确认 · " : "已记账 · ") + dir + " " + amount;
            String body = (bill.merchant == null || bill.merchant.isEmpty() ? "未识别商户" : bill.merchant)
                    + (category == null || category.isEmpty() ? "" : " · " + category);

            Intent open = new Intent(ctx, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(
                    ctx, 0, open,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT
                            | android.app.PendingIntent.FLAG_IMMUTABLE);

            android.app.Notification.Builder b = Ensure.builder(ctx)
                    .setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(new android.app.Notification.BigTextStyle().bigText(body))
                    // CATEGORY_MESSAGE 是「有人给你发消息」的语义，MIUI 对这类通知才给横幅样式；
                    // 默认的 CATEGORY 在部分版本会被折叠进通知栏，只在状态栏闪一下图标。
                    .setCategory(android.app.Notification.CATEGORY_MESSAGE)
                    .setPriority(android.app.Notification.PRIORITY_HIGH)
                    .setVisibility(android.app.Notification.VISIBILITY_PUBLIC)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    // 横幅不堆积：几秒后自动收起，否则通知栏攒一堆已记账条目
                    .setTimeoutAfter(8000);

            // ---- 全屏意图：MIUI 上普通横幅的强兜底 ----
            // MIUI 对普通横幅有自己的授权链（渠道重要性 + 悬浮通知 + 悬浮窗权限），
            // 少一环就只闪图标不弹卡，而且 App 侧查不到也改不了。
            // full-screen intent 是系统级通道：亮屏时系统把它当横幅强弹，
            // 熄屏时直接拉起 BannerActivity 亮屏显示。没有全屏通知权限的
            // 系统（API 34+ 可查）就不挂，避免白白搭一条死链路。
            boolean fsiAllowed;
            if (Build.VERSION.SDK_INT >= 34) {
                fsiAllowed = nm.canUseFullScreenIntent();
            } else {
                fsiAllowed = true;   // API 33 及以下随安装授予
            }
            if (fsiAllowed) {
                Intent full = new Intent(ctx, BannerActivity.class);
                full.putExtra(BannerActivity.EXTRA_TITLE, title);
                full.putExtra(BannerActivity.EXTRA_BODY, body);
                full.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                android.app.PendingIntent fpi = android.app.PendingIntent.getActivity(
                        // requestCode 与内容意图错开：同一 PendingIntent 槽位
                        // 后挂的会顶掉先挂的，两个入口就只剩一个能点
                        ctx, (int) (bill.id % 200000) + 300000, full,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT
                                | android.app.PendingIntent.FLAG_IMMUTABLE);
                b.setFullScreenIntent(fpi, true);
            }

            // 「有时弹有时不弹」的根因：旧版所有账单都用固定 ID 1001，
            // 第二笔通知会覆盖第一笔，MIUI 把覆盖当成「更新已有通知」而不再弹横幅。
            // 改成每笔一个独立 ID（用账单 id 派生），每笔都是新通知，横幅才稳定弹出。
            // 与常驻通知(1000)、待确认(1002)、待补全(1003)错开，用 2000+ 段。
            // 取模 20 万而不是 2048：个人记账一天几笔，2048 不到两年就绕回一圈，
            // 绕回之后又变回「覆盖同一条」的老问题。
            int nid = 2000 + (int) (bill.id % 200000);

            android.app.Notification n = b.build();
            // 小米焦点通知：只有系统确认本应用有上岛资格时才塞参数。
            // 没在小米开放平台开通「小米超级岛」的机器上，塞了也只会被
            // FocusPlugin 鉴权拒绝（-300）后降级，反而多一次跨进程开销。
            if (FocusProbe.usable(ctx)) {
                String accent = null;
                try {
                    accent = String.format("#%06X", 0xFFFFFF & Category.colorOf(category));
                } catch (Throwable ignored) {
                }
                String focusJson = com.aron.autobill.core.FocusIsland.buildEvent(
                        title, body, amount, category, accent);
                if (focusJson != null) {
                    n.extras.putString(com.aron.autobill.core.FocusIsland.EXTRA_PARAM, focusJson);
                }
            }
            nm.notify(nid, n);
        } catch (Throwable t) {
            Log.w(TAG, "记账通知失败: " + t);
        }
    }

    private static String truncate(String s) {
        if (s == null) return "";
        return s.length() > 100 ? s.substring(0, 100) + "…" : s;
    }
}
