package com.raincat.dolby_beta.port.ads;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class HomeAdFilterCheck {
    private static int checks;
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("case " + (checks + 1));
        checks++;
    }

    public static void main(String[] args) {
        HomeAdFilter.AdId reader = item -> {
            if ("unknown".equals(item)) throw new NoSuchMethodException();
            if ("commercial".equals(item)) return "12345";
            return null;
        };
        List<String> mixed = Collections.unmodifiableList(Arrays.asList(
                "song", "commercial", "album", "commercial", "playlist"));
        List<?> result = HomeAdFilter.filter(mixed, reader);
        check(result.equals(Arrays.asList("song", "album", "playlist")));
        check(mixed.size() == 5);
        check(HomeAdFilter.filter(result, reader) == result);
        check(HomeAdFilter.filter(Arrays.asList("unknown", "commercial", null, "song"), reader)
                .equals(Arrays.asList("unknown", null, "song")));
        check(HomeAdFilter.filter(Arrays.asList("commercial", "commercial"), reader).isEmpty());
        check(HomeAdFilter.filter(null, reader) == null);
        List<?> empty = Collections.emptyList();
        check(HomeAdFilter.filter(empty, reader) == empty);
        List<String> ambiguous = Arrays.asList("", "  ", "0", "-1", "null", " NULL ");
        check(HomeAdFilter.filter(ambiguous, x -> (String) x) == ambiguous);
        check(HomeAdFilter.filter(Arrays.asList("commercial", "live", "song", "song"), reader)
                .equals(Arrays.asList("live", "song", "song")));
        System.out.println("Home ads: " + checks + " passed");
    }
}
