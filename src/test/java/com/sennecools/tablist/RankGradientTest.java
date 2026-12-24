package com.sennecools.tablist;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class RankGradientTest {

    private static final List<String> STOPS = List.of("#F6A6D8", "#8F7CFF");
    private static final Style FIRST_STOP = Style.EMPTY.withColor(0xF6A6D8);
    private static final Style LAST_STOP = Style.EMPTY.withColor(0x8F7CFF);
    private static final Style WHITE = Style.EMPTY.withColor(ChatFormatting.WHITE);

    private record Glyph(String text, Style style) {
    }

    private static List<Glyph> glyphs(Component component) {
        List<Glyph> glyphs = new ArrayList<>();
        //? if >=26.4 {
        /*component.visitUnbounded((style, text) -> {*/
        //?} else {
        component.visit((style, text) -> {
        //?}
            text.codePoints().forEach(c -> glyphs.add(new Glyph(Character.toString(c), style)));
            return Optional.empty();
        }, Style.EMPTY);
        return glyphs;
    }

    private static Component render(String template) {
        return TabListVariables.parseColoredText(TabListVariables.convertColorCodes(template));
    }

    private static String visible(String rawPrefix) {
        return RankGradient.of(rawPrefix, STOPS).visiblePrefix();
    }

    @Test
    void ftbPrefixBecomesGradientTemplateWithOneTrailingSpace() {
        RankGradient gradient = RankGradient.of("&c[Owner] &f", STOPS);
        assertEquals("[Owner] ", gradient.visiblePrefix());
        assertEquals("<gradient:#F6A6D8:#8F7CFF>[Owner]</gradient> &f", gradient.template());
    }

    @Test
    void everySupportedStyleSyntaxGivesTheSameGradient() {
        RankGradient expected = RankGradient.of("[Owner]", STOPS);
        for (String raw : List.of(
                "\u00A7c[Owner]\u00A7r ",
                "&C&L[Owner]&R",
                "&#FF0000[Ow&#00ff00ner]   ",
                "<#FF0000>[Owner] ",
                "<#FF0000>[Owner]</#0000FF> &7",
                "&x&f&f&0&0&0&0[Owner]",
                "\u00A7x\u00A7f\u00A7f\u00A70\u00A70\u00A70\u00A70[Owner] \u00A7f",
                "<gradient:#FF0000:#00FF00:#0000FF>&l[Owner]</gradient> &f",
                "<gradient:red:blue>[Owner]</gradient>",
                "<gradient:#FF0000:#0000FF [Owner]",
                " &c [Owner]\u00A0\u200B\n")) {
            assertEquals(expected, RankGradient.of(raw, STOPS), raw);
        }
    }

    @Test
    void absentStopsOrBlankPrefixGiveNoGradient() {
        assertNull(RankGradient.of("&c[Owner] &f", null));
        assertNull(RankGradient.of("&c[Owner] &f", List.of()));
        for (String raw : Arrays.asList(null, "", "  ", "&f", "&c &r", "\u00A7", "\u00A7f\u00A0", "\u200B",
                "<gradient:#FF0000:#0000FF> </gradient>", "<#FF0000></#0000FF>")) {
            assertNull(RankGradient.of(raw, STOPS), raw);
        }
    }

    @Test
    void unvalidatedStopsAreRejectedInsteadOfRenderingRawTags() {
        for (List<String> stops : List.of(List.of("#F6A6D8"), List.of("#F6A6D8", "red"),
                List.of("#F6A6D8", "8F7CFF"), List.of("#F6A6D8", "#8F7CFF>"))) {
            assertThrows(IllegalArgumentException.class, () -> RankGradient.of("[Owner]", stops), stops.toString());
        }
    }

    @Test
    void visibleTextThatOnlyLooksLikeMarkupIsPreserved() {
        assertEquals("<VIP> Tom & Jerry #1 ", visible("&a<VIP> Tom & Jerry #1 &f"));
    }

    @Test
    void codesJoinedByStrippingAreStrippedToo() {
        assertEquals("[Owner] ", visible("&&cc[Owner]"));
        assertEquals("[Owner] ", visible("&<#FF0000>#00FF00[Owner]"));
        assertEquals("[Owner] ", visible("<grad&cient:#FF0000:#0000FF>[Owner]</grad&cient>"));
    }

    @Test
    void longPrefixesAreBoundedWithoutSplittingSurrogatePairs() {
        String star = Character.toString(0x1F31F);
        String bounded = star.repeat(RankGradient.MAX_VISIBLE_CODE_POINTS);
        assertEquals(bounded + " ", visible("&c" + bounded + "&f"));
        assertEquals(bounded + " ", visible("&c" + star.repeat(10_000)));

        String beforeSpace = "a".repeat(RankGradient.MAX_VISIBLE_CODE_POINTS - 1);
        assertEquals(beforeSpace + " ", visible(beforeSpace + " b"));
    }

    @Test
    void componentRunsFromFirstToLastStopWithoutOldStyles() {
        Component component = RankGradient.of("&c&l[Owner] &f", STOPS).component();
        List<Glyph> glyphs = glyphs(component);

        assertEquals("[Owner] ", component.getString());
        assertEquals(new Glyph("[", FIRST_STOP), glyphs.get(0));
        assertEquals(new Glyph("]", LAST_STOP), glyphs.get(6));
        assertEquals(" ", glyphs.get(7).text());
        assertEquals(7, glyphs.subList(0, 7).stream().map(Glyph::style).distinct().count());
        assertTrue(glyphs.stream().noneMatch(glyph -> glyph.style().isBold()));
    }

    @Test
    void middleStopLandsOnTheMiddleCharacter() {
        List<Glyph> glyphs = glyphs(RankGradient.of("abc", List.of("#FF0000", "#00FF00", "#0000FF")).component());
        assertEquals(List.of(new Glyph("a", Style.EMPTY.withColor(0xFF0000)),
                new Glyph("b", Style.EMPTY.withColor(0x00FF00)),
                new Glyph("c", Style.EMPTY.withColor(0x0000FF))), glyphs.subList(0, 3));
    }

    @Test
    void usernameAfterTheTemplateIsPlainWhite() {
        List<Glyph> glyphs = glyphs(render(
                RankGradient.of("<gradient:#FF0000:#0000FF>&l&o[Owner]</gradient> ", STOPS).template() + "Steve"));
        assertEquals(List.of("S", "t", "e", "v", "e"), glyphs.subList(8, 13).stream().map(Glyph::text).toList());
        assertTrue(glyphs.subList(8, 13).stream().allMatch(glyph -> glyph.style().equals(WHITE)));
    }

    @Test
    void componentDoesNotLeakItsStyleIntoAppendedText() {
        RankGradient gradient = RankGradient.of("&c&l[Owner] &f", STOPS);
        List<Glyph> glyphs = glyphs(gradient.component().copy().append("Steve"));
        assertEquals(13, glyphs.size());
        assertTrue(glyphs.subList(8, 13).stream().allMatch(glyph -> glyph.style().isEmpty()));
        assertEquals("[Owner] ", gradient.component().getString());
    }
}
