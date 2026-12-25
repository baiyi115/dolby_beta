package com.raincat.dolby_beta.port.privacy;

public final class ShareLinksCheck {
    public static void main(String[] args) {
        String host = "https://music.163.com/song";
        String[][] cases = {
            {"https://music.163.com/?sc=1#/song?id=4&userid=4#t=9", "https://music.163.com/#/song?id=4#t=9"},
            {host+"?id=7#/artist?id=9&fx-userid=6", host+"?id=7#/artist?id=9"},
            {host+"?id=7&dlt=1#t=4?userid=9", host+"?id=7#t=4?userid=9"},
            {host+"?sc=1#/song?userid=2",host+"#/song"},
            {host+"#//other.org/?userid=2",null},
            {"歌手：https://music.163.com/artist?id=3&userId=4。", "歌手：https://music.163.com/artist?id=3。"},
            {host+"?id=1&userid=42&uct2=a&dlt=2&fx-a=1#part",host+"?id=1#part"},
            {"分享："+host+"?userid=a&id=1。", "分享："+host+"?id=1。"},
            {host+"?id=2&userId=a&x=a%2Bb&x=2",host+"?id=2&x=a%2Bb&x=2"},
            {"https://y.music.163.com/m/song?id=9&fx-uid=1", "https://y.music.163.com/m/song?id=9"},
            {host+"?dlt=x#t=40",host+"#t=40"},
            {"https://music.163.com/#/song?id=4&userid=4", "https://music.163.com/#/song?id=4"},
            {host+"?userid=1 "+host+"?sc=1&id=9",host+" "+host+"?id=9"},
            {"https://music.163.com.evil.org/song?userid=x",null},
            {"https://other.org/?next="+host+"?userid=x",null},
            {"https://other.org/?next="+host+"?id=x&userid=9",null},
            {host+"?id=3#userid=9",null},
            {host+"?id=3&userid_backup=ok",null},
            {host+"?id=2&userid=x中文",host+"?id=2中文"},
            {"https://music.163.com@evil.org/?userid=3",null},
            {"分享："+host+"?id=2&userid=x（歌曲）","分享："+host+"?id=2（歌曲）"},
            {"https://music.163.com/song?id=99&userid=1「分享」",host+"?id=99「分享」"}
        };
        for (String[] test : cases) {
            String out = ShareLinks.clean(test[0]);
            String expected = test[1] == null ? test[0] : test[1];
            if (!expected.equals(out) || !out.equals(ShareLinks.clean(out)))
                throw new AssertionError(out + " expected " + expected);
        }
        System.out.println("Share links: " + cases.length + " passed");
    }
}
