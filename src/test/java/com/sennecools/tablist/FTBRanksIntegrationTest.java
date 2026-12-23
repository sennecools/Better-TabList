package com.sennecools.tablist;

import dev.ftb.mods.ftbranks.api.FTBRanksAPI;
import dev.ftb.mods.ftbranks.api.PermissionValue;
import dev.ftb.mods.ftbranks.api.Rank;
import dev.ftb.mods.ftbranks.api.RankManager;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class FTBRanksIntegrationTest {

    private static final String S = "\u00A7";
    private static final LuckPermsIntegration.PlayerMetaData LUCKPERMS =
            new LuckPermsIntegration.PlayerMetaData("&#FF5555[Admin] ", "", "admin");

    /** Null because NeoForge cannot bootstrap Minecraft in unit tests; the player is only handed to the mocked API. */
    private final ServerPlayer player = null;
    private final FTBRanksIntegration ftbRanks = FTBRanksIntegration.load(getClass().getClassLoader());

    @ParameterizedTest
    @CsvSource({
            "&a[Inferium] &f{name}, a[Inferium]",
            "&2[Prudentium] &f{name}, 2[Prudentium]",
            "&6[Tertium] &f{name}, 6[Tertium]",
            "&1[Imperium] &f{name}, 1[Imperium]",
            "&4[Supremium] &f{name}, 4[Supremium]",
            "&5[Insanium] &f{name}, 5[Insanium]",
            "&bVIP {name}, bVIP",
            "&9[Moderator] &f{name}, 9[Moderator]",
            "&c[Admin] &f{name}, c[Admin]",
            "&c[Owner] &f{name}, c[Owner]",
    })
    void showsTheFtbRanksPrefixWithoutAskingLuckPerms(String format, String expected) {
        try (var api = nameFormat(format)) {
            assertEquals(S + expected,
                    TabListVariables.rankPrefix(ftbRanks, player, () -> fail("LuckPerms must not be asked")).text());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"{name}", "&2{name}", "&f {name} &7VIP", "Someone"})
    void fallsBackToLuckPermsWhenTheFormatHasNoVisiblePrefix(String format) {
        try (var api = nameFormat(format)) {
            assertLuckPermsPrefix(ftbRanks);
        }
    }

    @Test
    void ranksWithoutANameFormatFallBackToLuckPerms() {
        try (var api = nameFormat(null)) {
            assertNull(ftbRanks.nameFormat(player));
            assertLuckPermsPrefix(ftbRanks);
            assertEquals("", TabListVariables.rankPrefix(ftbRanks, player,
                    () -> new LuckPermsIntegration.PlayerMetaData("", "", "")).text());
        }
    }

    @Test
    void absentFtbRanksUsesLuckPerms() {
        assertLuckPermsPrefix(null);
    }

    @Test
    void failingFtbRanksUsesLuckPermsAndRecovers() {
        try (var api = mockStatic(FTBRanksAPI.class)) {
            api.when(() -> FTBRanksAPI.getPermissionValue(any(), anyString())).thenThrow(new IllegalStateException("not ready"));
            api.when(FTBRanksAPI::manager).thenThrow(new NoSuchMethodError("changed"));
            assertLuckPermsPrefix(ftbRanks);
            assertEquals("", ftbRanks.rankName(player));
            assertEquals(0, ftbRanks.rankPower(player));
            assertNull(ftbRanks.rankId(player, "&c[Owner] &f{name}"));
        }
        try (var api = nameFormat("&c[Owner] &f{name}")) {
            assertEquals(S + "c[Owner]", TabListVariables.rankPrefix(ftbRanks, player, () -> LUCKPERMS).text());
        }
    }

    @Test
    void incompatibleApiIsNotLoaded() {
        assertNotNull(ftbRanks);
        assertNull(FTBRanksIntegration.load(new ClassLoader(null) { }));
    }

    @Test
    void readsTheFirstRankNameAndTheHighestPower() {
        RankManager manager = mock(RankManager.class);
        Rank member = rank("Member", 1);
        Rank owner = rank("&c[Owner]", 2000);
        try (var api = mockStatic(FTBRanksAPI.class)) {
            api.when(FTBRanksAPI::manager).thenReturn(manager);
            when(manager.getRanks(player)).thenReturn(List.of(member, owner));
            assertEquals("Member", ftbRanks.rankName(player));
            assertEquals(2000, ftbRanks.rankPower(player));

            when(manager.getRanks(player)).thenReturn(List.of());
            assertEquals("", ftbRanks.rankName(player));
            assertEquals(0, ftbRanks.rankPower(player));
        }
    }

    @ParameterizedTest
    @CsvSource({
            "&c[Owner], 5, 0", "Moderator, 5, 2", "&#55FF55Inferium Essence, 5, 8", "Imperium, 50, 5",
            "Team Lead, 2000, 0", "Team Lead, 1000, 1", "Team Lead, 900, 2", "Team Lead, 70, 3",
            "Team Lead, 60, 4", "Team Lead, 40, 6", "Team Lead, 30, 7", "Team Lead, 20, 8",
            "VIP, 50, 10", "Member, 1, 10", "Team Lead, 999, 10", "Team Lead, 100000, 10",
    })
    void ranksWithoutAnIdUseTheirKnownNameThenTheirExactPower(String name, int power, int tier) throws Exception {
        Rank rank = rank(name, power);
        assertEquals(tier, tierOf(ftbRanks, rank));
        assertEquals(tier, tierOf(withoutRankFormats(), rank));
    }

    @Test
    void anUnknownIdIsNotPromotedByItsNameOrPower() {
        Rank vip = rank("Owner", 2000);
        when(vip.getId()).thenReturn("vip");
        assertEquals(10, tierOf(ftbRanks, vip));
    }

    @Test
    void readsTheIdOfTheFirstRankThatSetsTheResolvedFormat() {
        RankManager manager = mock(RankManager.class);
        Rank powerful = formatRank("builder", null);
        Rank other = formatRank("vip", "&bVIP {name}");
        Rank essence = formatRank("inferium_essence", "&a[Inferium] &f{name}");
        Rank duplicate = formatRank("copy", "&a[Inferium] &f{name}");
        when(manager.getRanks(player)).thenReturn(List.of(powerful, other, essence, duplicate));
        try (var api = mockStatic(FTBRanksAPI.class)) {
            api.when(FTBRanksAPI::manager).thenReturn(manager);
            assertEquals("inferium_essence", ftbRanks.rankId(player, "&a[Inferium] &f{name}"));
            assertNull(ftbRanks.rankId(player, "&d[Personal] &f{name}"));
        }
    }

    private int tierOf(FTBRanksIntegration integration, Rank rank) {
        RankManager manager = mock(RankManager.class);
        when(manager.getRanks(player)).thenReturn(List.of(rank));
        try (var api = mockStatic(FTBRanksAPI.class)) {
            api.when(FTBRanksAPI::manager).thenReturn(manager);
            return integration.rankTier(player);
        }
    }

    /** The state after loading an FTB Ranks API that does not expose rank ids. */
    private FTBRanksIntegration withoutRankFormats() throws ReflectiveOperationException {
        FTBRanksIntegration integration = FTBRanksIntegration.load(getClass().getClassLoader());
        var rankFormats = FTBRanksIntegration.class.getDeclaredField("rankFormats");
        rankFormats.setAccessible(true);
        rankFormats.set(integration, null);
        return integration;
    }

    private void assertLuckPermsPrefix(FTBRanksIntegration integration) {
        assertEquals(TabListVariables.convertColorCodes("&#FF5555[Admin]"),
                TabListVariables.rankPrefix(integration, player, () -> LUCKPERMS).text());
    }

    private MockedStatic<FTBRanksAPI> nameFormat(String format) {
        PermissionValue value = mock(PermissionValue.class);
        when(value.asString()).thenReturn(Optional.ofNullable(format));
        MockedStatic<FTBRanksAPI> api = mockStatic(FTBRanksAPI.class);
        api.when(() -> FTBRanksAPI.getPermissionValue(player, "ftbranks.name_format")).thenReturn(value);
        return api;
    }

    private static Rank formatRank(String id, String format) {
        PermissionValue value = mock(PermissionValue.class);
        when(value.asString()).thenReturn(Optional.ofNullable(format));
        Rank rank = mock(Rank.class);
        when(rank.getId()).thenReturn(id);
        when(rank.getPermission("ftbranks.name_format")).thenReturn(value);
        return rank;
    }

    private static Rank rank(String name, int power) {
        Rank rank = mock(Rank.class);
        when(rank.getName()).thenReturn(name);
        when(rank.getPower()).thenReturn(power);
        return rank;
    }
}
