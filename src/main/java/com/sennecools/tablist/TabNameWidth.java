package com.sennecools.tablist;

import com.google.common.collect.MapMaker;
import com.sennecools.tablist.TabNameRenderer.Decoration;
import com.sennecools.tablist.TabNameRenderer.Input;
import com.sennecools.tablist.TabNameRenderer.Literal;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Shortens tab names that vanilla would draw over the ping and the next column of a list with several columns. */
final class TabNameWidth {

    private static final int ROWS_PER_COLUMN = 20;
    private static final int MAX_LISTED_PLAYERS = 80;
    /** Vanilla leaves 50 of the 640 GUI pixels free; the server cannot see how wide a window really is. */
    private static final int LIST_WIDTH = 640 - 50;
    private static final int HEAD_AND_PING_WIDTH = 9 + 13;
    private static final int UNLIMITED = Integer.MAX_VALUE;

    /** Widths of space to tilde in the vanilla font. */
    private static final String ASCII_ADVANCES = "42466662444626266666666666225656"
            + "766666666466666666666666666464663666665662653666666646666664247";
    private static final int WIDE_GLYPH_ADVANCE = 9;
    private static final char ELLIPSIS = '\u2026';
    private static final int ELLIPSIS_ADVANCE = 8;

    private static final int MIN_TITLE_CODE_POINTS = 4;
    private static final int MIN_NICKNAME_CODE_POINTS = 8;

    private static final Map<ServerPlayer, Fitted> FITTED = new MapMaker().weakKeys().makeMap();

    private TabNameWidth() {
    }

    private record Fitted(Input whole, int budget, Input shown) {
    }

    static int columns(int listedPlayers) {
        int listed = Math.max(1, Math.min(MAX_LISTED_PLAYERS, listedPlayers));
        return (listed + ROWS_PER_COLUMN - 1) / ROWS_PER_COLUMN;
    }

    /** The pixels vanilla has for one name when this many players are listed. */
    static int budget(int listedPlayers) {
        int columns = columns(listedPlayers);
        return columns == 1 ? UNLIMITED : LIST_WIDTH / columns - HEAD_AND_PING_WIDTH;
    }

    /** Remembers the last result per player, so an unchanged name costs one comparison. */
    static Input fit(ServerPlayer player, Input whole, String profileName, int budget) {
        if (budget == UNLIMITED) {
            return whole;
        }
        Fitted fitted = FITTED.get(player);
        if (fitted == null || fitted.budget() != budget || !fitted.whole().equals(whole)) {
            fitted = new Fitted(whole, budget, shorten(whole, profileName, budget));
            FITTED.put(player, fitted);
        }
        return fitted.shown();
    }

    /** Cuts the automatic title first and a nickname last; a profile name and a template that places the title stay whole. */
    static Input shorten(Input input, String profileName, int budget) {
        if (input.line().contains(TabNameRenderer.TITLE) || input.line().contains(TabNameRenderer.BADGE)) {
            return input;
        }
        int excess = width(input) - budget;
        if (excess <= 0) {
            return input;
        }
        Input shorter = input;
        if (!input.decoration().title().text().isEmpty()) {
            Literal title = shortTitle(input.decoration().title(), excess);
            shorter = new Input(input.line(), input.name(), new Decoration(input.decoration().badge(), title),
                    input.decorateName(), input.afk());
            if (!title.text().isEmpty()) {
                return shorter;
            }
        }
        boolean nicknamed = !input.name().text().equals(profileName);
        return nicknamed && width(shorter) > budget ? withShortNickname(shorter, budget) : shorter;
    }

    /** Empty when too little of the title would be left to read. */
    private static Literal shortTitle(Literal title, int excess) {
        int[] codePoints = title.text().codePoints().toArray();
        int room = -excess - ELLIPSIS_ADVANCE;
        for (int codePoint : codePoints) {
            room += advance(codePoint);
        }
        int kept = 0;
        while (kept < codePoints.length && room >= advance(codePoints[kept])) {
            room -= advance(codePoints[kept++]);
        }
        kept = withoutTrailingSpace(codePoints, kept);
        if (kept < MIN_TITLE_CODE_POINTS) {
            return Literal.EMPTY;
        }
        List<Integer> rgb = title.rgb();
        // One color per letter: the kept letters keep theirs and the ellipsis takes the next one.
        return new Literal(cut(codePoints, kept), rgb.size() > kept + 1 ? rgb.subList(0, kept + 1) : rgb);
    }

    private static Input withShortNickname(Input input, int budget) {
        int[] codePoints = input.name().text().codePoints().toArray();
        if (codePoints.length <= MIN_NICKNAME_CODE_POINTS + 1) {
            return input;
        }
        int low = MIN_NICKNAME_CODE_POINTS;
        int high = codePoints.length - 1;
        while (low < high) {
            int middle = (low + high + 1) / 2;
            if (width(withNickname(input, codePoints, middle)) <= budget) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return withNickname(input, codePoints, low);
    }

    private static Input withNickname(Input input, int[] codePoints, int kept) {
        String nickname = cut(codePoints, withoutTrailingSpace(codePoints, kept));
        return new Input(input.line(), new Literal(nickname, input.name().rgb()), input.decoration(),
                input.decorateName(), input.afk());
    }

    private static String cut(int[] codePoints, int kept) {
        return new String(codePoints, 0, kept) + ELLIPSIS;
    }

    private static int withoutTrailingSpace(int[] codePoints, int end) {
        while (end > 0 && Character.isWhitespace(codePoints[end - 1])) {
            end--;
        }
        return end;
    }

    private static int width(Input input) {
        return width(TabListVariables.parseColoredText(TabNameRenderer.render(input)));
    }

    static int width(Component text) {
        int[] width = {0};
        text.visit((style, part) -> {
            int bold = style.isBold() ? 1 : 0;
            for (int i = 0; i < part.length(); i = part.offsetByCodePoints(i, 1)) {
                width[0] += advance(part.codePointAt(i)) + bold;
            }
            return Optional.empty();
        }, Style.EMPTY);
        return width[0];
    }

    /** Exact for ASCII; other characters count as a wide glyph, because their fonts differ per client. */
    private static int advance(int codePoint) {
        if (codePoint >= ' ' && codePoint <= '~') {
            return ASCII_ADVANCES.charAt(codePoint - ' ') - '0';
        }
        return codePoint == ELLIPSIS ? ELLIPSIS_ADVANCE : WIDE_GLYPH_ADVANCE;
    }
}
