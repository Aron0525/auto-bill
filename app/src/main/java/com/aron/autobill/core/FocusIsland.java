package com.aron.autobill.core;

/**
 * 小米 HyperOS 焦点通知 / 超级岛参数构造。
 *
 * <p>为什么这里只有字符串拼接、不碰任何 Android API：这段 JSON 一旦写错，
 * 系统 FocusPlugin 渲染失败的表现是「通知不显示」或者「显示成空白卡片」，
 * 用户完全看不出原因。所以把它做成纯 JVM 逻辑，用自检把结构和转义钉死。
 *
 * <p>上岛的唯一入口是普通通知 extras 里的字符串
 * {@code miui.focus.param}，不需要新权限、不需要新 API。但系统侧还有一道
 * 平台鉴权（XMS scope）：应用没在 dev.mi.com 开通「小米超级岛」服务时，
 * 鉴权返回 -300 scope mismatch，FocusPlugin 打 onAuthFailed，通知降级。
 * 所以调用方必须先确认 {@code canShowFocus} 为 true 才塞这个 extra，
 * 否则等于给系统递一份它一定会拒绝的负载。
 */
public final class FocusIsland {

    /** 通知 extras 里的键名（官方唯一入口） */
    public static final String EXTRA_PARAM = "miui.focus.param";

    /** notification_focus_protocol 取值：0 = 系统没有焦点通知能力 */
    public static boolean supportsFocus(int protocol) {
        return protocol >= 1;
    }

    /** 只有 OS3（澎湃 3）起才有「岛」形态，1/2 只是焦点通知卡片 */
    public static boolean supportsIsland(int protocol) {
        return protocol >= 3;
    }

    /**
     * 构造一份「瞬时事件」用的最小负载：记完一笔，岛和卡片各亮几秒就收。
     *
     * <p>几个刻意的取值：
     * <ul>
     *   <li>{@code timeout = -1}：官方语义是「5 秒后消失」。记账是瞬时事件，
     *       不是打车外卖那种持续状态，挂着一条 12 小时的通知纯属噪音。</li>
     *   <li>{@code filterWhenNoPermission = false}：万一运行期权限被用户关掉，
     *       宁可退回普通通知，也不能让「已记账」这条提醒消失 —— 记账 App 最不能
     *       出错的地方就是「记了但没告诉你」。</li>
     *   <li>{@code islandFirstFloat = false}：不自动展开大岛，付完款突然弹一块
     *       全屏卡片打断操作，体验比不弹更差。</li>
     * </ul>
     *
     * @param title        主标题，如「已记账 · 支出 ¥28.50」
     * @param content      副文案，如「瑞幸咖啡 · 餐饮」
     * @param islandTitle  岛上 A 区大字，只放金额
     * @param islandContent 岛上 A 区小字，只放分类或商户
     * @param colorHex     强调色，形如 #FF5A5F；null 或空则不下发颜色字段
     * @return 可直接 putString 的 JSON；参数不合法时返回 null（调用方跳过）
     */
    public static String buildEvent(String title, String content,
                                    String islandTitle, String islandContent,
                                    String colorHex) {
        if (isBlank(title) && isBlank(content)) return null;

        StringBuilder sb = new StringBuilder(512);
        sb.append("{\"param_v2\":{");
        sb.append("\"protocol\":1");
        // business 是运营场景标签，官方必填；用固定值，避免出现空串被系统判非法
        sb.append(",\"business\":\"bill\"");
        sb.append(",\"updatable\":false");
        sb.append(",\"islandFirstFloat\":false");
        sb.append(",\"enableFloat\":false");
        // 分钟。-1 = 5 秒后消失（官方 FAQ 明确语义）
        sb.append(",\"timeout\":-1");
        sb.append(",\"filterWhenNoPermission\":false");

        // OS2 的状态栏文案，OS3 可不传；传了在旧系统上也不报错
        String ticker = joinNonBlank(title, content, " · ");
        if (!isBlank(ticker)) {
            sb.append(",\"ticker\":").append(quote(ticker));
            // 息屏文案：标题的一行短版，太长会被截断成半句
            sb.append(",\"aodTitle\":").append(quote(title == null ? ticker : title));
        }

        sb.append(",\"baseInfo\":{\"type\":2");
        sb.append(",\"title\":").append(quote(nz(title)));
        sb.append(",\"content\":").append(quote(nz(content)));
        if (!isBlank(colorHex) && colorHex.startsWith("#")) {
            sb.append(",\"colorTitle\":").append(quote(colorHex));
        }
        sb.append("}");

        sb.append(",\"param_island\":{");
        sb.append("\"islandProperty\":1");
        // 秒。与上面的 timeout 是两个独立倒计时：这个管岛，那个管通知卡片
        sb.append(",\"islandTimeout\":5");
        sb.append(",\"bigIslandArea\":{");
        if (!isBlank(islandTitle) || !isBlank(islandContent)) {
            sb.append("\"textInfo\":{");
            sb.append("\"title\":").append(quote(nz(islandTitle)));
            if (!isBlank(islandContent)) {
                sb.append(",\"content\":").append(quote(islandContent));
            }
            sb.append(",\"showHighlightColor\":true}");
        }
        sb.append("}");
        // 不给 pic 字段时系统用应用图标兜底（美团实机样本就是这个形态），
        // 比塞一个自定义位图稳，也不额外占 miui.focus.pics Bundle
        sb.append(",\"smallIslandArea\":{\"picInfo\":{\"type\":1}}");
        // 三个闭合：param_island、param_v2、根对象
        sb.append("}}}");

        return sb.toString();
    }

    /**
     * JSON 字符串转义。
     *
     * <p>商户名是外部来的（微信通知里的原文），里面出现引号、反斜杠、控制字符
     * 完全可能。少转义一个引号，整个负载就解析失败，通知直接不出。
     */
    public static String quote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 16);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    // 0x00-0x1F 是非法裸字符，必须走反斜杠-u 转义
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static String joinNonBlank(String a, String b, String sep) {
        if (isBlank(a)) return nz(b);
        if (isBlank(b)) return a;
        return a + sep + b;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private FocusIsland() {}
}
