package com.sennecools.tablist;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Draws a tab name; names, titles and badges go in after the template is parsed, so they always stay literal text. */
final class TabNameRenderer {

    /** Unicode noncharacters, which no template can contain as text, mark where literal text goes. */
    static final String NAME = "\uFDD0";
    static final String TITLE = "\uFDD1";
    static final String BADGE = "\uFDD2";

    private static final List<Integer> DEFAULT_TITLE_RGB = List.of(0xFFAA00);
    private static final List<Integer> DEFAULT_BADGE_RGB = List.of(0xFFFFFF);
    private static final String RESET = "\u00A7r";
    private static final Pattern CODE =
            Pattern.compile("(?i)\u00A7(?:(?<hex>x(?:\u00A7[0-9a-f]){6})|(?<color>[0-9a-f])|(?<reset>r)|[k-o])");

    private final StringBuilder out = new StringBuilder();
    private String color = "";
    private String modifiers = "";

    private TabNameRenderer() {
    }

    /** Text that is never parsed, with gradient stops; without stops it takes the style around it. */
    record Literal(String text, List<Integer> rgb) {

        static final Literal EMPTY = new Literal("", List.of());

        Literal {
            rgb = List.copyOf(rgb);
        }
    }

    record Decoration(Literal badge, Literal title) {

        static final Decoration EMPTY = new Decoration(Literal.EMPTY, Literal.EMPTY);

        /** Takes the colors from the shown display name, because Better Leveling only publishes the texts. */
        static Decoration of(NameCosmetics cosmetics, String name, Component shown) {
            ShownText text = new ShownText(shown, name);
            Literal title = text.previous(cosmetics.title());
            return new Decoration(text.previous(cosmetics.badge()), title);
        }

        boolean isEmpty() {
            return badge.text().isEmpty() && title.text().isEmpty();
        }
    }

    /** Everything that decides how a tab name looks; equal inputs render equally. */
    record Input(String line, Literal name, Decoration decoration, boolean decorateName, boolean afk) {
    }

    static String render(Input input) {
        String rendered = new TabNameRenderer().draw(input);
        return input.afk() ? "\u00A77" + CODE.matcher(rendered).replaceAll("") : rendered;
    }

    private String draw(Input input) {
        Slot name = new Slot(input.name());
        Slot title = new Slot(input.decoration().title());
        Slot badge = new Slot(input.decoration().badge());
        // One mark per code point, so a gradient in the template spreads over the final text.
        String line = TabListVariables.convertColorCodes(input.line()
                .replace(NAME, NAME.repeat(name.codePoints.length))
                .replace(TITLE, TITLE.repeat(title.codePoints.length))
                .replace(BADGE, BADGE.repeat(badge.codePoints.length)));
        boolean decorate = input.decorateName() && !input.decoration().isEmpty();

        Matcher code = CODE.matcher(line);
        int i = 0;
        while (i < line.length()) {
            if (code.region(i, line.length()).lookingAt()) {
                follow(code);
                out.append(code.group());
                i = code.end();
                continue;
            }
            char c = line.charAt(i++);
            if (c == NAME.charAt(0)) {
                if (decorate) {
                    decorate = false;
                    decorate(input.decoration());
                }
                name.drawNext(!name.rgb.isEmpty());
            } else if (c == TITLE.charAt(0)) {
                title.drawNext(color.isEmpty() && !title.rgb.isEmpty());
            } else if (c == BADGE.charAt(0)) {
                badge.drawNext(color.isEmpty() && !badge.rgb.isEmpty());
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private void follow(Matcher code) {
        if (code.group("hex") != null) {
            color = code.group();
        } else if (code.group("color") != null) {
            color = code.group();
            modifiers = "";
        } else if (code.group("reset") != null) {
            color = "";
            modifiers = "";
        } else {
            modifiers += code.group();
        }
    }

    /** Better Leveling's own order and spacing, so with tabListNames=true it recognizes them and adds nothing. */
    private void decorate(Decoration decoration) {
        out.append(RESET);
        decorate(decoration.badge(), DEFAULT_BADGE_RGB);
        decorate(decoration.title(), DEFAULT_TITLE_RGB);
        out.append(color).append(modifiers);
    }

    private void decorate(Literal part, List<Integer> defaultRgb) {
        if (part.text().isEmpty()) return;
        List<Integer> stops = part.rgb().isEmpty() ? defaultRgb : part.rgb();
        int[] codePoints = part.text().codePoints().toArray();
        for (int i = 0; i < codePoints.length; i++) {
            appendColor(interpolate(stops, i, codePoints.length));
            out.appendCodePoint(codePoints[i]);
        }
        out.append(RESET).append(' ');
    }

    private void appendColor(int rgb) {
        out.append("\u00A7x");
        for (int shift = 20; shift >= 0; shift -= 4) {
            out.append('\u00A7').append(Character.forDigit(rgb >> shift & 0xF, 16));
        }
    }

    /** The interpolation Better Leveling uses for names in chat. */
    private static int interpolate(List<Integer> stops, int index, int length) {
        if (stops.size() == 1 || length == 1) return stops.get(0);
        double scaled = (double) index / (length - 1) * (stops.size() - 1);
        int lower = Math.min((int) scaled, stops.size() - 2);
        double local = scaled - lower;
        int from = stops.get(lower);
        int to = stops.get(lower + 1);
        return channel(from >> 16, to >> 16, local) << 16
                | channel(from >> 8, to >> 8, local) << 8
                | channel(from, to, local);
    }

    private static int channel(int from, int to, double t) {
        int start = from & 0xFF;
        return (int) Math.round(start + ((to & 0xFF) - start) * t);
    }

    /** Hands out the code points of one literal, again from the start when the template repeats it. */
    private final class Slot {

        private final int[] codePoints;
        private final List<Integer> rgb;
        private int next;

        private Slot(Literal literal) {
            codePoints = literal.text().codePoints().toArray();
            rgb = literal.rgb();
        }

        private void drawNext(boolean colored) {
            if (colored) appendColor(interpolate(rgb, next, codePoints.length));
            out.appendCodePoint(codePoints[next]);
            next = (next + 1) % codePoints.length;
            if (colored && next == 0) out.append(RESET).append(color).append(modifiers);
        }
    }

    /** A shown name with its color per character, searched from the player name back to the front. */
    private static final class ShownText {

        private final StringBuilder text = new StringBuilder();
        private final List<Optional<TextColor>> colors = new ArrayList<>();
        private int end;

        private ShownText(Component shown, String name) {
            if (shown != null) {
                shown.visit((style, part) -> {
                    text.append(part);
                    for (int i = 0; i < part.length(); i++) {
                        colors.add(Optional.ofNullable(style.getColor()));
                    }
                    return Optional.empty();
                }, Style.EMPTY);
            }
            int start = text.lastIndexOf(name);
            end = start < 0 ? text.length() : start;
        }

        private Literal previous(String wanted) {
            if (wanted.isEmpty()) return Literal.EMPTY;
            int start = text.lastIndexOf(wanted, end - wanted.length());
            if (start < 0) return new Literal(wanted, List.of());
            end = start;
            List<Integer> rgb = new ArrayList<>();
            for (int i = start; i < start + wanted.length(); i = text.offsetByCodePoints(i, 1)) {
                if (colors.get(i).isEmpty()) return new Literal(wanted, List.of());
                rgb.add(colors.get(i).get().getValue());
            }
            return new Literal(wanted, rgb);
        }
    }
}
