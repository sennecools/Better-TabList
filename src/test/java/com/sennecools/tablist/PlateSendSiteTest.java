//? if fabric {
package com.sennecools.tablist;

import com.mojang.authlib.GameProfile;
import com.sennecools.tablist.config.NameFormattingProvider;
import com.sennecools.tablist.config.TabListConfig;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.stats.ServerStatsCounter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class PlateSendSiteTest {

    private static final String NICKNAME = "Larchwood the everlasting keeper of the north";

    private final String previousFormat = TabListConfig.displayNameFormat;
    private final boolean previousShowCosmetics = TabListConfig.showCosmetics;
    private final boolean previousAfk = TabListConfig.afkEnabled;
    private final NameFormattingProvider previousProvider = TabListConfig.nameFormattingProvider;

    private final NameCosmetics cosmetics = mock(NameCosmetics.class);
    private final PlayerList playerList = mock(PlayerList.class);
    private final ServerPlayer player = mock(ServerPlayer.class);
    private MockedStatic<BetterLevelingIntegration> leveling;
    private MockedStatic<FTBEssentialsIntegration> essentials;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        TabListConfig.displayNameFormat = "&8[ATM10] &f{name}";
        TabListConfig.showCosmetics = true;
        TabListConfig.afkEnabled = false;
        TabListConfig.nameFormattingProvider = NameFormattingProvider.NONE;

        MinecraftServer server = mock(MinecraftServer.class);
        when(server.getPlayerList()).thenReturn(playerList);
        when(playerList.getPlayerCount()).thenReturn(1);
        UUID uuid = new UUID(0, 1);
        when(player.getUUID()).thenReturn(uuid);
        when(player.getGameProfile()).thenReturn(new GameProfile(uuid, "Larch"));
        when(player.getStats()).thenReturn(mock(ServerStatsCounter.class));
        //? if >=1.21.9 {
        /*ServerLevel level = mock(ServerLevel.class);
        when(level.getServer()).thenReturn(server);
        when(player.level()).thenReturn(level);*/
        //?} else {
        when(player.getServer()).thenReturn(server);
        //?}

        when(cosmetics.title()).thenReturn("");
        when(cosmetics.badge()).thenReturn("");
        when(cosmetics.nameRgb()).thenReturn(List.of());
        when(cosmetics.plateRgb()).thenReturn(List.of(0x5A2FB0, 0xB48CFF));
        leveling = mockStatic(BetterLevelingIntegration.class);
        leveling.when(() -> BetterLevelingIntegration.cosmetics(any(UUID.class))).thenReturn(cosmetics);
        essentials = mockStatic(FTBEssentialsIntegration.class);
        essentials.when(() -> FTBEssentialsIntegration.nickname(player)).thenReturn("");
    }

    @AfterEach
    void restoreSharedState() {
        essentials.close();
        leveling.close();
        TabListConfig.displayNameFormat = previousFormat;
        TabListConfig.showCosmetics = previousShowCosmetics;
        TabListConfig.afkEnabled = previousAfk;
        TabListConfig.nameFormattingProvider = previousProvider;
    }

    @Test
    void theOwnTabNameCarriesThePlateWithoutChangingItsText() {
        Component shown = TabListVariables.tabName(player);

        assertEquals(unmarked().getString(), shown.getString());
        assertEquals(Optional.of("betterleveling:plate:5a2fb0:b48cff:Larch"), mark(shown));
        assertEquals("5a2fb0:b48cff:Larch", TabListVariables.peerPlate(player));
    }

    @Test
    void thePlateNamesTheNicknameAsEachListShortensIt() {
        essentials.when(() -> FTBEssentialsIntegration.nickname(player)).thenReturn(NICKNAME);
        when(playerList.getPlayerCount()).thenReturn(80);

        String local = TabListVariables.nameInput(player).name().text();
        String peer = TabListVariables.parseColoredText(TabListVariables.peerName(player)).getString();

        assertTrue(local.endsWith("\u2026") && peer.endsWith("\u2026"), local + " / " + peer);
        assertEquals(Optional.of("betterleveling:plate:5a2fb0:b48cff:" + local), mark(TabListVariables.tabName(player)));
        assertEquals("5a2fb0:b48cff:" + peer, TabListVariables.peerPlate(player));
    }

    @Test
    void withoutAPlateTheNameIsSentAsBefore() {
        when(cosmetics.plateRgb()).thenReturn(List.of());

        assertEquals(unmarked(), TabListVariables.tabName(player));
        assertNull(TabListVariables.peerPlate(player));
    }

    @Test
    void hiddenCosmeticsHideThePlate() {
        TabListConfig.showCosmetics = false;

        assertEquals(unmarked(), TabListVariables.tabName(player));
        assertNull(TabListVariables.peerPlate(player));
    }

    private Component unmarked() {
        return TabListVariables.parseColoredText(TabListVariables.resolveDisplayName(player));
    }

    private static Optional<String> mark(Component text) {
        return text.visit((style, part) -> Optional.ofNullable(style.getInsertion()), Style.EMPTY);
    }
}
//?}
