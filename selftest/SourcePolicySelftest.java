package com.aron.autobill.selftest;

import com.aron.autobill.core.SourcePolicy;

/** 消息来源准入：默认只听微信/支付宝，用户开关优先 */
public class SourcePolicySelftest {
    static int pass, fail;

    static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        // 出厂默认：微信、支付宝开
        check("微信默认开", SourcePolicy.defaultEnabled("com.tencent.mm"));
        check("支付宝默认开", SourcePolicy.defaultEnabled("com.eg.android.AlipayGphone"));

        // 出厂默认：常见购物/银行/短信一律关
        String[] off = {
                "com.xunmeng.pinduoduo", "com.taobao.taobao", "com.jingdong.app.mall",
                "com.sankuai.meituan", "me.ele", "com.android.mms",
                "com.mipay.wallet", "com.unionpay.tsmservice.mi",
                "com.icbc", "com.chinamworld.main",
        };
        for (String p : off) check("默认关 " + p, !SourcePolicy.defaultEnabled(p));

        // 空值 / null 不监听
        check("null 关", !SourcePolicy.defaultEnabled(null));
        check("空串关", !SourcePolicy.defaultEnabled(""));

        // 用户覆盖优先于默认
        check("用户开购物", SourcePolicy.enabled("com.xunmeng.pinduoduo", SourcePolicy.OVERRIDE_ON));
        check("用户关微信", !SourcePolicy.enabled("com.tencent.mm", SourcePolicy.OVERRIDE_OFF));
        check("未覆盖走默认-微信", SourcePolicy.enabled("com.tencent.mm", SourcePolicy.OVERRIDE_DEFAULT));
        check("未覆盖走默认-购物", !SourcePolicy.enabled("com.jingdong.app.mall", SourcePolicy.OVERRIDE_DEFAULT));

        // 已知来源表要包含微信/支付宝（设置页列得出它们）
        boolean hasWx = false, hasAli = false;
        for (String p : SourcePolicy.knownPackages()) {
            if ("com.tencent.mm".equals(p)) hasWx = true;
            if ("com.eg.android.AlipayGphone".equals(p)) hasAli = true;
        }
        check("来源表含微信", hasWx);
        check("来源表含支付宝", hasAli);
        check("展示名-微信", "微信".equals(SourcePolicy.label("com.tencent.mm")));
        check("展示名-未知退回包名", "com.foo.bar".equals(SourcePolicy.label("com.foo.bar")));

        System.out.println("通过 " + pass + " / 失败 " + fail);
        if (fail > 0) System.exit(1);
    }
}
