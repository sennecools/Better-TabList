package com.sennecools.tablist;

import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.regex.Pattern;

/** A rank prefix recolored with a configured gradient, followed by one space and a reset to plain white. */
public record RankGradient(String visiblePrefix, String template) {

    static final int MAX_VISIBLE_CODE_POINTS = 64;

    private static final Pattern STOP_PATTERN = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final Pattern STYLE_PATTERN = Pattern.compile(
            "(?i)\u00A7.?|&#[0-9a-f]{6}|&x(?:&[0-9a-f]){6}|&[0-9a-fk-or]"
                    + "|</?#[0-9a-f]{6}>|<gradient:[^<>\\s]*>?|</?gradient>");
    private static final String BLANK = "[\\s\\p{Z}\\p{Cc}\\p{Cf}]+";
    private static final Pattern EDGE_BLANK_PATTERN = Pattern.compile("^" + BLANK + "|" + BLANK + "$");

    /** Returns null without stops or visible prefix text; stops must be at least two #RRGGBB colors. */
    public static RankGradient of(String rawPrefix, List<String> stops) {
        if (stops == null || stops.isEmpty()) return null;
        if (stops.size() < 2 || !stops.stream().allMatch(stop -> STOP_PATTERN.matcher(stop).matches())) {
            throw new IllegalArgumentException("A rank gradient needs at least two #RRGGBB stops: " + stops);
        }

        String visible = rawPrefix == null ? "" : visibleText(rawPrefix);
        if (visible.isEmpty()) return null;
        return new RankGradient(visible + " ",
                "<gradient:" + String.join(":", stops) + ">" + visible + "</gradient> &f");
    }

    public Component component() {
        return TabListVariables.parseColoredText(TabListVariables.convertColorCodes(template));
    }

    private static String visibleText(String rawPrefix) {
        String text = trimBlank(stripStyles(rawPrefix));
        if (text.codePointCount(0, text.length()) <= MAX_VISIBLE_CODE_POINTS) return text;
        return trimBlank(text.substring(0, text.offsetByCodePoints(0, MAX_VISIBLE_CODE_POINTS)));
    }

    private static String stripStyles(String text) {
        String previous;
        // Repeated because removing one code can join its neighbours into another, such as "&&cc".
        do {
            previous = text;
            text = STYLE_PATTERN.matcher(previous).replaceAll("");
        } while (!text.equals(previous));
        return text;
    }

    private static String trimBlank(String text) {
        return EDGE_BLANK_PATTERN.matcher(text).replaceAll("");
    }
}
