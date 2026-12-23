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
    private static final String LUCKPERMS_PREFIX = "&#FF5555[Admin] ";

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
                    TabListVariables.rankPrefix(ftbRanks, player, () -> fail("LuckPerms must not be asked")));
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
            assertEquals("", TabListVariables.rankPrefix(ftbRanks, player, () -> ""));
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
        }
        try (var api = nameFormat("&c[Owner] &f{name}")) {
            assertEquals(S + "c[Owner]", TabListVariables.rankPrefix(ftbRanks, player, () -> LUCKPERMS_PREFIX));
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

    private void assertLuckPermsPrefix(FTBRanksIntegration integration) {
        assertEquals(TabListVariables.convertColorCodes("&#FF5555[Admin]"),
                TabListVariables.rankPrefix(integration, player, () -> LUCKPERMS_PREFIX));
    }

    private MockedStatic<FTBRanksAPI> nameFormat(String format) {
        PermissionValue value = mock(PermissionValue.class);
        when(value.asString()).thenReturn(Optional.ofNullable(format));
        MockedStatic<FTBRanksAPI> api = mockStatic(FTBRanksAPI.class);
        api.when(() -> FTBRanksAPI.getPermissionValue(player, "ftbranks.name_format")).thenReturn(value);
        return api;
    }

    private static Rank rank(String name, int power) {
        Rank rank = mock(Rank.class);
        when(rank.getName()).thenReturn(name);
        when(rank.getPower()).thenReturn(power);
        return rank;
    }
}
