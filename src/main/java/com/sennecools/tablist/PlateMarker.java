package com.sennecools.tablist;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringDecomposer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** A name plate as {@code rrggbb:rrggbb:shownName}; Better-UI finds it as insertion text on a name in the player list. */
final class PlateMarker {

    private static final String PREFIX = "betterleveling:plate:";
    private static final Pattern COLOURS = Pattern.compile("[0-9a-f]{6}:[0-9a-f]{6}:");
    private static final int NAME_START = 14;

    private PlateMarker() {
    }

    /** Null unless there are two 24-bit colours and a literal name. */
    static String encode(List<Integer> rgb, String name) {
        if (rgb == null || rgb.size() != 2 || !isColour(rgb.get(0)) || !isColour(rgb.get(1)) || !isName(name)) {
            return null;
        }
        return String.format(Locale.ROOT, "%06x:%06x:%s", rgb.get(0), rgb.get(1), name);
    }

    static boolean valid(String marker) {
        return marker != null && COLOURS.matcher(marker).lookingAt() && isName(marker.substring(NAME_START));
    }

    /** Marks the last occurrence of the name as a word of its own; the text is returned as is when there is none. */
    static Component apply(Component text, String marker) {
        if (!valid(marker)) {
            return text;
        }
        String name = marker.substring(NAME_START);
        StringBuilder shown = new StringBuilder();
        // One style per code point, with legacy formatting codes resolved as the client draws them.
        List<Style> styles = new ArrayList<>();
        text.visit((style, part) -> {
            StringDecomposer.iterateFormatted(part, style, (index, resolved, codePoint) -> {
                shown.appendCodePoint(codePoint);
                styles.add(resolved);
                return true;
            });
            return Optional.empty();
        }, Style.EMPTY);
        int start = wordStart(shown, name);
        if (start < 0) {
            return text;
        }
        int from = shown.codePointCount(0, start);
        int to = from + name.codePointCount(0, name.length());
        for (int i = from; i < to; i++) {
            styles.set(i, styles.get(i).withInsertion(PREFIX + marker));
        }
        return join(shown.codePoints().toArray(), styles);
    }

    private static Component join(int[] codePoints, List<Style> styles) {
        MutableComponent joined = Component.empty();
        int start = 0;
        for (int i = 1; i <= codePoints.length; i++) {
            if (i == codePoints.length || !styles.get(i).equals(styles.get(start))) {
                joined.append(Component.literal(new String(codePoints, start, i - start)).setStyle(styles.get(start)));
                start = i;
            }
        }
        return joined;
    }

    private static int wordStart(StringBuilder line, String name) {
        int start = line.lastIndexOf(name);
        while (start > 0 && (Character.isLetterOrDigit(line.charAt(start - 1)) || line.charAt(start - 1) == '_')) {
            start = line.lastIndexOf(name, start - 1);
        }
        return start;
    }

    private static boolean isColour(Integer rgb) {
        return rgb != null && rgb >= 0 && rgb <= 0xFFFFFF;
    }

    private static boolean isName(String name) {
        return name != null && !name.isBlank() && name.length() <= PeerSnapshot.Player.MAX_STYLED_NAME_TEXT
                && name.codePoints().allMatch(codePoint -> codePoint != '\u00A7' && NameCosmetics.isDrawable(codePoint));
    }
}
