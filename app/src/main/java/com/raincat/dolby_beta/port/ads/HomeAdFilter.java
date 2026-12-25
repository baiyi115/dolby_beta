package com.raincat.dolby_beta.port.ads;

import java.util.ArrayList;
import java.util.List;

final class HomeAdFilter {
    private HomeAdFilter() {}

    interface AdId {
        String read(Object item) throws Exception;
    }

    // Leave the host's list and item order intact. Do not guess from titles or image URLs.
    static List<?> filter(List<?> source, AdId reader) {
        if (source == null || source.isEmpty()) return source;
        List<Object> kept = null;
        int index = 0;
        for (Object item : source) {
            String id = null;
            if (item != null) {
                try {
                    id = reader.read(item);
                } catch (Exception ignored) {
                    // Unrecognized models are kept, even in a mixed carousel.
                }
            }
            String value = id == null ? "" : id.trim();
            boolean ad = !value.isEmpty() && !"null".equalsIgnoreCase(value)
                    && !"0".equals(value) && !"-1".equals(value);
            if (ad && kept == null) {
                kept = new ArrayList<>(source.size() - 1);
                kept.addAll(source.subList(0, index));
            }
            if (!ad && kept != null) kept.add(item);
            index++;
        }
        return kept == null ? source : kept;
    }
}
