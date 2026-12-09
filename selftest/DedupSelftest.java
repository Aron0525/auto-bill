package com.aron.autobill.selftest;

import com.aron.autobill.model.Bill;

/**
 * 去重键行为（v6，修「微信同额重复支付被吞」）：
 *   · 键含交易日桶 —— 跨天同原文的两笔真实交易必须得到不同键
 *   · 同一条通知当天反复处理（补捞/重复投递）键必须相同，UNIQUE 才挡得住
 *   · 手动记账键格式与迁移后的旧数据一致（dedup || '|' || day）
 */
public class DedupSelftest {
    static int pass, fail;

    static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + name); }
    }

    static Bill bill(long ts, String raw, long fen, int type) {
        return new Bill(ts, "com.tencent.mm", "", fen, type, raw, "其他", "", 100);
    }

    /** 某天 12:00（本地时区按毫秒直接构造，桶只看绝对毫秒除法，与库内 SQL 一致） */
    static final long DAY = 86400000L;
    static final long BASE = 1767000000000L;   // 2025-12-29 前后的固定锚点

    public static void main(String[] args) {
        String raw = "微信支付 支付成功¥30.00 收款方全家便利店";

        // ① 隔天同原文同金额：键必须不同（旧版这里被 UNIQUE 吞掉 = 漏记）
        Bill d1 = bill(BASE, raw, 3000, 1);
        Bill d2 = bill(BASE + DAY, raw, 3000, 1);
        check("跨天键不同", !d1.dedupKey().equals(d2.dedupKey()));

        // ② 同一天内同一条通知反复处理：键必须相同（补捞/重复投递去重仍有效）
        Bill same1 = bill(BASE, raw, 3000, 1);
        Bill same2 = bill(BASE + 30_000L, raw, 3000, 1);   // 30 秒后补捞
        check("当天键相同", same1.dedupKey().equals(same2.dedupKey()));

        // ③ 同一天同金额不同商户：键不同，不得互吞
        Bill m1 = bill(BASE, "微信支付 支付成功¥30.00 收款方全家便利店", 3000, 1);
        Bill m2 = bill(BASE + 60_000L, "微信支付 支付成功¥30.00 收款方瑞幸咖啡", 3000, 1);
        check("同天不同商户键不同", !m1.dedupKey().equals(m2.dedupKey()));

        // ④ 手动记账：键含分钟 + 天桶，与 v6 迁移后的旧数据格式一致
        Bill man = bill(BASE, "手动记账", 5000, 1);
        check("手动键带天桶", man.dedupKey().endsWith("|" + (BASE / DAY)));
        check("手动键含分钟", man.dedupKey().contains("manual|" + (BASE / 60000L)));

        // ⑤ 收支方向区分：同金额同原文不同方向不算同一笔
        Bill exp = bill(BASE, raw, 3000, 1);
        Bill inc = bill(BASE, raw, 3000, 2);
        check("方向区分", !exp.dedupKey().equals(inc.dedupKey()));

        // ⑥ 长原文截断仍稳定：两次处理同一长文本键一致
        String longRaw = "长凭证" + "零一二三四五六七八九十".repeat(20) + "¥66.00";
        check("长文本键稳定",
                bill(BASE, longRaw, 6600, 1).dedupKey()
                        .equals(bill(BASE + 1000L, longRaw, 6600, 1).dedupKey()));

        // ⑦ 空/手动兜底：raw 为空走 manual 分支不抛异常
        Bill empty = bill(BASE, "", 1000, 1);
        check("空原文键存在", empty.dedupKey() != null && !empty.dedupKey().isEmpty());

        System.out.println("DedupSelftest: " + pass + " 通过 / " + fail + " 失败");
        if (fail > 0) System.exit(1);
    }
}
