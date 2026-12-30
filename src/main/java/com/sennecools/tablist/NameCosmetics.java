package com.sennecools.tablist;

import java.util.ArrayList;
import java.util.List;

/** Equipped name cosmetics as bounded literal text without formatting codes; empty values are unequipped. */
record NameCosmetics(String title, String badge, List<Integer> nameRgb, List<Integer> plateRgb) {

    static final int MAX_TITLE_CODE_POINTS = 64;
    static final int MAX_BADGE_CODE_POINTS = 16;
    static final int MAX_NAME_STOPS = 64;
    private static final int MAX_SCANNED_CHARS = 1024;
    private static final String FORMATTING_CODES = "0123456789abcdefklmnorx";

    static final NameCosmetics EMPTY = new NameCosmetics("", "", List.of());

    NameCosmetics {
        title = literal(title, MAX_TITLE_CODE_POINTS);
        badge = literal(badge, MAX_BADGE_CODE_POINTS);
        nameRgb = List.copyOf(nameRgb);
        plateRgb = List.copyOf(plateRgb);
    }

    NameCosmetics(String title, String badge, List<Integer> nameRgb) {
        this(title, badge, nameRgb, List.of());
    }

    boolean isEmpty() {
        return equals(EMPTY);
    }

    /** Reads at most {@link #MAX_NAME_STOPS} colors; anything but a 24-bit RGB integer is rejected. */
    static List<Integer> stops(List<?> colors) {
        List<Integer> stops = new ArrayList<>(Math.min(colors.size(), MAX_NAME_STOPS));
        for (Object color : colors) {
            if (stops.size() == MAX_NAME_STOPS) {
                break;
            }
            if (!(color instanceof Integer rgb) || rgb < 0 || rgb > 0xFFFFFF) {
                throw new IllegalArgumentException("Name gradient colors must be integers from 0x000000 to 0xFFFFFF");
            }
            stops.add(rgb);
        }
        return stops;
    }

    /** A name plate has no colors or exactly a fill and a border. */
    static List<Integer> plate(List<?> colors) {
        if (!colors.isEmpty() && colors.size() != 2) {
            throw new IllegalArgumentException("Name plates have two colors, not " + colors.size());
        }
        return stops(colors);
    }

    private static String literal(String text, int maxCodePoints) {
        if (text == null) {
            return "";
        }
        StringBuilder visible = new StringBuilder();
        int end = Math.min(text.length(), MAX_SCANNED_CHARS);
        int kept = 0;
        int i = 0;
        while (i < end && kept < maxCodePoints) {
            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            if (codePoint == '\u00A7') {
                if (i < end && FORMATTING_CODES.indexOf(Character.toLowerCase(text.charAt(i))) >= 0) {
                    i++;
                }
            } else if (isDrawable(codePoint)) {
                visible.appendCodePoint(codePoint);
                kept++;
            }
        }
        String result = visible.toString();
        return result.isBlank() ? "" : result;
    }

    static boolean isDrawable(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.CONTROL, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SURROGATE -> false;
            default -> true;
        };
    }
}
