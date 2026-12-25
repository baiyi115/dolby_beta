package com.raincat.dolby_beta.port.ads;

public final class FreeListenOfferCheck {
    private static int cases;

    private static void check(boolean expected, String... labels) {
        cases++;
        FreeListenOffer offer = new FreeListenOffer();
        for (String label : labels) offer.read(label);
        if (offer.matches() != expected) throw new AssertionError(java.util.Arrays.toString(labels));
    }

    public static void main(String[] args) {
        String title = "VIP歌曲免费听30分钟";
        check(true, title, "点击一下", "广告", title, "VIP仅8元/月 学生专享价");
        check(true, "广告", "VIP歌曲免费听 30 分钟", "点击一下");
        check(false, "VIP仅8元/月 学生专享价", "开通会员");
        check(false, title, "点击一下", "立即播放");
        check(false, title, "广告", "确认支付");
        check(false, "广告", "点击一下", "取消");
        check(false, null, "免费听30分钟已到账", "关闭");
        String playlist = "当前列表含1首VIP歌曲，开VIP无限听";
        check(true, playlist, "热歌推荐", "¥0.04/天 立即开通");
        check(true, "当前列表含 12 首 VIP 歌曲, 开VIP无限听", "￥1.2/天", "立即开通");
        check(true, "立即开通", "￥1/天", "当前列表含300首VIP歌曲，开VIP无限听");
        check(false, playlist, "热歌推荐");
        check(false, playlist, "¥0.04/天");
        check(false, playlist, "立即开通");
        check(false, "开通VIP", "¥0.04/天 立即开通");
        check(false, playlist, "¥0.04/天 立即开通", "确认支付");
        check(false, "确认订单", playlist, "¥0.04/天 立即开通");
        check(false, "当前列表含1首VIP歌曲", "¥0.04/天 立即开通");
        System.out.println("Promotional dialogs: " + cases + " passed");
    }
}
