package com.raincat.dolby_beta.port.ads;

/** All evidence belongs to a single dedicated player hint, never to the screen. */
final class TrialPromo {
    private boolean membership;
    private boolean price;
    private boolean invitation;
    private boolean trial;
    private boolean renewal;
    private boolean newcomer;
    private boolean quality;
    private boolean confirmation;

    void read(CharSequence label) {
        if (label == null || label.length() > 120) return;
        String text = label.toString().replace(" ", "").replace("\n", "").replace("　", "");
        if (text.isEmpty()) return;
        membership |= text.contains("VIP") || text.contains("会员") || text.contains("黑胶");
        price |= text.contains("元/月") || text.contains("元/天") || text.contains("元/年")
                || text.contains("元每月") || text.contains("¥") || text.contains("￥")
                || (text.contains("元") && (text.contains("首月") || text.contains("低至")));
        trial |= text.contains("试听") || text.contains("试用结束");
        invitation |= text.contains("开通") || text.contains("开VIP") || text.contains("开黑胶")
                || text.contains("立即购买") || text.contains("购买完整版") || text.contains("购买单曲")
                || text.contains("升级VIP") || text.contains("升级会员") || text.contains("升级黑胶")
                || text.contains("限时优惠") || text.contains("立即抢购") || text.contains("首月特惠");
        renewal |= text.contains("立即续费") || text.contains("去续费") || text.contains("续费优惠")
                || text.contains("续费立享") || text.contains("优惠续费") || text.contains("立即续订");
        newcomer |= text.contains("新人") || text.contains("新用户") || text.contains("首月");
        quality |= text.contains("音质") || text.contains("无损") || text.contains("Hi-Res");
        confirmation |= text.contains("确认支付") || text.contains("确认购买") || text.contains("确认订单")
                || text.contains("取消自动续费") || text.contains("已开通") || text.contains("续费成功")
                || text.contains("购买成功") || text.contains("已购买");
    }

    boolean matches() {
        if (confirmation) return false;
        if (renewal) return true;
        if (membership && (price || invitation)) return true;
        return ((trial || newcomer || quality) && invitation) || (newcomer && price);
    }
}
