package com.raincat.dolby_beta.port.ads;

/** Match the promotion within a single dialog, never the underlying music screen. */
final class FreeListenOffer {
    private boolean offer;
    private boolean ad;
    private boolean invitation;
    private boolean playlistOffer;
    private boolean dailyPrice;
    private boolean subscribe;
    private boolean payment;

    void read(CharSequence label) {
        if (label == null || label.length() > 60) return;
        String text = label.toString().replace(" ", "").replace("\n", "").trim();
        if ("VIP歌曲免费听30分钟".equals(text)) offer = true;
        if ("广告".equals(text)) ad = true;
        if ("点击一下".equals(text)) invitation = true;

        // The offer may render the daily price and the action in separate labels.
        if (text.startsWith("当前列表含") && text.matches("当前列表含[1-9][0-9]*首VIP歌曲[，,]开VIP无限听")) {
            playlistOffer = true;
        }
        if ((text.startsWith("¥") || text.startsWith("￥"))
                && text.matches("[¥￥][0-9]+(?:\\.[0-9]{1,2})?/天(?:立即开通)?")) {
            dailyPrice = true;
            if (text.endsWith("立即开通")) subscribe = true;
        }
        if ("立即开通".equals(text)) subscribe = true;
        if (text.contains("确认支付") || text.contains("确认订单") || text.contains("确认购买")) payment = true;
    }

    boolean matches() {
        return !payment && ((offer && ad && invitation) || (playlistOffer && dailyPrice && subscribe));
    }
}
