package com.raincat.dolby_beta.port.ads;

import java.util.Arrays;

public final class TrialPromoCheck {
    private static int cases;

    private static void check(boolean expected, String... labels) {
        TrialPromo promo = new TrialPromo();
        for (String label : labels) promo.read(label);
        if (promo.matches() != expected) throw new AssertionError(Arrays.toString(labels));
        cases++;
    }

    public static void main(String[] args) {
        check(true, "正在试听中", "学生VIP仅8元/月");
        check(true, "正在试听中 学生VIP仅 12 元/月");
        check(true, "黑胶会员", "￥6.99", "正在试听");
        check(true, "开通VIP", "畅享无损音质");
        check(true, "新用户专享", "首月仅1元");
        check(true, "黑胶会员即将到期", "立即续费");
        check(true, "试听结束", "购买完整版");
        check(true, "试听已结束，开VIP无限听");
        check(false, "正在试听中");
        check(false, "正在试听中", "VIP音质");
        check(false, "VIP即将到期，还剩3天");
        check(false, "已开通黑胶会员");
        check(false, "VIP自动续费", "取消自动续费");
        check(false, "试听结束", "下一首");
        check(false, "试听结束", "立即购买", "确认支付");
        check(false, "正在试听中", "歌曲售价2元");
        check(false, "VIP音质", "无损", "切换音质");
        check(false, "新用户引导", "左右滑动切歌");
        check(false, null, "极高音质");
        System.out.println("Player promotions: " + cases + " passed");
    }
}
