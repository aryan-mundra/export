package com.bnpp.export.util;

import java.nio.charset.StandardCharsets;

/** Text helpers. */
public final class Texts {

    private Texts() {
    }

    /**
     * The text cut to at most {@code maxBytes} bytes in UTF-8, never in the middle of a character: Oracle's VARCHAR2(4000)
     * holds 4000 bytes, fewer characters when they are accented or not Latin.
     */
    public static String fitBytes(String value, int maxBytes) {
        if (value == null || value.length() * 4L <= maxBytes || value.getBytes(StandardCharsets.UTF_8).length <= maxBytes) {
            return value;
        }
        int bytes = 0;
        int end = 0;
        while (end < value.length()) {
            int codePoint = value.codePointAt(end);
            int size = codePoint < 0x80 ? 1 : codePoint < 0x800 ? 2 : codePoint < 0x10000 ? 3 : 4;
            if (bytes + size > maxBytes) {
                break;
            }
            bytes += size;
            end += Character.charCount(codePoint);
        }
        return value.substring(0, end);
    }
}
