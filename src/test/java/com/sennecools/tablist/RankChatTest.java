package com.sennecools.tablist;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class RankChatTest {

    private static final RankGradient OWNER = RankGradient.of("&c[Owner] &r", List.of("#F6A6D8", "#8F7CFF"));
    private static final Style RED = Style.EMPTY.withColor(ChatFormatting.RED);
    private static final Style NAME = Style.EMPTY.withColor(ChatFormatting.AQUA).withItalic(true).withInsertion("Senne");

    private record Run(String text, Style style) {
    }

    private static List<Run> runs(Component component) {
        List<Run> runs = new ArrayList<>();
        //? if >=26.4 {
        /*component.visitUnbounded((style, text) -> {*/
        //?} else {
        component.visit((style, text) -> {
        //?}
            if (!text.isEmpty()) runs.add(new Run(text, style));
            return Optional.empty();
        }, Style.EMPTY);
        return runs;
    }

    private static List<Run> gradientThen(Run... name) {
        List<Run> runs = new ArrayList<>(runs(OWNER.component()));
        runs.addAll(List.of(name));
        return runs;
    }

    private static MutableComponent literal(String text, Style style) {
        return Component.literal(text).setStyle(style);
    }

    /** The shape FTB Ranks builds: an empty root, one styled literal per format part, and the wrapped name. */
    private static MutableComponent ftbName(Component name) {
        return Component.literal("").append(literal("[Owner] ", RED)).append(Component.literal("").append(name));
    }

    @Test
    void unmappedRanksKeepTheSameComponent() {
        Component name = ftbName(Component.literal("Senne"));
        assertSame(name, RankChat.format(name, null, true));
        assertSame(name, RankChat.format(name, null, false));
    }

    @Test
    void ownedTeamLeavesOnlyTheUnstyledProfileName() {
        Component name = RankChat.format(ftbName(Component.literal("Senne")), OWNER, true);
        assertEquals("Senne", name.getString());
        assertEquals(List.of(new Run("Senne", Style.EMPTY)), runs(name));
    }

    @Test
    void ownedTeamKeepsANameWithoutLabel() {
        Component name = literal("Senne", NAME);
        assertSame(name, RankChat.format(name, OWNER, true));
    }

    @Test
    void otherTeamsGetTheGradientInsteadOfTheFtbPrefix() {
        Component name = RankChat.format(ftbName(Component.literal("Senne")), OWNER, false);
        assertEquals("[Owner] Senne", name.getString());
        assertEquals(gradientThen(new Run("Senne", Style.EMPTY)), runs(name));
    }

    @Test
    void otherTeamsGetTheGradientWhenNoPrefixWasAdded() {
        assertEquals(gradientThen(new Run("Senne", NAME)),
                runs(RankChat.format(literal("Senne", NAME), OWNER, false)));
    }

    @Test
    void nameStylesAndSuffixesSurvive() {
        Style gray = Style.EMPTY.withColor(ChatFormatting.GRAY);
        Component name = ftbName(literal("Senne", NAME)).append(literal(" [AFK]", gray));
        Run[] kept = {new Run("Senne", NAME), new Run(" [AFK]", gray)};
        assertEquals(List.of(kept), runs(RankChat.format(name, OWNER, true)));
        assertEquals(gradientThen(kept), runs(RankChat.format(name, OWNER, false)));
    }

    @Test
    void prefixSharingALiteralWithTheNameKeepsTheInheritedStyle() {
        Component name = literal("[Owner] Sen", RED).append(literal("ne", Style.EMPTY.withBold(true)));
        assertEquals(List.of(new Run("Sen", RED), new Run("ne", RED.withBold(true))),
                runs(RankChat.format(name, OWNER, true)));
    }

    @Test
    void prefixSplitAcrossSeveralStylesIsRemovedWhole() {
        Component name = Component.empty().append(literal("[", Style.EMPTY)).append(literal("Own", RED))
                .append(Component.literal("er").append(literal("] ", RED).append(literal("Senne", NAME))));
        assertEquals("Senne", RankChat.format(name, OWNER, true).getString());
    }

    @Test
    void formattingTwiceDoesNotDuplicateTheLabel() {
        Component once = RankChat.format(ftbName(Component.literal("Senne")), OWNER, false);
        assertEquals(runs(once), runs(RankChat.format(once, OWNER, false)));
        assertEquals("Senne", RankChat.format(once, OWNER, true).getString());
    }

    @Test
    void sourceComponentsAreNotModified() {
        MutableComponent name = ftbName(literal("Senne", NAME));
        List<Run> before = runs(name);
        RankChat.format(name, OWNER, true);
        RankChat.format(name, OWNER, false);
        assertEquals(before, runs(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[Owner]Senne", "[Owner]  Senne", " [Owner]\u00A0Senne", "[Owner] \u200BSenne"})
    void spacingAroundThePrefixMayDiffer(String name) {
        assertEquals("Senne", RankChat.format(Component.literal(name), OWNER, true).getString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"VIPer", "VIP_Senne", "VIP", "Senne VIP", "[VIP] Senne"})
    void labelsWithoutBracketsDoNotCutNames(String name) {
        RankGradient vip = RankGradient.of("&bVIP ", List.of("#FFAA00", "#FF5555"));
        assertEquals(name, RankChat.format(Component.literal(name), vip, true).getString());
    }
}
