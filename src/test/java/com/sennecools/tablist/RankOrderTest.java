package com.sennecools.tablist;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RankOrderTest {

    @ParameterizedTest
    @CsvSource({
            "owner, 0", "admin, 1", "moderator, 2", "mod, 2",
            "insanium, 3", "supremium, 4", "imperium, 5", "tertium, 6", "prudentium, 7", "inferium, 8",
            "insanium_essence, 3", "supremium_essence, 4", "imperium_essence, 5",
            "tertium_essence, 6", "prudentium_essence, 7", "inferium_essence, 8"
    })
    void knownRankIdsAndAliasesHaveAFixedTier(String rankId, int tier) {
        assertEquals(tier, RankOrder.tier(rankId, 0, false));
    }

    @ParameterizedTest
    @CsvSource({
            "owner, 2000, 0", "admin, 1000, 1", "moderator, 900, 2",
            "insanium_essence, 70, 3", "supremium_essence, 60, 4", "imperium_essence, 50, 5",
            "tertium_essence, 40, 6", "prudentium_essence, 30, 7", "inferium_essence, 20, 8",
            "vip, 50, 10", "member, 1, 10"
    })
    void liveServerRanksKeepTheirTierAtTheirRealPower(String rankId, int power, int tier) {
        assertEquals(tier, RankOrder.tier(rankId, power, false));
    }

    @Test
    void vipIsNotImperiumDespiteTheEqualPower() {
        assertEquals(5, RankOrder.tier("imperium_essence", 50, false));
        assertEquals(10, RankOrder.tier("vip", 50, false));
        assertEquals(9, RankOrder.tier("vip", 50, true));
    }

    @ParameterizedTest
    @CsvSource({"OWNER, 0", "Admin, 1", "Mod, 2", "Moderator, 2", "Insanium_Essence, 3", "INFERIUM, 8"})
    void rankIdsIgnoreCase(String rankId, int tier) {
        assertEquals(tier, RankOrder.tier(rankId, 0, false));
    }

    @ParameterizedTest
    @CsvSource({"owner, 0", "mod, 2", "insanium, 3", "inferium_essence, 8"})
    void aKnownRankWinsOverATitleAndAConflictingPower(String rankId, int tier) {
        assertEquals(tier, RankOrder.tier(rankId, 0, true));
        assertEquals(tier, RankOrder.tier(rankId, 100_000, false));
        assertEquals(tier, RankOrder.tier(rankId, -1, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"mythic", "Champion", "member", ""})
    void aCosmeticTitleLiftsAnOtherwiseDefaultPlayer(String rankId) {
        assertEquals(9, RankOrder.tier(rankId, 0, true));
        assertEquals(9, RankOrder.tier(rankId, 100_000, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"member", "default", "builder", "co-owner", "administrator_trial", ""})
    void otherRanksAreDefaultWhateverTheirPower(String rankId) {
        assertEquals(10, RankOrder.tier(rankId, 0, false));
        assertEquals(10, RankOrder.tier(rankId, 100_000, false));
    }

    @Test
    void aMissingRankIdIsDefaultOrCosmetic() {
        assertEquals(10, RankOrder.tier(null, 0, false));
        assertEquals(9, RankOrder.tier(null, 0, true));
    }

    @Test
    void sortsAMixedListIntoTheExactTierOrder() {
        List<Listed> expected = List.of(
                listed("zoe", "owner", false),
                listed("Yan", "admin", true),
                listed("Walt", "mod", false),
                listed("xena", "moderator", false),
                listed("Vic", "insanium_essence", false),
                listed("Uma", "supremium_essence", false),
                listed("Tom", "imperium_essence", true),
                listed("Sue", "tertium_essence", false),
                listed("Rob", "prudentium_essence", false),
                listed("Quinn", "inferium_essence", false),
                listed("bea", "champion", true),
                listed("Cas", "mythic", true),
                listed("Aaron", "member", false),
                listed("abel", null, false));

        for (int seed = 0; seed < 20; seed++) {
            List<Listed> players = new ArrayList<>(expected);
            Collections.shuffle(players, new Random(seed));
            players.sort((left, right) -> RankOrder.compare(left.tier(), left.name(), right.tier(), right.name()));
            assertEquals(expected, players);
        }
    }

    @Test
    void comparesTheTierBeforeTheName() {
        assertTrue(RankOrder.compare(0, "Zoe", 10, "Alex") < 0);
        assertTrue(RankOrder.compare(10, "Alex", 0, "Zoe") > 0);
        assertTrue(RankOrder.compare(2, "Zoe", 10, "Alex") < 0);
    }

    @Test
    void comparesNamesWithinATierIgnoringCase() {
        assertTrue(RankOrder.compare(3, "alex", 3, "Bob") < 0);
        assertTrue(RankOrder.compare(3, "Zoe", 3, "bob") > 0);
        assertEquals(0, RankOrder.compare(3, "ALEX", 3, "alex"));
    }

    private static Listed listed(String name, String rankId, boolean cosmetic) {
        return new Listed(name, RankOrder.tier(rankId, 0, cosmetic));
    }

    private record Listed(String name, int tier) {
    }
}
