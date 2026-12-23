package com.sennecools.tablist;

import com.sennecools.tablist.config.NameFormattingProvider;
import com.sennecools.tablist.config.TabListConfig;
import dev.ftb.mods.ftbranks.api.FTBRanksAPI;
import dev.ftb.mods.ftbranks.api.PermissionValue;
import dev.ftb.mods.ftbranks.api.Rank;
import dev.ftb.mods.ftbranks.api.RankManager;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

class RankResolutionTest {

    private static final String S = "\u00A7";
    private static final String NODE = "ftbranks.name_format";
    private static final String INFERIUM = "&a[Inferium] &f{name}";
    private static final String INFERIUM_TEMPLATE = "<gradient:#FF0000:#0000FF>[Inferium]</gradient> &f";
    private static final List<String> STOPS = List.of("#FF0000", "#0000FF");
    private static final LuckPermsIntegration.PlayerMetaData ADMIN =
            new LuckPermsIntegration.PlayerMetaData("&c[Admin] ", "", "Admin");

    /** Null because NeoForge cannot bootstrap Minecraft in unit tests; the player is only handed to the mocked API. */
    private final ServerPlayer player = null;
    private final FTBRanksIntegration ftbRanks = FTBRanksIntegration.load(getClass().getClassLoader());

    private Map<String, List<String>> previousGradients;
    private NameFormattingProvider previousProvider;

    @BeforeEach
    void rememberConfig() {
        previousGradients = TabListConfig.rankGradients;
        previousProvider = TabListConfig.nameFormattingProvider;
    }

    @AfterEach
    void restoreConfig() {
        TabListConfig.rankGradients = previousGradients;
        TabListConfig.nameFormattingProvider = previousProvider;
    }

    @Test
    void ftbRankIdSelectsTheGradientForTheLocalTabName() {
        TabListConfig.rankGradients = Map.of("inferium_essence", STOPS);
        try (var api = ranks(INFERIUM, rank("inferium_essence", INFERIUM))) {
            assertEquals(INFERIUM_TEMPLATE + "{name}", TabListVariables.ftbNameTemplate(ftbRanks, player));
        }
    }

    @Test
    void theRankThatSetsTheFormatWinsOverAStrongerRankWithoutOne() {
        TabListConfig.rankGradients = Map.of("inferium_essence", STOPS, "builder", List.of("#00FF00", "#FFFFFF"));
        try (var api = ranks(INFERIUM, rank("builder", null), rank("inferium_essence", INFERIUM))) {
            assertEquals(INFERIUM_TEMPLATE, ftbPrefix().gradient().template());
        }
    }

    @Test
    void peersReceiveTheRenderedGradient() {
        TabListConfig.rankGradients = Map.of("vip", STOPS);
        try (var api = ranks("&bVIP {name}", rank("VIP", "&bVIP {name}"))) {
            TabListVariables.RankPrefix prefix = ftbPrefix();
            String rendered = hex("ff0000") + "V" + hex("800080") + "I" + hex("0000ff") + "P";
            assertEquals(rendered, prefix.text());
            assertEquals(rendered + " " + S + "f", prefix.placeholder());
            assertEquals("VIP ", prefix.gradient().visiblePrefix());
        }
    }

    @Test
    void ranksWithoutAMappingKeepTheirOwnColors() {
        TabListConfig.rankGradients = Map.of("supremium_essence", STOPS);
        try (var api = ranks(INFERIUM, rank("inferium_essence", INFERIUM))) {
            assertPlainInferium();
        }
    }

    @Test
    void aFormatThatNoActiveRankSetsKeepsItsOwnColors() {
        TabListConfig.rankGradients = Map.of("vip", STOPS);
        try (var api = ranks(INFERIUM, rank("vip", "&bVIP {name}"))) {
            assertPlainInferium();
        }
    }

    @Test
    void ranksAreNotSearchedWithoutConfiguredGradients() {
        TabListConfig.rankGradients = Map.of();
        try (var api = ranks(INFERIUM, rank("inferium_essence", INFERIUM))) {
            assertPlainInferium();
            api.verify(FTBRanksAPI::manager, never());
        }
    }

    @Test
    void luckPermsGroupSelectsTheGradientForALuckPermsPrefix() {
        TabListConfig.rankGradients = Map.of("admin", STOPS);
        TabListVariables.RankPrefix prefix = TabListVariables.rankPrefix(null, player, () -> ADMIN);
        assertEquals("<gradient:#FF0000:#0000FF>[Admin]</gradient> &f", prefix.gradient().template());
    }

    @Test
    void luckPermsGroupNeverRecolorsAnFtbPrefix() {
        TabListConfig.rankGradients = Map.of("admin", STOPS);
        try (var api = ranks(INFERIUM, rank("inferium_essence", INFERIUM))) {
            TabListVariables.RankPrefix prefix = TabListVariables.rankPrefix(ftbRanks, player, () -> ADMIN);
            assertNull(prefix.gradient());
            assertEquals(S + "a[Inferium]", prefix.text());
        }
    }

    @Test
    void aMappedRankWithoutAVisiblePrefixStaysEmpty() {
        TabListConfig.rankGradients = Map.of("member", STOPS);
        TabListVariables.RankPrefix prefix = TabListVariables.rankPrefix(null, player,
                () -> new LuckPermsIntegration.PlayerMetaData("&7 ", "", "member"));
        assertNull(prefix.gradient());
        assertEquals("", prefix.text());
        assertEquals("", prefix.placeholder());
    }

    @Test
    void noProviderMeansNoGradient() {
        TabListConfig.rankGradients = Map.of("admin", STOPS);
        TabListConfig.nameFormattingProvider = NameFormattingProvider.NONE;
        assertNull(TabListVariables.rankGradient(player));
        assertEquals("", TabListVariables.peerPrefix(player));
    }

    @Test
    void aNamedFtbRankDecidesTheTierWithoutAskingLuckPerms() {
        try (var api = ranks(INFERIUM, rank("builder", null), rank("inferium_essence", INFERIUM))) {
            assertEquals(8, TabListVariables.rankTier(ftbRanks, player, () -> fail("LuckPerms must not be asked")));
        }
    }

    @Test
    void vipNeverTakesTheTierOfTheEssenceRankWithTheSamePower() {
        Rank member = poweredRank("member", 1);
        Rank vip = poweredRank("vip", 50);
        Rank inferium = poweredRank("inferium_essence", 20);
        Rank imperium = poweredRank("imperium_essence", 50);
        try (var api = ranks(null, vip, member)) {
            assertEquals(10, TabListVariables.rankTier(ftbRanks, player, () -> 10));
        }
        try (var api = ranks(null, vip, inferium, member)) {
            assertEquals(8, TabListVariables.rankTier(ftbRanks, player, () -> 10));
        }
        try (var api = ranks(null, vip, imperium, member)) {
            assertEquals(5, TabListVariables.rankTier(ftbRanks, player, () -> 10));
        }
    }

    @Test
    void anFtbStaffRankWinsOverATitleThatSetsTheNameFormat() {
        String title = "&d[Champion] &f{name}";
        try (var api = ranks(title, rank("champion", title), rank("owner", null))) {
            assertEquals(0, TabListVariables.rankTier(ftbRanks, player, () -> 10));
        }
    }

    @Test
    void luckPermsDecidesTheTierWhenFtbHasNoNamedRank() {
        try (var api = ranks(null, rank("member", null))) {
            assertEquals(1, TabListVariables.rankTier(ftbRanks, player, () -> 1));
            assertEquals(10, TabListVariables.rankTier(ftbRanks, player, () -> 10));
        }
        try (var api = ranks(null)) {
            assertEquals(4, TabListVariables.rankTier(ftbRanks, player, () -> 4));
        }
    }

    @Test
    void luckPermsDecidesTheTierWhenFtbIsAbsentOrFails() {
        assertEquals(2, TabListVariables.rankTier(null, player, () -> 2));
        try (var api = mockStatic(FTBRanksAPI.class)) {
            api.when(() -> FTBRanksAPI.getPermissionValue(player, NODE)).thenThrow(new IllegalStateException("not ready"));
            api.when(FTBRanksAPI::manager).thenThrow(new IllegalStateException("not ready"));
            assertEquals(2, TabListVariables.rankTier(ftbRanks, player, () -> 2));
        }
    }

    private void assertPlainInferium() {
        TabListVariables.RankPrefix prefix = ftbPrefix();
        assertNull(prefix.gradient());
        assertEquals(S + "a[Inferium]", prefix.text());
        assertEquals(S + "a[Inferium] ", prefix.placeholder());
        assertEquals(INFERIUM, TabListVariables.ftbNameTemplate(ftbRanks, player));
    }

    private TabListVariables.RankPrefix ftbPrefix() {
        return TabListVariables.rankPrefix(ftbRanks, player, () -> fail("LuckPerms must not be asked"));
    }

    private MockedStatic<FTBRanksAPI> ranks(String resolvedFormat, Rank... active) {
        PermissionValue resolved = value(resolvedFormat);
        RankManager manager = mock(RankManager.class);
        when(manager.getRanks(player)).thenReturn(List.of(active));
        MockedStatic<FTBRanksAPI> api = mockStatic(FTBRanksAPI.class);
        api.when(() -> FTBRanksAPI.getPermissionValue(player, NODE)).thenReturn(resolved);
        api.when(FTBRanksAPI::manager).thenReturn(manager);
        return api;
    }

    private static Rank rank(String id, String format) {
        PermissionValue value = value(format);
        Rank rank = mock(Rank.class);
        when(rank.getId()).thenReturn(id);
        when(rank.getPermission(NODE)).thenReturn(value);
        return rank;
    }

    private static Rank poweredRank(String id, int power) {
        Rank rank = rank(id, null);
        when(rank.getPower()).thenReturn(power);
        return rank;
    }

    private static PermissionValue value(String text) {
        PermissionValue value = mock(PermissionValue.class);
        when(value.asString()).thenReturn(Optional.ofNullable(text));
        return value;
    }

    private static String hex(String digits) {
        return S + "x" + digits.replaceAll("(.)", S + "$1");
    }
}
