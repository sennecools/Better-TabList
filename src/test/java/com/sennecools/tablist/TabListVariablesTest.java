package com.sennecools.tablist;

import com.sennecools.tablist.config.NameFormattingProvider;
import com.sennecools.tablist.config.TabListConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
//? if fabric {
import com.mojang.authlib.GameProfile;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stats;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.mockito.MockedStatic;
//?}
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TabListVariablesTest {

    private static final String S = "§";
    private static final String RED = hex("ff0000");
    private static final String GREEN = hex("00ff00");
    private static final String BLUE = hex("0000ff");

    /** Builds the legacy hex form: section sign + x, then every digit prefixed with a section sign. */
    private static String hex(String digits) {
        StringBuilder sb = new StringBuilder(S).append('x');
        for (char c : digits.toCharArray()) {
            sb.append(S).append(c);
        }
        return sb.toString();
    }

    // ---- convertColorCodes: legacy and hex codes ----

    @Test
    void convertsAmpersandColorAndFormatCodes() {
        assertEquals(S + "aHi", TabListVariables.convertColorCodes("&aHi"));
        assertEquals(S + "c" + S + "lBold" + S + "r plain", TabListVariables.convertColorCodes("&c&lBold&r plain"));
        assertEquals(S + "AHi", TabListVariables.convertColorCodes("&AHi"));
    }

    @Test
    void repeatedTextConvertsTheSameAndChangedTextConvertsAgain() {
        String template = "<gradient:#ff0000:#0000ff>&lAB</gradient>&r &8| &f%s &7TPS";
        String start = RED + S + "lA" + BLUE + S + "lB" + S + "r " + S + "8| " + S + "f";
        for (int round = 0; round < 3; round++) {
            for (int value = 0; value < 2_000; value++) {
                assertEquals(start + value + " " + S + "7TPS",
                        TabListVariables.convertColorCodes(template.formatted(value)));
            }
        }
        assertEquals(GREEN + "A", TabListVariables.convertColorCodes("<gradient:#00ff00:#0000ff>A</gradient>"));
        assertEquals(BLUE + "A", TabListVariables.convertColorCodes("<gradient:#0000ff:#00ff00>A</gradient>"));
    }

    @Test
    void repeatedPrefixesTrimTheSame() {
        for (int round = 0; round < 3; round++) {
            assertEquals(S + "c[Admin]", TabListVariables.trimPrefix(" " + S + "c[Admin] " + S + "r"));
            assertEquals(S + "a[Admin]", TabListVariables.trimPrefix(" " + S + "a[Admin] " + S + "r"));
        }
    }

    @Test
    void leavesUnknownCodesAndLoneAmpersandsAlone() {
        assertEquals("&z", TabListVariables.convertColorCodes("&z"));
        assertEquals("Tom & Jerry", TabListVariables.convertColorCodes("Tom & Jerry"));
        assertEquals("trailing &", TabListVariables.convertColorCodes("trailing &"));
        assertEquals("", TabListVariables.convertColorCodes(""));
    }

    @Test
    void expandsHexColorKeepingInputCase() {
        assertEquals(hex("FF5555") + "x", TabListVariables.convertColorCodes("&#FF5555x"));
        assertEquals(hex("ff5555") + "x", TabListVariables.convertColorCodes("&#ff5555x"));
    }

    @Test
    void doesNotTreatMalformedHexAsColor() {
        assertEquals("&#GG0000", TabListVariables.convertColorCodes("&#GG0000"));
        // Only five digits: no hex colour, and "&#" is not a legacy code either.
        assertEquals("&#FF555", TabListVariables.convertColorCodes("&#FF555"));
    }

    // ---- convertColorCodes: gradients ----

    @Test
    void gradientStartsOnFirstStopAndEndsOnLastStop() {
        assertEquals(RED + "a" + BLUE + "b",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>ab</gradient>"));
    }

    @Test
    void gradientInterpolatesLinearlyBetweenTwoStops() {
        // Middle of #000000 -> #646464 (100 per channel) is 50 = 0x32.
        assertEquals(hex("000000") + "a" + hex("323232") + "b" + hex("646464") + "c",
                TabListVariables.convertColorCodes("<gradient:#000000:#646464>abc</gradient>"));
    }

    @Test
    void threeStopGradientHitsTheMiddleStopOnTheMiddleCharacter() {
        assertEquals(RED + "a" + GREEN + "b" + BLUE + "c",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#00FF00:#0000FF>abc</gradient>"));
    }

    @Test
    void threeStopGradientInterpolatesWithinEachSegment() {
        // Five characters over two segments: positions 1 and 3 are the segment midpoints.
        String result = TabListVariables.convertColorCodes("<gradient:#000000:#646464:#000000>abcde</gradient>");
        assertEquals(hex("000000") + "a" + hex("323232") + "b" + hex("646464") + "c"
                + hex("323232") + "d" + hex("000000") + "e", result);
    }

    @Test
    void singleCharacterGradientUsesFirstStop() {
        assertEquals(RED + "a", TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>a</gradient>"));
    }

    @Test
    void emptyGradientBodyProducesNothing() {
        assertEquals("", TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF></gradient>"));
    }

    @Test
    void spacesInsideGradientCountAsCharacters() {
        // "a b" is three characters, so the space takes the midpoint colour.
        assertEquals(hex("000000") + "a" + hex("323232") + " " + hex("646464") + "b",
                TabListVariables.convertColorCodes("<gradient:#000000:#646464>a b</gradient>"));
    }

    @Test
    void formatModifierInsideGradientIsRepeatedAfterEveryColor() {
        // A colour code resets modifiers on the client, so bold has to follow each hex code.
        assertEquals(RED + S + "la" + BLUE + S + "lb",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>&lab</gradient>"));
    }

    @Test
    void formatModifierInsideGradientOnlyAppliesFromWhereItAppears() {
        assertEquals(RED + "a" + BLUE + S + "lb",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>a&lb</gradient>"));
    }

    @Test
    void colorCodeInsideGradientIsDroppedAndClearsModifiers() {
        // The gradient owns the colour: "&c" is not emitted and is not counted as a character,
        // but like any colour code it ends the bold that was active before it.
        assertEquals(RED + S + "la" + BLUE + "b",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>&la&cb</gradient>"));
    }

    @Test
    void tabStyleGradientMatchesMiniMessageStyle() {
        String mini = TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>abc</gradient>");
        String tab = TabListVariables.convertColorCodes("<#FF0000>abc</#0000FF>");
        assertEquals(mini, tab);
        assertEquals(RED + "a" + hex("800080") + "b" + BLUE + "c", tab);
    }

    @Test
    void textAroundGradientIsPreservedAndStillConverted() {
        assertEquals(S + "7x" + RED + "a" + BLUE + "b" + S + "ry",
                TabListVariables.convertColorCodes("&7x<gradient:#FF0000:#0000FF>ab</gradient>&ry"));
    }

    @Test
    void twoGradientsOnOneLineAreIndependent() {
        assertEquals(RED + "a" + BLUE + "b-" + GREEN + "c" + RED + "d",
                TabListVariables.convertColorCodes(
                        "<gradient:#FF0000:#0000FF>ab</gradient>-<gradient:#00FF00:#FF0000>cd</gradient>"));
    }

    @Test
    void gradientWithSingleStopOrMissingCloseTagIsLeftAsText() {
        assertEquals("<gradient:#FF0000>ab</gradient>",
                TabListVariables.convertColorCodes("<gradient:#FF0000>ab</gradient>"));
        assertEquals("<gradient:#FF0000:#0000FF>ab",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>ab"));
    }

    @Test
    void hexColorInsideGradientIsDroppedAndKeepsModifiers() {
        // The gradient owns the colour, so "&#RRGGBB" is neither emitted nor counted as characters.
        assertEquals(RED + "a" + BLUE + "b",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>&#00FF00ab</gradient>"));
        // Like a hex colour in parseColoredText, it does not end the bold that was active before it.
        assertEquals(RED + S + "la" + BLUE + S + "lb",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>&la&#00ff00b</gradient>"));
        assertEquals(RED + "a" + BLUE + "b", TabListVariables.convertColorCodes("<#FF0000>a&#00FF00b</#0000FF>"));
        // Five digits is not a hex code and stays visible.
        assertEquals("&#00FF0", TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>&#00FF0</gradient>")
                .replaceAll(S + ".", ""));
    }

    @Test
    void multiStopGradientAcceptsMoreThanThreeStops() {
        assertEquals(RED + "a" + GREEN + "b" + BLUE + "c" + hex("ffffff") + "d",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#00FF00:#0000FF:#FFFFFF>abcd</gradient>"));
    }

    @Test
    void gradientsSpanLineBreaks() {
        assertEquals(RED + "a" + GREEN + "\n" + BLUE + "b",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#00FF00:#0000FF>a\nb</gradient>"));
        assertEquals(RED + "a" + hex("800080") + "\n" + BLUE + "b",
                TabListVariables.convertColorCodes("<#FF0000>a\nb</#0000FF>"));
    }

    @Test
    void unclosedGradientDoesNotSwallowTheNextOne() {
        assertEquals("<gradient:#FF0000:#0000FF>x\n" + RED + "a" + BLUE + "b",
                TabListVariables.convertColorCodes(
                        "<gradient:#FF0000:#0000FF>x\n<gradient:#FF0000:#0000FF>ab</gradient>"));
    }

    @Test
    void gradientKeepsSurrogatePairsTogether() {
        String star = new String(Character.toChars(0x1F31F));
        assertEquals(RED + star + BLUE + "b",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>" + star + "b</gradient>"));
    }

    @Test
    void longGradientBodiesDoNotOverflowTheStack() {
        String body = "a".repeat(20_000);
        for (String text : List.of("<gradient:#FF0000:#00FF00:#0000FF>" + body + "</gradient>",
                "<#FF0000>" + body + "</#0000FF>")) {
            String result = assertDoesNotThrow(() -> TabListVariables.convertColorCodes(text));
            assertEquals(body, result.replaceAll(S + ".", ""));
        }
    }

    // ---- convertColorCodes: standalone <#RRGGBB> ----

    @Test
    void standaloneHexTagEqualsAmpersandHex() {
        assertEquals(hex("FF5555") + "x", TabListVariables.convertColorCodes("<#FF5555>x"));
        assertEquals(TabListVariables.convertColorCodes("&la&#ff5555b&rc"),
                TabListVariables.convertColorCodes("&la<#ff5555>b&rc"));
    }

    @Test
    void malformedOrUnmatchedHexTagsStayText() {
        for (String text : List.of("<#GG0000>x", "<#FF555>x", "<#FF55555>x", "<#FF5555x", "x</#FF5555>")) {
            assertEquals(text, TabListVariables.convertColorCodes(text));
        }
    }

    @Test
    void standaloneHexTagBeforeTabGradientKeepsItsOwnColor() {
        assertEquals(hex("00FF00") + "x " + RED + "a" + BLUE + "b",
                TabListVariables.convertColorCodes("<#00FF00>x <#FF0000>ab</#0000FF>"));
    }

    @Test
    void standaloneHexTagCombinesWithMiniMessageGradient() {
        assertEquals(hex("00FF00") + "x" + RED + "a" + BLUE + "b" + hex("00FF00") + "y",
                TabListVariables.convertColorCodes(
                        "<#00FF00>x<gradient:#FF0000:#0000FF>ab</gradient><#00FF00>y"));
    }

    @Test
    void hexTagInsideGradientIsDroppedLikeAmpersandHex() {
        assertEquals(RED + "a" + BLUE + "b",
                TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>a<#00FF00>b</gradient>"));
    }

    // ---- network placeholders ----

    @Test
    void networkPlaceholdersUseLocalAndRemoteCounts() {
        assertEquals("12 online, 5 elsewhere, 12", TabListVariables.replaceNetworkPlaceholders(
                "{network_online} online, {remote_players} elsewhere, {network_online}", 7, 5));
        assertEquals("7/0", TabListVariables.replaceNetworkPlaceholders("{network_online}/{remote_players}", 7, 0));
        assertEquals("{network} #PLAYERCOUNT",
                TabListVariables.replaceNetworkPlaceholders("{network} #PLAYERCOUNT", 7, 5));
    }

    @Test
    void remotePlayerCountComesFromTheUpdaterAndIsZeroWithoutOne() {
        TabListUpdater previous = TabListUpdater.INSTANCE;
        try {
            TabListUpdater.INSTANCE = null;
            assertEquals(0, TabListVariables.remotePlayerCount());

            TabListUpdater updater = mock(TabListUpdater.class);
            when(updater.remoteCount()).thenReturn(5);
            TabListUpdater.INSTANCE = updater;
            assertEquals(5, TabListVariables.remotePlayerCount());
        } finally {
            TabListUpdater.INSTANCE = previous;
        }
    }

    // ---- rank prefix and playtime ----

    @Test
    void prefixIsTrimmedAroundColorCodes() {
        assertEquals(hex("FF5555") + "[Admin]",
                TabListVariables.trimPrefix(TabListVariables.convertColorCodes("&#FF5555[Admin] ")));
        assertEquals(S + "c[Admin]", TabListVariables.trimPrefix(S + "c[Admin] " + S + "r "));
        assertEquals(S + "c" + S + "l[The Admin]", TabListVariables.trimPrefix(" " + S + "c " + S + "l [The Admin]"));
        assertEquals(RED + "a" + BLUE + "b", TabListVariables.trimPrefix(
                TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>ab</gradient> &f")));
    }

    @Test
    void prefixWithoutVisibleTextIsEmpty() {
        for (String prefix : List.of("", "  ", S + "c" + S + "l", S + "c " + S + "r")) {
            assertEquals("", TabListVariables.trimPrefix(prefix));
        }
    }

    @Test
    void rankPrefixOnlyAddsASpaceWhenThereIsARank() {
        assertEquals(S + "c[Admin] ", TabListVariables.withTrailingSpace(S + "c[Admin]"));
        assertEquals("", TabListVariables.withTrailingSpace(""));
    }

    @Test
    void peerPrefixIsEmptyWithoutARankProvider() {
        NameFormattingProvider previous = TabListConfig.nameFormattingProvider;
        try {
            TabListConfig.nameFormattingProvider = NameFormattingProvider.NONE;
            assertEquals("", TabListVariables.peerPrefix(null));
        } finally {
            TabListConfig.nameFormattingProvider = previous;
        }
    }

    @Test
    void playtimeLabelAlwaysShowsHours() {
        assertEquals("  0h", TabListVariables.playtimeLabel(0));
        assertEquals("  12h", TabListVariables.playtimeLabel(12));
    }

    // ---- parseColoredText ----

    @Test
    void nullAndEmptyTextGiveAnEmptyComponent() {
        assertEquals("", TabListVariables.parseColoredText(null).getString());
        assertTrue(TabListVariables.parseColoredText(null).getSiblings().isEmpty());
        assertEquals("", TabListVariables.parseColoredText("").getString());
        assertTrue(TabListVariables.parseColoredText("").getSiblings().isEmpty());
    }

    @Test
    void plainTextBecomesOneUnstyledSibling() {
        List<Component> parts = TabListVariables.parseColoredText("Hello").getSiblings();
        assertEquals(1, parts.size());
        assertEquals("Hello", parts.get(0).getString());
        assertTrue(parts.get(0).getStyle().isEmpty());
    }

    @Test
    void legacyColorCodeStylesTheFollowingTextAndIsRemovedFromIt() {
        Component component = TabListVariables.parseColoredText(S + "cHi");
        List<Component> parts = component.getSiblings();
        assertEquals("Hi", component.getString());
        assertEquals(1, parts.size());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.RED), parts.get(0).getStyle().getColor());
    }

    @Test
    void legacyCodesAreCaseInsensitive() {
        Component component = TabListVariables.parseColoredText(S + "CHi" + S + "LBold");
        List<Component> parts = component.getSiblings();
        assertEquals("HiBold", component.getString());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.RED), parts.get(0).getStyle().getColor());
        assertTrue(parts.get(1).getStyle().isBold());
    }

    @Test
    void hexSequenceBecomesRgbColor() {
        Component component = TabListVariables.parseColoredText(hex("FF5555") + "A");
        List<Component> parts = component.getSiblings();
        assertEquals("A", component.getString());
        assertEquals(1, parts.size());
        assertEquals(TextColor.fromRgb(0xFF5555), parts.get(0).getStyle().getColor());
    }

    @Test
    void textIsSplitIntoOneSiblingPerStyleRun() {
        Component component = TabListVariables.parseColoredText("a" + S + "cb" + S + "9c");
        List<Component> parts = component.getSiblings();
        assertEquals("abc", component.getString());
        assertEquals(3, parts.size());
        assertNull(parts.get(0).getStyle().getColor());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.RED), parts.get(1).getStyle().getColor());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.BLUE), parts.get(2).getStyle().getColor());
    }

    @Test
    void modifiersStack() {
        Style style = TabListVariables.parseColoredText(S + "l" + S + "o" + S + "n" + S + "m" + S + "kA")
                .getSiblings().get(0).getStyle();
        assertTrue(style.isBold());
        assertTrue(style.isItalic());
        assertTrue(style.isUnderlined());
        assertTrue(style.isStrikethrough());
        assertTrue(style.isObfuscated());
        assertNull(style.getColor());
    }

    @Test
    void namedColorResetsModifiersLikeVanillaLegacyCodes() {
        List<Component> parts = TabListVariables.parseColoredText(S + "lA" + S + "cB").getSiblings();
        assertEquals(2, parts.size());
        assertTrue(parts.get(0).getStyle().isBold());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.RED), parts.get(1).getStyle().getColor());
        assertFalse(parts.get(1).getStyle().isBold());
    }

    @Test
    void hexColorKeepsActiveModifiers() {
        // Current behaviour differs from named colours: a hex colour does not clear bold.
        // Gradient output relies on the modifier following the hex code, which works either way.
        List<Component> parts = TabListVariables.parseColoredText(S + "lA" + hex("0000ff") + "B").getSiblings();
        assertEquals(2, parts.size());
        assertEquals(TextColor.fromRgb(0x0000FF), parts.get(1).getStyle().getColor());
        assertTrue(parts.get(1).getStyle().isBold());
    }

    @Test
    void resetClearsColorAndModifiers() {
        List<Component> parts = TabListVariables.parseColoredText(S + "c" + S + "lA" + S + "rB").getSiblings();
        assertEquals(2, parts.size());
        assertTrue(parts.get(0).getStyle().isBold());
        assertEquals("B", parts.get(1).getString());
        assertTrue(parts.get(1).getStyle().isEmpty());
    }

    @Test
    void codesWithoutTextProduceNoSiblings() {
        Component component = TabListVariables.parseColoredText(S + "c" + S + "l");
        assertEquals("", component.getString());
        assertTrue(component.getSiblings().isEmpty());
    }

    @Test
    void unknownCodeAndTrailingSectionSignAreKeptAsText() {
        assertEquals(S + "zHi", TabListVariables.parseColoredText(S + "zHi").getString());
        assertEquals("Hi" + S, TabListVariables.parseColoredText("Hi" + S).getString());
    }

    @Test
    void truncatedOrInvalidHexSequenceDoesNotThrowAndKeepsFollowingText() {
        // Too short to be a hex colour: "§x" is not a code, so it stays as text like any unknown code,
        // and the "§F" after it is still read as an ordinary (white) colour code.
        Component truncated = assertDoesNotThrow(() -> TabListVariables.parseColoredText(S + "x" + S + "FHi"));
        assertEquals(S + "xHi", truncated.getString());
        List<Component> truncatedParts = truncated.getSiblings();
        assertEquals(2, truncatedParts.size());
        assertNull(truncatedParts.get(0).getStyle().getColor());
        assertEquals("Hi", truncatedParts.get(1).getString());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.WHITE), truncatedParts.get(1).getStyle().getColor());

        // 14 characters long but with a non-hex digit: not a colour, the text after it must survive.
        Component invalid = assertDoesNotThrow(() -> TabListVariables.parseColoredText(hex("FF55ZZ") + "Hi"));
        assertTrue(invalid.getString().endsWith("Hi"));
        assertTrue(invalid.getSiblings().stream()
                .noneMatch(part -> TextColor.fromRgb(0xFF5555).equals(part.getStyle().getColor())));
    }

    // ---- both stages together ----

    @Test
    void gradientRoundTripsIntoPerCharacterRgbComponents() {
        Component component = TabListVariables.parseColoredText(
                TabListVariables.convertColorCodes("<gradient:#FF0000:#0000FF>&lab</gradient>"));
        List<Component> parts = component.getSiblings();
        assertEquals("ab", component.getString());
        assertEquals(2, parts.size());
        assertEquals(TextColor.fromRgb(0xFF0000), parts.get(0).getStyle().getColor());
        assertEquals(TextColor.fromRgb(0x0000FF), parts.get(1).getStyle().getColor());
        assertTrue(parts.get(0).getStyle().isBold());
        assertTrue(parts.get(1).getStyle().isBold());
    }

    @Test
    void ampersandHexRoundTripsIntoRgbComponent() {
        Component component = TabListVariables.parseColoredText(
                TabListVariables.convertColorCodes("&#12aBcD&oText&r!"));
        List<Component> parts = component.getSiblings();
        assertEquals("Text!", component.getString());
        assertEquals(TextColor.fromRgb(0x12ABCD), parts.get(0).getStyle().getColor());
        assertTrue(parts.get(0).getStyle().isItalic());
        assertTrue(parts.get(1).getStyle().isEmpty());
    }

    @Test
    void standaloneHexTagRoundTripsIntoRgbComponent() {
        Component component = TabListVariables.parseColoredText(TabListVariables.convertColorCodes(
                TabListVariables.composeDisplayNameTemplate("&l<#12aBcD>{display_name}&r!", "Alex")));
        List<Component> parts = component.getSiblings();
        assertEquals("Alex!", component.getString());
        assertEquals(TextColor.fromRgb(0x12ABCD), parts.get(0).getStyle().getColor());
        assertTrue(parts.get(0).getStyle().isBold());
        assertTrue(parts.get(1).getStyle().isEmpty());
    }

    @Test
    void multiStopGradientRoundTripsIntoRgbComponents() {
        Component component = TabListVariables.parseColoredText(
                TabListVariables.convertColorCodes("<gradient:#FF0000:#00FF00:#0000FF>abc</gradient>"));
        assertEquals("abc", component.getString());
        assertEquals(List.of(TextColor.fromRgb(0xFF0000), TextColor.fromRgb(0x00FF00), TextColor.fromRgb(0x0000FF)),
                component.getSiblings().stream().map(part -> part.getStyle().getColor()).toList());
    }

    // ---- display-name template composition ----

    @Test
    void configuredFormatIsUsedWithoutFtbName() {
        assertEquals("{level} {name} #AFK", TabListVariables.composeDisplayNameTemplate("{level} {name} #AFK", null));
        assertEquals("{name}", TabListVariables.composeDisplayNameTemplate(null, null));
    }

    @Test
    void ftbNameReplacesFormatWithoutDisplayNamePlaceholder() {
        assertEquals("&6Admin Alex", TabListVariables.composeDisplayNameTemplate("{level} {name}", "&6Admin Alex"));
    }

    @Test
    void displayNameWrapsFtbName() {
        assertEquals("&b[{level}] &6Admin Alex&r {badge}",
                TabListVariables.composeDisplayNameTemplate("&b[{level}] {display_name}&r {badge}", "&6Admin Alex"));
    }

    @Test
    void displayNameFallsBackToPlainNameWithoutFtbName() {
        assertEquals("{star} {name} #AFK", TabListVariables.composeDisplayNameTemplate("{star} {display_name} #AFK", null));
    }

    // ---- names of local players ----

    //? if fabric {
    @Nested
    class LocalPlayers {

        private static final String CROWN = "\u265B";

        private final UUID id = new UUID(0, 1);
        private final String previousFormat = TabListConfig.displayNameFormat;
        private final boolean previousShowCosmetics = TabListConfig.showCosmetics;
        private final boolean previousAfk = TabListConfig.afkEnabled;
        private final NameFormattingProvider previousProvider = TabListConfig.nameFormattingProvider;
        private final TabListUpdater previousUpdater = TabListUpdater.INSTANCE;

        private MockedStatic<BetterLevelingIntegration> leveling;
        private MockedStatic<FTBEssentialsIntegration> essentials;
        private ServerPlayer player;

        @BeforeAll
        static void bootstrapMinecraft() {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
        }

        @BeforeEach
        void join() {
            TabListConfig.displayNameFormat = "&8[ATM10] {rank_prefix}&f{name}&7{playtime}";
            TabListConfig.showCosmetics = true;
            TabListConfig.afkEnabled = false;
            TabListConfig.nameFormattingProvider = NameFormattingProvider.NONE;
            TabListUpdater.INSTANCE = null;

            MinecraftServer server = mock(MinecraftServer.class);
            PlayerList players = mock(PlayerList.class);
            when(server.getPlayerList()).thenReturn(players);
            ServerStatsCounter stats = mock(ServerStatsCounter.class);
            when(stats.getValue(Stats.CUSTOM.get(Stats.PLAY_TIME))).thenReturn(12 * 72_000);
            player = mock(ServerPlayer.class);
            when(player.getUUID()).thenReturn(id);
            when(player.getGameProfile()).thenReturn(new GameProfile(id, "Alex"));
            when(player.getStats()).thenReturn(stats);
            //? if >=1.21.9 {
            /*ServerLevel level = mock(ServerLevel.class);
            when(level.getServer()).thenReturn(server);
            when(player.level()).thenReturn(level);*/
            //?} else {
            when(player.getServer()).thenReturn(server);
            //?}

            leveling = mockStatic(BetterLevelingIntegration.class);
            essentials = mockStatic(FTBEssentialsIntegration.class);
            equip(NameCosmetics.EMPTY);
            nickname("");
        }

        @AfterEach
        void restoreSharedState() {
            leveling.close();
            essentials.close();
            TabListConfig.displayNameFormat = previousFormat;
            TabListConfig.showCosmetics = previousShowCosmetics;
            TabListConfig.afkEnabled = previousAfk;
            TabListConfig.nameFormattingProvider = previousProvider;
            TabListUpdater.INSTANCE = previousUpdater;
        }

        private void equip(NameCosmetics cosmetics) {
            leveling.when(() -> BetterLevelingIntegration.cosmetics(id)).thenReturn(cosmetics);
        }

        private void nickname(String nick) {
            essentials.when(() -> FTBEssentialsIntegration.nickname(player)).thenReturn(nick);
        }

        private String shownText() {
            return TabListVariables.parseColoredText(TabListVariables.resolveDisplayName(player)).getString();
        }

        @Test
        void plainPlayerKeepsTheConfiguredLine() {
            assertEquals(S + "8[ATM10] " + S + "fAlex" + S + "7  12h", TabListVariables.resolveDisplayName(player));
            assertNull(TabListVariables.peerName(player));
            verify(player, never()).getDisplayName();
        }

        @Test
        void liveFormatShowsBadgeTitleAndNickname() {
            equip(new NameCosmetics("Mythic", CROWN, List.of(0xFF0000, 0x0000FF)));
            nickname("Al");

            assertEquals("[ATM10] " + CROWN + " Mythic Al  12h", shownText());
            assertTrue(TabListVariables.resolveDisplayName(player)
                    .contains(RED + "A" + BLUE + "l"));
        }

        @Test
        void colorsComeFromTheDisplayName() {
            equip(new NameCosmetics("Ab", "", List.of()));
            when(player.getDisplayName()).thenReturn(TabListVariables.parseColoredText(RED + "A" + BLUE + "b" + S + "r Alex"));

            assertTrue(TabListVariables.resolveDisplayName(player).contains(RED + "A" + BLUE + "b" + S + "r "));
        }

        @Test
        void displayNameThatAsksForTheTabNameDoesNotRecurse() {
            equip(new NameCosmetics("Ab", "", List.of()));
            when(player.getDisplayName()).thenAnswer(call -> {
                assertEquals("[ATM10] Ab Alex  12h", shownText());
                return TabListVariables.parseColoredText(RED + "Ab" + S + "r Alex");
            });

            assertTrue(TabListVariables.resolveDisplayName(player).contains(RED + "A" + RED + "b" + S + "r "));
            assertTrue(TabListVariables.resolveDisplayName(player).contains(RED + "A" + RED + "b" + S + "r "));
            verify(player, times(2)).getDisplayName();
        }

        @Test
        void placeholdersInANicknameOrTitleStayText() {
            equip(new NameCosmetics("{level} #TPS", "", List.of()));
            nickname("&c{name}#PLAYERNAME#N");

            assertEquals("[ATM10] {level} #TPS &c{name}#PLAYERNAME#N  12h", shownText());
        }

        @Test
        void explicitPlaceholdersReplaceTheAutomaticPlacement() {
            equip(new NameCosmetics("Mythic", CROWN, List.of()));
            TabListConfig.displayNameFormat = "{name} &b{title}";
            assertEquals(S + "bMythic", TabListVariables.resolveDisplayName(player).substring("Alex ".length()));

            TabListConfig.displayNameFormat = "{badge}|{title}|{name}";
            assertEquals(CROWN + "|Mythic|Alex", shownText());
        }

        @Test
        void showCosmeticsOffKeepsNicknamesAndExplicitPlaceholders() {
            TabListConfig.showCosmetics = false;
            equip(new NameCosmetics("Mythic", CROWN, List.of(0xFF0000, 0x0000FF)));
            nickname("Al");

            assertEquals(S + "8[ATM10] " + S + "fAl" + S + "7  12h", TabListVariables.resolveDisplayName(player));
            assertEquals("Al", TabListVariables.peerName(player));
            TabListConfig.displayNameFormat = "{title} {name}";
            assertEquals("Mythic Al", shownText());
        }

        @Test
        void peerNameHasNoServerRankOrPlaytime() {
            equip(new NameCosmetics("Mythic", CROWN, List.of(0xFF0000, 0x0000FF)));
            TabListConfig.displayNameFormat = "{title} {name}";

            assertEquals(CROWN + " Mythic Alex",
                    TabListVariables.parseColoredText(TabListVariables.peerName(player)).getString());
        }

        @Test
        void afkPlayerIsGreyInOwnTabOnly() {
            equip(new NameCosmetics("Mythic", CROWN, List.of(0xFF0000, 0x0000FF)));
            TabListConfig.afkEnabled = true;
            TabListUpdater updater = mock(TabListUpdater.class);
            when(updater.isPlayerAFK(player)).thenReturn(true);
            TabListUpdater.INSTANCE = updater;

            assertEquals(S + "7[ATM10] " + CROWN + " Mythic Alex  12h", TabListVariables.resolveDisplayName(player));
            assertTrue(TabListVariables.peerName(player).contains(RED + "A"));
        }

        @Test
        void inputOnlyChangesWithTheName() {
            equip(new NameCosmetics("Mythic", CROWN, List.of(0xFF0000)));
            TabNameRenderer.Input before = TabListVariables.nameInput(player);

            assertEquals(before, TabListVariables.nameInput(player));
            nickname("Al");
            assertNotEquals(before, TabListVariables.nameInput(player));
        }

        @Test
        void headerNameStaysTheProfileName() {
            equip(new NameCosmetics("Mythic", CROWN, List.of(0xFF0000)));
            nickname("Al");
            assertEquals("Hi Alex Alex", TabListVariables.tablistChars("Hi {name} #PLAYERNAME", player));
        }
    }
    //?}
}
