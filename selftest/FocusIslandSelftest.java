package com.aron.autobill.selftest;

import com.aron.autobill.core.FocusIsland;

/**
 * 小米焦点通知参数构造自检。
 *
 * <p>这段 JSON 写错的表现是「通知根本不显示」或「显示成空白卡片」，
 * 手机上看不到任何错误信息，只能靠这里把结构钉死。
 */
public class FocusIslandSelftest {
    static int pass, fail;

    static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        // ---- 协议版本判定 ----
        check("协议0不支持", !FocusIsland.supportsFocus(0));
        check("协议1支持", FocusIsland.supportsFocus(1));
        check("协议2支持", FocusIsland.supportsFocus(2));
        check("协议3支持", FocusIsland.supportsFocus(3));
        check("协议-1不支持", !FocusIsland.supportsFocus(-1));
        check("OS2无岛", !FocusIsland.supportsIsland(2));
        check("OS3有岛", FocusIsland.supportsIsland(3));
        check("OS4有岛", FocusIsland.supportsIsland(4));

        // ---- 空参数返回 null，调用方据此跳过 ----
        check("全空返回null", FocusIsland.buildEvent(null, null, null, null, null) == null);
        check("空白返回null", FocusIsland.buildEvent("  ", "", null, null, null) == null);

        // ---- 基本结构 ----
        String json = FocusIsland.buildEvent(
                "已记账 · 支出 ¥28.50", "瑞幸咖啡 · 餐饮", "¥28.50", "餐饮", "#FF5A5F");
        check("非空", json != null);
        if (json == null) { summary(); return; }
        check("有param_v2", json.contains("\"param_v2\":{"));
        check("protocol=1", json.contains("\"protocol\":1"));
        check("business必填", json.contains("\"business\":\"bill\""));
        check("有baseInfo", json.contains("\"baseInfo\":{"));
        check("有param_island", json.contains("\"param_island\":{"));
        check("有大岛区", json.contains("\"bigIslandArea\":{"));
        check("有小岛区", json.contains("\"smallIslandArea\":{"));
        check("标题入JSON", json.contains("已记账"));
        check("金额入JSON", json.contains("¥28.50"));
        check("分类入JSON", json.contains("餐饮"));
        check("颜色入JSON", json.contains("\"colorTitle\":\"#FF5A5F\""));

        // ---- 三个刻意选择的取值，改错了会破坏体验，锁死 ----
        check("timeout=-1(5秒消失)", json.contains("\"timeout\":-1"));
        check("权限关时降级不丢通知", json.contains("\"filterWhenNoPermission\":false"));
        check("不自动展开大岛", json.contains("\"islandFirstFloat\":false"));
        check("岛5秒消失", json.contains("\"islandTimeout\":5"));
        check("瞬时事件非持续", json.contains("\"updatable\":false"));

        // ---- 颜色容错 ----
        check("颜色null不崩",
                FocusIsland.buildEvent("t", "c", "i", "ic", null) != null);
        check("颜色无#不下发",
                !FocusIsland.buildEvent("t", "c", "i", "ic", "FF0000").contains("colorTitle"));

        // ---- 括号与引号配对（JVM 里没有 JSON 解析器，做最基础的完整性校验）----
        check("括号配对", balanced(json));
        check("引号成对", quoteEven(json));

        // ---- 转义：商户名来自微信通知原文，什么都可能出现 ----
        String tricky = "店名\"引号\\反斜杠\n第二行\t制表";
        String escaped = FocusIsland.buildEvent(tricky, "c", "i", "ic", null);
        check("转义后引号成对", quoteEven(escaped));
        check("转义双引号", escaped.contains("店名\\\"引号"));
        check("转义反斜杠", escaped.contains("\\\\反斜杠"));
        check("转义换行非裸字符", escaped.contains("\\n第二行") && !escaped.contains("店名\"引号\\反斜杠\n"));
        check("转义制表", escaped.contains("\\t制表"));

        // 控制字符走反斜杠-u 转义
        String ctrl = "a\u0001b";
        String ctrlJson = FocusIsland.buildEvent(ctrl, "c", "i", "ic", null);
        check("控制字符u转义", ctrlJson.contains("\\u0001"));

        // 中文不该被转成 unicode 转义码，否则岛上一堆乱码概率
        check("中文原样保留", json.contains("瑞幸咖啡"));

        // ---- quote 单测 ----
        check("quote简单", "\"abc\"".equals(FocusIsland.quote("abc")));
        check("quote空串", "\"\"".equals(FocusIsland.quote("")));

        // ---- 超长文本（微信那种整段转发文案）不该炸 ----
        StringBuilder longSb = new StringBuilder();
        for (int i = 0; i < 500; i++) longSb.append("很长的商户描述");
        String longJson = FocusIsland.buildEvent(longSb.toString(), "c", "i", "ic", null);
        check("超长不崩", longJson != null && balanced(longJson));

        summary();
    }

    /** 括号/花括号配对（跳过字符串内部的符号） */
    static boolean balanced(String s) {
        if (s == null) return false;
        int depth = 0, brackets = 0;
        boolean inStr = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                if (c == '\\') { i++; continue; }
                if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') inStr = true;
            else if (c == '{') depth++;
            else if (c == '}') { depth--; if (depth < 0) return false; }
            else if (c == '[') brackets++;
            else if (c == ']') { brackets--; if (brackets < 0) return false; }
        }
        return depth == 0 && brackets == 0 && !inStr;
    }

    static boolean quoteEven(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') { i++; continue; }
            if (c == '"') n++;
        }
        return n % 2 == 0;
    }

    static void summary() {
        System.out.println("  com.aron.autobill.selftest.FocusIslandSelftest  "
                + pass + " 通过 / " + fail + " 失败");
    }
}
