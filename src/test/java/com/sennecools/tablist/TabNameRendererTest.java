package com.sennecools.tablist;

import com.sennecools.tablist.TabNameRenderer.Decoration;
import com.sennecools.tablist.TabNameRenderer.Input;
import com.sennecools.tablist.TabNameRenderer.Literal;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabNameRendererTest {

    private static final String S = "\u00A7";
    private static final String NAME = TabNameRenderer.NAME;
    private static final String OWNER = "<gradient:#F6A6D8:#8F7CFF>[Owner]</gradient> ";
    private static final String CROWN = "\u265B";
    private static final String TRIDENT = new String(Character.toChars(0x1F531));

    // Colors that Better Leveling 1.2.0 showed in chat for the same name, title and gradient.
    private static final List<Integer> GRADIENT = List.of(0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x55FFFF, 0xFF55FF);
    private static final List<Integer> AMBER_IN_CHAT = List.of(0xFF5555, 0xFFBF15, 0xAAFF55, 0x55FFD5, 0xFF55FF);
    private static final List<Integer> MYTHIC_IN_CHAT =
            List.of(0xFF5555, 0xFF7733, 0xFF9911, 0xFFBB11, 0xFFDD33, 0xFFFF55);
    private static final List<Integer> CROWN_IN_CHAT = List.of(0xFFD700);

    private static final NameCosmetics EQUIPPED = new NameCosmetics("Mythic", CROWN, GRADIENT);

    private record Letter(String text, Style style) {
    }

    private static List<Letter> letters(String rendered) {
        List<Letter> letters = new ArrayList<>();
        TabListVariables.parseColoredText(rendered).visit((style, text) -> {
            text.codePoints().forEach(c -> letters.add(new Letter(Character.toString(c), style)));
            return Optional.empty();
        }, Style.EMPTY);
        return letters;
    }

    private static String text(String rendered) {
        return TabListVariables.parseColoredText(rendered).getString();
    }

    private static List<Letter> part(String rendered, String part) {
        String text = text(rendered);
        int start = text.lastIndexOf(part);
        assertTrue(start >= 0, () -> part + " in " + text);
        int from = text.codePointCount(0, start);
        return letters(rendered).subList(from, from + part.codePointCount(0, part.length()));
    }

    private static List<Integer> colors(String rendered, String part) {
        return part(rendered, part).stream().map(letter -> letter.style().getColor())
                .map(color -> color == null ? null : color.getValue()).toList();
    }

    private static List<Integer> repeated(int rgb, int count) {
        return Collections.nCopies(count, rgb);
    }

    private static MutableComponent colored(String text, List<Integer> colors) {
        MutableComponent out = Component.empty();
        int[] codePoints = text.codePoints().toArray();
        for (int i = 0; i < codePoints.length; i++) {
            TextColor color = TextColor.fromRgb(colors.get(i));
            out.append(Component.literal(Character.toString(codePoints[i])).withStyle(style -> style.withColor(color)));
        }
        return out;
    }

    /** The display name as captured from a real server: rank prefix, badge, title and name in nested components. */
    private static Component shown(String rank, Component name) {
        Component decorated = Component.empty()
                .append(colored(CROWN, CROWN_IN_CHAT)).append(" ")
                .append(colored("Mythic", MYTHIC_IN_CHAT)).append(" ")
                .append(name);
        return Component.empty().append(Component.empty()
                .append(Component.literal(rank).withStyle(ChatFormatting.RED)).append(decorated).append(""));
    }

    private static Input input(String line, String name, NameCosmetics cosmetics, Component shown) {
        return new Input(line, new Literal(name, cosmetics.nameRgb()), Decoration.of(cosmetics, name, shown), true, false);
    }

    private static String live(String tag, String name, NameCosmetics cosmetics, Component shown) {
        return TabNameRenderer.render(input("&8" + tag + " " + OWNER + "&f" + NAME + "&7  12h", name, cosmetics, shown));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[ATM10]", "[Mons]"})
    void liveFormatsShowRankBadgeTitleAndNameInOrder(String tag) {
        String rendered = live(tag, "Amber", EQUIPPED, shown("[Owner] ", colored("Amber", AMBER_IN_CHAT)));

        assertEquals(tag + " [Owner] " + CROWN + " Mythic Amber  12h", text(rendered));
        assertEquals(repeated(0x555555, tag.length()), colors(rendered, tag));
        assertEquals(repeated(0xAAAAAA, 3), colors(rendered, "12h"));
    }

    @Test
    void nameGradientEqualsChatForEveryCodePoint() {
        String rendered = live("[ATM10]", "Amber", new NameCosmetics("", "", GRADIENT), null);

        assertEquals("[ATM10] [Owner] Amber  12h", text(rendered));
        assertEquals(AMBER_IN_CHAT, colors(rendered, "Amber"));
        assertEquals(List.of(0xFF5555, 0xFF8A20, 0xFFBF15, 0xFFF44A, 0xAAFF55, 0x55FF6A, 0x55FFD5, 0x95BFFF, 0xFF55FF),
                colors(live("[ATM10]", "Senne1009", new NameCosmetics("", "", GRADIENT), null), "Senne1009"));
    }

    @Test
    void oneGradientStopIsASolidName() {
        assertEquals(repeated(0x12ABCD, 4),
                colors(live("[Mons]", "Alex", new NameCosmetics("", "", List.of(0x12ABCD)), null), "Alex"));
    }

    @Test
    void nicknameUsesTheNameGradientAndTheShownTitleColors() {
        Component nick = Component.literal("Nicked").withStyle(ChatFormatting.WHITE);
        String rendered = live("[Mons]", "Nicked", EQUIPPED, shown("[Owner] ", nick));

        assertEquals("[Mons] [Owner] " + CROWN + " Mythic Nicked  12h", text(rendered));
        assertEquals(GRADIENT, colors(rendered, "Nicked"));
        assertEquals(MYTHIC_IN_CHAT, colors(rendered, "Mythic"));
        assertEquals(CROWN_IN_CHAT, colors(rendered, CROWN));
    }

    @Test
    void titleAndBadgeKeepTheirExactShownColors() {
        String rendered = live("[ATM10]", "Amber", EQUIPPED, shown("[Owner] ", colored("Amber", AMBER_IN_CHAT)));

        assertEquals(CROWN_IN_CHAT, colors(rendered, CROWN));
        assertEquals(MYTHIC_IN_CHAT, colors(rendered, "Mythic"));
        assertEquals(AMBER_IN_CHAT, colors(rendered, "Amber"));
    }

    @Test
    void badgeAndTitleAreEachFollowedByOneUnstyledSpace() {
        for (Component shown : Arrays.asList(null, shown("[Owner] ", Component.literal("Amber")))) {
            List<Letter> decorated = part(live("[ATM10]", "Amber", EQUIPPED, shown), CROWN + " Mythic Amber");
            assertEquals(new Letter(" ", Style.EMPTY), decorated.get(1));
            assertEquals(new Letter(" ", Style.EMPTY), decorated.get(8));
        }
    }

    @Test
    void rankWithTheSameWordDoesNotLendItsColorToTheTitle() {
        Component shown = shown("Mythic " + CROWN + " ", Component.literal("Mythic"));
        String rendered = live("[ATM10]", "Mythic", new NameCosmetics("Mythic", CROWN, List.of()), shown);

        assertEquals(MYTHIC_IN_CHAT, colors(rendered, "Mythic Mythic").subList(0, 6));
        assertEquals(CROWN_IN_CHAT, colors(rendered, CROWN));
    }

    @Test
    void titleAndBadgeStandOutWhenTheirColorsAreNotShown() {
        for (Component shown : Arrays.asList(null, Component.literal("Amber"),
                Component.literal(CROWN + " Mythic Amber"))) {
            String rendered = live("[ATM10]", "Amber", EQUIPPED, shown);
            assertEquals(List.of(0xFFFFFF), colors(rendered, CROWN));
            assertEquals(repeated(0xFFAA00, 6), colors(rendered, "Mythic"));
        }
    }

    @Test
    void titleOrBadgeAloneLeavesNoExtraSpace() {
        assertEquals("[Mons] [Owner] Mythic Amber  12h",
                text(live("[Mons]", "Amber", new NameCosmetics("Mythic", "", List.of()), null)));
        assertEquals("[Mons] [Owner] " + CROWN + " Amber  12h",
                text(live("[Mons]", "Amber", new NameCosmetics("", CROWN, List.of()), null)));
    }

    @Test
    void longNamesAndTitlesStayComplete() {
        String longestNick = "A Nickname Of Thirty Character";
        for (String name : List.of("Sixteen_Letters_", longestNick)) {
            for (String title : List.of("Professionally AFK", "Snack Enthusiast", "T".repeat(64))) {
                String rendered = live("[ATM10]", name, new NameCosmetics(title, TRIDENT, GRADIENT), null);
                assertEquals("[ATM10] [Owner] " + TRIDENT + " " + title + " " + name + "  12h", text(rendered));
            }
        }
    }

    @Test
    void theLongestDecoratedNameFitsInAPeerSnapshot() {
        String rendered = TabNameRenderer.render(input(NAME, "A Nickname Of Thirty Character",
                new NameCosmetics("T".repeat(64), "B".repeat(16), GRADIENT), null));
        assertEquals(rendered, new PeerSnapshot.Player(new UUID(0, 1), "Alex", 1, null, null, "", 0, null,
                rendered).styledName());
    }

    @Test
    void surrogatePairsCountAsOneGradientStep() {
        String rendered = live("[ATM10]", "a" + TRIDENT + "b", new NameCosmetics("", "", List.of(0xFF0000, 0x0000FF)), null);
        assertEquals(List.of(0xFF0000, 0x800080, 0x0000FF), colors(rendered, "a" + TRIDENT + "b"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"&cBob", "&#FF0000Bob", "<#FF0000>Bob</#0000FF>", "<gradient:#FF0000:#0000FF>Bob</gradient>",
            "{balance}", "{name}{title}", "#TPS#N", "$1\\"})
    void namesTitlesAndBadgesAreNeverParsed(String hostile) {
        String rendered = live("[ATM10]", hostile, new NameCosmetics(hostile, "&c", GRADIENT), null);
        assertEquals("[ATM10] [Owner] &c " + hostile + " " + hostile + "  12h", text(rendered));
    }

    @Test
    void literalTextDoesNotJoinTheTemplateAroundIt() {
        assertEquals("&cBob", text(TabNameRenderer.render(input("&" + NAME, "cBob", NameCosmetics.EMPTY, null))));
        assertEquals("<#FF0000>x", text(TabNameRenderer.render(input("<#" + NAME + ">x", "FF0000", NameCosmetics.EMPTY, null))));
    }

    @Test
    void plainPlayersKeepTheOutputOfTheTemplate() {
        for (String format : List.of("&8[ATM10] &f%s&7  12h", "&l%s", "%s", "&a[%s] &f%s",
                "<gradient:#FF0000:#0000FF>%s</gradient>!", "<gradient:#FF0000:#0000FF>&l[%s]</gradient> &7x")) {
            assertEquals(TabListVariables.convertColorCodes(format.replace("%s", "Alex")),
                    TabNameRenderer.render(input(format.replace("%s", NAME), "Alex", NameCosmetics.EMPTY, null)));
        }
    }

    @Test
    void decorationsDoNotShiftATemplateGradient() {
        String line = "<gradient:#FF0000:#0000FF>&l" + NAME + "</gradient>&7!";
        String rendered = TabNameRenderer.render(input(line, "abc", new NameCosmetics("Mythic", CROWN, List.of()), null));

        assertEquals(CROWN + " Mythic abc!", text(rendered));
        assertEquals(List.of(0xFF0000, 0x800080, 0x0000FF), colors(rendered, "abc"));
        assertTrue(part(rendered, "abc").stream().allMatch(letter -> letter.style().isBold()));
        assertTrue(part(rendered, CROWN + " Mythic ").stream().noneMatch(letter -> letter.style().isBold()));
    }

    @Test
    void equippedNameGradientWinsOverATemplateGradient() {
        String line = "<gradient:#FF0000:#0000FF>" + NAME + "</gradient>";
        assertEquals(AMBER_IN_CHAT, colors(TabNameRenderer.render(
                input(line, "Amber", new NameCosmetics("", "", GRADIENT), null)), "Amber"));
    }

    @Test
    void templateStyleContinuesAfterTheCosmetics() {
        String rendered = TabNameRenderer.render(input("&#12ABCD&l" + NAME + " tail", "Amber", EQUIPPED, null));

        assertTrue(part(rendered, "Amber").stream().allMatch(letter -> letter.style().isBold()));
        assertEquals(repeated(0x12ABCD, 5), colors(rendered, " tail"));
        assertTrue(part(rendered, " tail").stream().allMatch(letter -> letter.style().isBold()));
    }

    @Test
    void explicitPlacementKeepsTheOwnersPositionAndColor() {
        NameCosmetics cosmetics = new NameCosmetics("Mythic", CROWN, List.of());
        Component shown = shown("[Owner] ", Component.literal("Amber"));
        String line = NAME + " &b" + TabNameRenderer.TITLE + "&r (" + TabNameRenderer.BADGE + ") end";
        String rendered = TabNameRenderer.render(new Input(line, new Literal("Amber", List.of()),
                Decoration.of(cosmetics, "Amber", shown), false, false));

        assertEquals("Amber Mythic (" + CROWN + ") end", text(rendered));
        assertEquals(repeated(0x55FFFF, 6), colors(rendered, "Mythic"));
        assertEquals(CROWN_IN_CHAT, colors(rendered, CROWN));
        assertTrue(part(rendered, ") end").stream().allMatch(letter -> letter.style().isEmpty()));
    }

    @Test
    void decorationsStandOnlyBeforeTheFirstName() {
        assertEquals(CROWN + " Mythic Amber / Amber",
                text(TabNameRenderer.render(input(NAME + " / " + NAME, "Amber", EQUIPPED, null))));
    }

    @Test
    void afkGreysTheWholeLineWithoutLosingText() {
        Input active = input("&8[Mons] " + OWNER + "&f" + NAME + "&7  12h", "&cBob", EQUIPPED, null);
        Input afk = new Input(active.line(), active.name(), active.decoration(), true, true);
        String rendered = TabNameRenderer.render(afk);

        assertEquals(S + "7[Mons] [Owner] " + CROWN + " Mythic &cBob  12h", rendered);
        assertNotEquals(active, afk);
    }

    /** Better Leveling with tabListNames=true leaves a name alone that already contains this text. */
    @Test
    void betterLevelingRecognizesItsOwnDecorations() {
        Component shown = shown("[Owner] ", colored("Amber", AMBER_IN_CHAT));
        assertTrue(text(live("[ATM10]", "Amber", EQUIPPED, shown)).contains(CROWN + " Mythic "));
        Input input = input(NAME, "Amber", EQUIPPED, shown);
        assertTrue(TabNameRenderer.render(new Input(NAME, input.name(), input.decoration(), true, true))
                .contains(CROWN + " Mythic "));
    }

    @Test
    void inputsAreEqualUntilSomethingVisibleChanges() {
        Component shown = shown("[Owner] ", colored("Amber", AMBER_IN_CHAT));
        Input first = input(NAME, "Amber", EQUIPPED, shown);

        assertEquals(first, input(NAME, "Amber", new NameCosmetics("Mythic", CROWN, GRADIENT), shown));
        assertNotEquals(first, input(NAME, "Amber", EQUIPPED, null));
        assertNotEquals(first, input(NAME, "Nicked", EQUIPPED, shown));
        assertNotEquals(first, input(NAME, "Amber", new NameCosmetics("Mythic", CROWN, List.of(0xFFFFFF)), shown));
    }
}
