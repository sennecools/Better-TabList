//? if fabric {
package com.sennecools.tablist;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.sennecools.tablist.config.TabListConfig;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.scores.PlayerTeam;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SortingTeamLifecycleTest {

    private static final Map<String, List<String>> ENABLED = Map.of("owner", List.of("#F6A6D8", "#8F7CFF"));
    private static final RankGradient OWNER = RankGradient.of("[Owner]", List.of("#F6A6D8", "#8F7CFF"));
    private static final RankGradient ADMIN = RankGradient.of("[Admin]", List.of("#FF5E7E", "#FF9A5E"));

    private final String previousSortMode = TabListConfig.sortMode;
    private final Map<String, List<String>> previousGradients = TabListConfig.rankGradients;
    private final TabListUpdater previousUpdater = TabListUpdater.INSTANCE;
    private final int previousUpdateInterval = TabListConfig.updateInterval;
    private final int previousAnimationInterval = TabListConfig.animationInterval;
    private final List<String> previousHeader = TabListConfig.headerFrames;
    private final List<String> previousTips = TabListConfig.footerTips;
    private final int previousTipInterval = TabListConfig.tipIntervalSeconds;
    private final boolean previousAfk = TabListConfig.afkEnabled;
    private final boolean previousShowCosmetics = TabListConfig.showCosmetics;
    private final PeerConfig previousPeerSync = TabListConfig.peerSync;

    private final Map<UUID, RankGradient> gradients = new HashMap<>();
    private final Map<UUID, Integer> rankTiers = new HashMap<>();
    private final Map<ServerPlayer, String> names = new HashMap<>();
    private final List<ServerPlayer> online = new ArrayList<>();
    private final List<List<ServerPlayer>> chatRefreshes = new ArrayList<>();

    private final Map<UUID, TabNameRenderer.Input> nameInputs = new HashMap<>();
    private final Map<UUID, Integer> levels = new HashMap<>();
    private final Map<UUID, String> prefixes = new HashMap<>();
    private final Map<UUID, NameCosmetics> cosmetics = new HashMap<>();
    private final Map<UUID, String> nicknames = new HashMap<>();
    private final Map<UUID, String> titleColors = new HashMap<>();
    private final List<List<ServerPlayer>> namePackets = new ArrayList<>();
    private final List<List<PeerSnapshot.Player>> publishes = new ArrayList<>();
    private List<PeerSnapshot> snapshots = List.of();
    private int tick;

    private MockedConstruction<ClientboundPlayerInfoUpdatePacket> infoPackets;
    private MockedStatic<BetterLevelingIntegration> leveling;
    private MockedStatic<FTBEssentialsIntegration> essentials;
    private MockedStatic<TabListVariables> variables;
    private MinecraftServer server;
    private PlayerList playerList;
    private ServerScoreboard scoreboard;
    private ServerPlayer alex;
    private ServerPlayer sam;
    private TabListUpdater updater;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void startServer() {
        server = mock(MinecraftServer.class);
        playerList = mock(PlayerList.class);
        when(server.getPlayerList()).thenReturn(playerList);
        when(playerList.getPlayers()).thenReturn(online);
        useNewScoreboard();
        alex = player("Alex");
        sam = player("Sam");
        online.addAll(List.of(sam, alex));
        updater = new TabListUpdater();
        TabListConfig.sortMode = "ALPHABETICAL";
        TabListConfig.rankGradients = ENABLED;
        variables = mockStatic(TabListVariables.class, invocation -> switch (invocation.getMethod().getName()) {
            case "rankGradient" -> gradients.get(invocation.getArgument(0, ServerPlayer.class).getUUID());
            case "getPlayerRankTier" ->
                    rankTiers.getOrDefault(invocation.getArgument(0, ServerPlayer.class).getUUID(), 10);
            case "nameInput" -> nameInputs.get(invocation.getArgument(0, ServerPlayer.class).getUUID());
            case "peerName" -> peerName(invocation.getArgument(0, ServerPlayer.class));
            case "peerPlate" -> peerPlate(invocation.getArgument(0, ServerPlayer.class));
            case "peerPrefix" -> prefixes.getOrDefault(invocation.getArgument(0, ServerPlayer.class).getUUID(), "");
            case "playerLevel" -> levels.getOrDefault(invocation.getArgument(0, UUID.class), 1);
            case "playtimeHours" -> 12;
            case "tablistChars" -> invocation.getArgument(0);
            default -> invocation.callRealMethod();
        });
        leveling = mockStatic(BetterLevelingIntegration.class, invocation ->
                "cosmetics".equals(invocation.getMethod().getName())
                        ? cosmetics.getOrDefault(invocation.getArgument(0, UUID.class), NameCosmetics.EMPTY)
                        : invocation.callRealMethod());
        essentials = mockStatic(FTBEssentialsIntegration.class, invocation ->
                invocation.getMethod().getName().equals("nickname") && invocation.getArguments().length == 1
                        ? nicknames.getOrDefault(invocation.getArgument(0, ServerPlayer.class).getUUID(), "")
                        : invocation.callRealMethod());
        infoPackets = mockConstruction(ClientboundPlayerInfoUpdatePacket.class, (packet, context) -> {
            if (context.arguments().size() == 2) {
                namePackets.add(((Collection<?>) context.arguments().get(1)).stream()
                        .map(ServerPlayer.class::cast).toList());
            }
        });
        TabListConfig.updateInterval = 1000;
        TabListConfig.animationInterval = 1;
        TabListConfig.headerFrames = List.of("header");
        TabListConfig.footerTips = List.of();
        TabListConfig.tipIntervalSeconds = 15;
        TabListConfig.afkEnabled = false;
        TabListConfig.peerSync = PeerConfig.DISABLED;
        TabListConfig.showCosmetics = true;
    }

    @AfterEach
    void restoreSharedState() {
        infoPackets.close();
        essentials.close();
        leveling.close();
        variables.close();
        TabListConfig.updateInterval = previousUpdateInterval;
        TabListConfig.animationInterval = previousAnimationInterval;
        TabListConfig.headerFrames = previousHeader;
        TabListConfig.footerTips = previousTips;
        TabListConfig.tipIntervalSeconds = previousTipInterval;
        TabListConfig.afkEnabled = previousAfk;
        TabListConfig.showCosmetics = previousShowCosmetics;
        TabListConfig.peerSync = previousPeerSync;
        TabListConfig.sortMode = previousSortMode;
        TabListConfig.rankGradients = previousGradients;
        TabListUpdater.INSTANCE = previousUpdater;
    }

    @Test
    void prefixesOnlyTheMappedPlayersOwnSortingTeam() {
        gradients.put(alex.getUUID(), OWNER);

        update();

        assertTeam(alex, "tl_00001", OWNER.component());
        assertTeam(sam, "tl_00002", Component.empty());
        assertEquals("[Owner] ", teamOf(alex).getPlayerPrefix().getString());
        assertTrue(updater.ownsTeam(alex));
        assertTrue(updater.ownsTeam(sam));
        assertEquals(List.of(List.of(alex)), chatRefreshes);
    }

    @Test
    void unchangedUpdatesBroadcastNothing() {
        gradients.put(alex.getUUID(), OWNER);
        update();
        forgetUpdates();

        update();

        verify(playerList, never()).broadcastAll(any());
        assertEquals(List.of(), chatRefreshes);
    }

    @Test
    void rankChangeUpdatesTheSameTeamOnce() {
        gradients.put(alex.getUUID(), OWNER);
        update();
        PlayerTeam team = teamOf(alex);
        forgetUpdates();

        gradients.put(alex.getUUID(), ADMIN);
        update();

        assertSame(team, teamOf(alex));
        assertEquals(ADMIN.component(), team.getPlayerPrefix());
        verify(playerList).broadcastAll(any());
        assertEquals(List.of(List.of(alex)), chatRefreshes);
    }

    @Test
    void losingTheGradientClearsThePrefixAndRefreshesChatOnce() {
        gradients.put(alex.getUUID(), OWNER);
        update();
        forgetUpdates();

        gradients.clear();
        update();
        update();

        assertTeam(alex, "tl_00001", Component.empty());
        verify(playerList).broadcastAll(any());
        assertEquals(List.of(List.of(alex)), chatRefreshes);
    }

    @Test
    void prefixesFollowPlayersWhenTheRankOrderChanges() {
        TabListConfig.sortMode = "RANK";
        gradients.putAll(Map.of(alex.getUUID(), ADMIN, sam.getUUID(), OWNER));
        rankTiers.putAll(Map.of(alex.getUUID(), 1, sam.getUUID(), 0));
        update();
        assertTeam(sam, "tl_00001", OWNER.component());
        assertTeam(alex, "tl_00002", ADMIN.component());
        forgetUpdates();

        rankTiers.putAll(Map.of(alex.getUUID(), 0, sam.getUUID(), 1));
        update();

        assertTeam(alex, "tl_00001", ADMIN.component());
        assertTeam(sam, "tl_00002", OWNER.component());
        assertEquals(List.of(), chatRefreshes);
    }

    @Test
    void noneSortKeepsTheVanillaOrderWhilePrefixesNeedTeams() {
        TabListConfig.sortMode = "NONE";
        gradients.put(sam.getUUID(), OWNER);

        update();

        assertTeam(alex, "tl_00001", Component.empty());
        assertTeam(sam, "tl_00002", OWNER.component());

        forgetUpdates();
        gradients.clear();
        update();

        assertEquals(Set.of(), Set.copyOf(scoreboard.getTeamNames()));
        assertFalse(updater.ownsTeam(sam));
        assertEquals(List.of(List.of(sam)), chatRefreshes);
    }

    @Test
    void noneSortWithoutGradientsDoesNoWork() {
        TabListConfig.sortMode = "NONE";
        TabListConfig.rankGradients = Map.of();
        gradients.put(alex.getUUID(), OWNER);

        update();

        variables.verify(() -> TabListVariables.rankGradient(any()), never());
        verify(playerList, never()).broadcastAll(any());
        assertEquals(List.of(), chatRefreshes);
    }

    @Test
    void externalTeamsAreNeverModified() {
        TabListConfig.sortMode = "NONE";
        PlayerTeam external = externalTeam("pvp", alex);
        gradients.put(alex.getUUID(), OWNER);
        forgetUpdates();

        update();

        assertSame(external, teamOf(alex));
        assertEquals(Component.empty(), external.getPlayerPrefix());
        assertEquals(Set.of("pvp"), Set.copyOf(scoreboard.getTeamNames()));
        assertFalse(updater.ownsTeam(alex));
        verify(playerList, never()).broadcastAll(any());
        assertEquals(List.of(List.of(alex)), chatRefreshes);
    }

    @Test
    void movingBetweenOwnedAndExternalTeamsRefreshesChat() {
        gradients.put(alex.getUUID(), OWNER);
        update();
        forgetUpdates();

        externalTeam("pvp", alex);
        assertFalse(updater.ownsTeam(alex));
        update();
        assertEquals(List.of(List.of(alex)), chatRefreshes);

        forgetUpdates();
        scoreboard.removePlayerFromTeam("Alex", teamOf(alex));
        update();
        assertTrue(updater.ownsTeam(alex));
        assertEquals(OWNER.component(), teamOf(alex).getPlayerPrefix());
        assertEquals(List.of(List.of(alex)), chatRefreshes);
    }

    @Test
    void reloadWithoutGradientsRemovesPrefixesAndUnneededTeams() {
        gradients.put(alex.getUUID(), OWNER);
        update();
        forgetUpdates();

        TabListConfig.rankGradients = Map.of();
        updater.resetState();
        update();
        assertTeam(alex, "tl_00001", Component.empty());
        assertEquals(List.of(List.of(alex)), chatRefreshes);

        TabListConfig.sortMode = "NONE";
        updater.resetState();
        update();
        assertEquals(Set.of(), Set.copyOf(scoreboard.getTeamNames()));
        assertEquals(1, chatRefreshes.size());
    }

    @Test
    void logoutReleasesOnlyOwnedTeamsAndForgetsTheChatName() {
        PlayerTeam external = externalTeam("pvp", sam);
        gradients.put(alex.getUUID(), OWNER);
        update();
        forgetUpdates();

        online.clear();
        updater.onPlayerLogout(alex);
        updater.onPlayerLogout(sam);

        assertNull(teamOf(alex));
        assertFalse(updater.ownsTeam(alex));
        assertSame(external, teamOf(sam));
        assertEquals(Set.of("pvp"), Set.copyOf(scoreboard.getTeamNames()));

        online.add(alex);
        update();
        assertTeam(alex, "tl_00001", OWNER.component());
        assertEquals(List.of(List.of(alex)), chatRefreshes);
    }

    @Test
    void stoppingRemovesOwnedTeamsAndTheNextServerStartsClean() {
        PlayerTeam external = externalTeam("pvp", sam);
        gradients.put(alex.getUUID(), OWNER);
        update();

        updater.onServerStopping(server);

        assertNull(teamOf(alex));
        assertSame(external, teamOf(sam));
        assertEquals(Set.of("pvp"), Set.copyOf(scoreboard.getTeamNames()));

        useNewScoreboard();
        scoreboard.addPlayerTeam("tl_00042");
        forgetUpdates();
        update();
        assertEquals(Set.of("tl_00001", "tl_00002"), Set.copyOf(scoreboard.getTeamNames()));
        assertTeam(alex, "tl_00001", OWNER.component());
        assertEquals(List.of(List.of(alex)), chatRefreshes);
    }

    @Test
    void mergesLocalAndRemotePlayersIntoTheExactTierOrder() {
        TabListConfig.sortMode = "RANK";
        online.clear();
        List<String> expected = List.of("Zoe", "Yan", "Xena", "Walt", "Vic", "Uma", "Tom", "Sue", "Rob", "Quinn", "Pia");
        List<PeerSnapshot.Player> remote = new ArrayList<>();
        for (int tier = 0; tier < expected.size(); tier++) {
            if (tier % 2 == 0) {
                online.add(0, rankedPlayer(expected.get(tier), tier));
            } else {
                remote.add(0, remote(expected.get(tier), tier));
            }
        }
        seedRemote(remote.toArray(PeerSnapshot.Player[]::new));

        update();

        assertDisplayed("Zoe", "Yan", "Xena", "Walt", "Vic", "Uma", "Tom", "Sue", "Rob", "Quinn", "Pia");
    }

    @Test
    void mergedPlayersOfOneTierAreAlphabeticalIgnoringCase() {
        TabListConfig.sortMode = "RANK";
        rankTiers.putAll(Map.of(alex.getUUID(), 3, sam.getUUID(), 3));
        seedRemote(remote("bob", 3), remote("Zed", 3), remote("aaron", 3), remote("Tia", 0));

        update();

        assertDisplayed("Tia", "aaron", "Alex", "bob", "Sam", "Zed");
    }

    @Test
    void remotePlayersFromALegacyPeerSortAsDefault() {
        TabListConfig.sortMode = "RANK";
        rankTiers.put(alex.getUUID(), 10);
        rankTiers.put(sam.getUUID(), 9);
        seedRemote(new PeerSnapshot.Player(uuid("Aaron"), "Aaron", 1), remote("Tia", 8));

        update();

        assertDisplayed("Tia", "Sam", "Aaron", "Alex");
    }

    @Test
    void arrivingPlayerKeepsTheirRankUntilTheRemoteTeamShowsIt() {
        TabListConfig.sortMode = "RANK";
        seedRemote(remote("Tia", 0));
        update();
        forgetUpdates();

        ServerPlayer tia = player("Tia");
        gradients.put(tia.getUUID(), OWNER);
        rankTiers.put(tia.getUUID(), 0);
        assertTrue(updater.ownsTeam(tia));
        assertFalse(updater.teamShowsRank(tia, OWNER));

        online.add(tia);
        update();
        assertTrue(updater.teamShowsRank(tia, OWNER));
        assertEquals(List.of(List.of(tia)), chatRefreshes);
    }

    @Test
    void remoteTierChangesAndDeparturesReorderTheMergedList() {
        TabListConfig.sortMode = "RANK";
        rankTiers.putAll(Map.of(alex.getUUID(), 1, sam.getUUID(), 5));
        seedRemote(remote("Tia", 10));
        update();
        assertDisplayed("Alex", "Sam", "Tia");

        seedRemote(remote("Tia", 0));
        update();
        assertDisplayed("Tia", "Alex", "Sam");

        seedRemote();
        update();
        assertDisplayed("Alex", "Sam");
        assertNull(scoreboard.getPlayersTeam("Tia"));
        assertEquals(2, scoreboard.getTeamNames().size());
    }

    @Test
    void unchangedMergedUpdatesBroadcastNothing() {
        TabListConfig.sortMode = "RANK";
        gradients.put(alex.getUUID(), OWNER);
        seedRemote(remote("Tia", 0), remote("Bob", 10));
        update();
        forgetUpdates();

        update();

        verify(playerList, never()).broadcastAll(any());
        assertEquals(List.of(), chatRefreshes);
    }

    @Test
    void remoteTeamsUseTheShortenedPacketProfileName() {
        TabListConfig.sortMode = "RANK";
        seedRemote(remote("ANameLongerThanSixteen", 0));

        update();

        assertDisplayed("ANameLongerThanS", "Alex", "Sam");
        assertNull(scoreboard.getPlayersTeam("ANameLongerThanSixteen"));
    }

    @Test
    void anExternalTeamOfARemoteNameIsNeverModified() {
        TabListConfig.sortMode = "RANK";
        PlayerTeam external = scoreboard.addPlayerTeam("pvp");
        scoreboard.addPlayerToTeam("Tia", external);
        seedRemote(remote("Tia", 0));

        update();

        assertSame(external, scoreboard.getPlayersTeam("Tia"));
        assertEquals(Set.of("Tia"), Set.copyOf(external.getPlayers()));
        assertDisplayed("Alex", "Sam");
    }

    @Test
    void aPlayerListedLocallyAndRemotelyKeepsTheLocalTeam() {
        TabListConfig.sortMode = "RANK";
        rankTiers.putAll(Map.of(alex.getUUID(), 5, sam.getUUID(), 1));
        gradients.put(alex.getUUID(), OWNER);
        seedRemote(remote("Alex", 0));

        update();

        assertDisplayed("Sam", "Alex");
        assertEquals(OWNER.component(), teamOf(alex).getPlayerPrefix());
        forgetUpdates();
        update();
        verify(playerList, never()).broadcastAll(any());
    }

    @Test
    void stoppingRemovesRemoteTeams() {
        TabListConfig.sortMode = "RANK";
        seedRemote(remote("Tia", 0));
        update();

        updater.onServerStopping(server);

        assertEquals(Set.of(), Set.copyOf(scoreboard.getTeamNames()));
    }

    @Test
    void sixtyIdlePlayersCostNoRenderPublishOrPacketInAHundredRounds() {
        fillServer(60);
        linkPeers();
        ticks(20);
        assertEquals(List.of(List.copyOf(online)), namePackets);
        assertEquals(1, publishes.size());
        variables.verify(() -> TabListVariables.peerName(any()), times(60));
        forgetTicks();

        ticks(500);

        variables.verify(() -> TabListVariables.nameInput(any()), times(60 * 100));
        variables.verify(() -> TabListVariables.resolveDisplayName(any()), never());
        variables.verify(() -> TabListVariables.peerName(any()), never());
        verify(playerList, never()).broadcastAll(any());
        for (ServerPlayer player : online) {
            verify(player.connection, never()).send(any());
        }
        assertEquals(List.of(), namePackets);
        assertEquals(List.of(), publishes);
    }

    @Test
    void oneChangedNameReachesEveryoneWithinFiveTicksAsOneEntry() {
        fillServer(60);
        ticks(20);
        forgetTicks();

        changeName(alex);
        ticks(5);

        assertEquals(List.of(List.of(alex)), namePackets);
        verify(playerList).broadcastAll(isA(ClientboundPlayerInfoUpdatePacket.class));
        ticks(100);
        assertEquals(1, namePackets.size());
    }

    @Test
    void joinCostsOneEntryLogoutNoneAndReloadOnePacketForEveryone() {
        fillServer(60);
        linkPeers();
        ticks(20);
        forgetTicks();

        ServerPlayer tia = player("Tia");
        online.add(tia);
        ticks(5);
        assertEquals(List.of(List.of(tia)), namePackets);
        assertEquals(61, publishes.get(0).size());
        variables.verify(() -> TabListVariables.peerName(any()));

        forgetTicks();
        online.remove(tia);
        updater.onPlayerLogout(tia);
        ticks(5);
        assertEquals(List.of(), namePackets);
        assertEquals(60, publishes.get(0).size());
        variables.verify(() -> TabListVariables.peerName(any()), never());

        online.add(tia);
        ticks(5);
        assertEquals(List.of(List.of(tia)), namePackets);

        forgetTicks();
        updater.resetState();
        ticks(20);
        assertEquals(List.of(List.copyOf(online)), namePackets);
    }

    @Test
    void namesAndOrderKeepTheirPaceWhateverTheHeaderInterval() {
        TabListConfig.headerFrames = List.of("one", "two");
        TabListConfig.animationInterval = 2;
        for (int millis : new int[]{20, 1000, 10000}) {
            TabListConfig.updateInterval = millis;
            updater.resetState();
            forgetTicks();

            ticks(400);

            variables.verify(() -> TabListVariables.nameInput(alex), times(80));
            variables.verify(() -> TabListVariables.rankGradient(alex), times(40));
            int updates = 400 / Math.max(1, millis / 50);
            variables.verify(() -> TabListVariables.tablistChars(any(), any()), times(updates * 2 * online.size()));
            verify(alex.connection, times(1 + updates / 2))
                    .send(isA(ClientboundTabListPacket.class));
        }
    }

    @Test
    void changesOnlyLinkedServersShowArePublishedOnceWithoutALocalPacket() {
        linkPeers();
        ticks(5);
        UUID id = alex.getUUID();

        assertPublishedOnce(() -> levels.put(id, 42), 42, PeerSnapshot.Player::level);
        assertPublishedOnce(() -> prefixes.put(id, "[Admin]"), "[Admin]", PeerSnapshot.Player::prefix);
        assertPublishedOnce(() -> rankTiers.put(id, 1), 1, PeerSnapshot.Player::rankTier);
        assertPublishedOnce(() -> nicknames.put(id, "Lexi"), "||Lexi", PeerSnapshot.Player::styledName);
        assertPublishedOnce(() -> cosmetics.put(id, new NameCosmetics("Voidwalker", "", List.of())),
                "Voidwalker||Lexi", PeerSnapshot.Player::styledName);
        assertPublishedOnce(() -> cosmetics.put(id, new NameCosmetics("Voidwalker", "", List.of(0xFF0000, 0x0000FF))),
                "Voidwalker|[16711680, 255]|Lexi", PeerSnapshot.Player::styledName);
        GameProfile skin = profile(id, "Alex", new Property("textures", "skin", "signature"));
        assertPublishedOnce(() -> when(alex.getGameProfile()).thenReturn(skin), "skin", PeerSnapshot.Player::textureValue);
    }

    @Test
    void newTitleColorsReachLinkedServersAndOtherLocalChangesDoNot() {
        linkPeers();
        cosmetics.put(alex.getUUID(), new NameCosmetics("Voidwalker", "", List.of()));
        ticks(5);
        forgetTicks();

        titleColors.put(alex.getUUID(), "\u00A75");
        changeName(alex);
        ticks(5);
        assertEquals(1, publishes.size());
        assertEquals("\u00A75Voidwalker||", published(alex).styledName());

        changeName(alex);
        ticks(100);
        assertEquals(1, publishes.size());
        assertEquals(List.of(List.of(alex), List.of(alex)), namePackets);
    }

    @Test
    void equippingChangingOrRemovingAPlateRefreshesTheLocalNameAndTheLinkedRowOnce() {
        linkPeers();
        ticks(20);
        assertPlateRefreshedOnce(List.of(0xFF0000, 0x0000FF), "ff0000:0000ff:Alex");
        assertPlateRefreshedOnce(List.of(0x00FF00, 0x00FF00), "00ff00:00ff00:Alex");
        assertPlateRefreshedOnce(List.of(), null);
    }

    @Test
    void aPlateRefreshesNoLocalNameWhileCosmeticsAreHidden() {
        TabListConfig.showCosmetics = false;
        ticks(20);
        forgetTicks();

        cosmetics.put(alex.getUUID(), new NameCosmetics("", "", List.of(), List.of(0xFF0000, 0x0000FF)));
        ticks(100);

        assertEquals(List.of(), namePackets);
    }

    @Test
    void theSamePlayerOnANewConnectionIsSentAgainEvenWithoutALogout() {
        linkPeers();
        snapshots = List.of(new PeerSnapshot("lobby", "Lobby", List.of(remote("Tia", 0))));
        ticks(20);
        TabNameRenderer.Input unchanged = nameInputs.get(alex.getUUID());
        forgetTicks();

        ServerPlayer returned = player("Alex");
        nameInputs.put(returned.getUUID(), unchanged);
        online.set(online.indexOf(alex), returned);
        ticks(5);

        assertEquals(List.of(List.of(returned)), namePackets);
        assertEquals(List.of(), publishes);
        verify(returned.connection).send(isA(ClientboundPlayerInfoUpdatePacket.class));
        verify(sam.connection, never()).send(any());
    }

    @Test
    void reloadRendersLinkedNamesAgainAndARestartedLinkStartsEmpty() {
        linkPeers();
        snapshots = List.of(new PeerSnapshot("lobby", "Lobby", List.of(remote("Tia", 0))));
        ticks(20);
        forgetTicks();

        updater.resetState();
        ticks(5);
        variables.verify(() -> TabListVariables.peerName(any()), times(2));
        assertEquals(List.of(), publishes);

        updater.onServerStopping(server);
        assertEquals(0, updater.remoteCount());
        forgetTicks();
        linkPeers();
        ticks(5);
        variables.verify(() -> TabListVariables.peerName(any()), times(2));
        assertEquals(1, publishes.size());
        assertEquals(1, updater.remoteCount());
        assertEquals(1, namePackets.size());
    }

    @Test
    void remoteChangesAreAppliedWithinFiveTicksAndEqualSnapshotsSendNothing() {
        linkPeers();
        ticks(20);
        forgetTicks();

        snapshots = List.of(new PeerSnapshot("lobby", "Lobby", List.of(remote("Tia", 0))));
        ticks(5);
        assertEquals(1, updater.remoteCount());
        verify(alex.connection).send(isA(ClientboundPlayerInfoUpdatePacket.class));

        forgetTicks();
        snapshots = List.of(new PeerSnapshot("lobby", "Lobby", List.of(remote("Tia", 0))));
        ticks(100);
        verify(alex.connection, never()).send(any());

        ServerPlayer late = player("Late");
        online.add(late);
        ticks(5);
        verify(late.connection).send(isA(ClientboundPlayerInfoUpdatePacket.class));
        verify(alex.connection, never()).send(any());
    }

    // Clients order the tab list by team name first and profile name second.
    private void assertDisplayed(String... expected) {
        List<String> displayed = new ArrayList<>(List.of(expected));
        for (String name : expected) {
            PlayerTeam team = scoreboard.getPlayersTeam(name);
            assertTrue(team != null && team.getName().startsWith("tl_"), name + " has no sorting team");
        }
        displayed.sort(Comparator.comparing((String name) -> scoreboard.getPlayersTeam(name).getName())
                .thenComparing(String.CASE_INSENSITIVE_ORDER));
        assertEquals(List.of(expected), displayed);
    }

    private ServerPlayer rankedPlayer(String name, int tier) {
        ServerPlayer player = player(name);
        rankTiers.put(player.getUUID(), tier);
        return player;
    }

    private void seedRemote(PeerSnapshot.Player... players) {
        try {
            Field field = TabListUpdater.class.getDeclaredField("virtualRoster");
            field.setAccessible(true);
            ((VirtualRoster) field.get(updater)).update(List.of(),
                    List.of(new PeerSnapshot("lobby", "Lobby", List.of(players))));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static PeerSnapshot.Player remote(String name, int tier) {
        return new PeerSnapshot.Player(uuid(name), name, 1, null, null, "", 0, tier);
    }

    private static UUID uuid(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }

    private void ticks(int count) {
        for (int i = 0; i < count; i++) {
            tick++;
            when(server.getTickCount()).thenReturn(tick);
            updater.onServerTick(server);
        }
    }

    private void forgetTicks() {
        forgetUpdates();
        variables.clearInvocations();
        online.forEach(player -> clearInvocations(player.connection));
        namePackets.clear();
        publishes.clear();
    }

    private void fillServer(int players) {
        for (int i = online.size(); i < players; i++) {
            online.add(player("Player" + i));
        }
    }

    private void changeName(ServerPlayer player) {
        nameInputs.put(player.getUUID(), mock(TabNameRenderer.Input.class));
    }

    private void linkPeers() {
        TabListConfig.peerSync = new PeerConfig("survival", "Survival", 1, List.of(), "", 5);
        PeerSync peerSync = mock(PeerSync.class);
        when(peerSync.snapshots()).thenAnswer(invocation -> snapshots);
        doAnswer(invocation -> publishes.add(invocation.getArgument(0))).when(peerSync).publish(any());
        try {
            Field field = TabListUpdater.class.getDeclaredField("peerSync");
            field.setAccessible(true);
            field.set(updater, peerSync);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private void assertPublishedOnce(Runnable change, Object expected, Function<PeerSnapshot.Player, ?> field) {
        forgetTicks();
        change.run();
        ticks(5);
        assertEquals(1, publishes.size());
        assertEquals(expected, field.apply(published(alex)));
        variables.verify(() -> TabListVariables.peerName(any()));
        ticks(100);
        assertEquals(1, publishes.size());
        assertEquals(List.of(), namePackets);
    }

    private void assertPlateRefreshedOnce(List<Integer> plate, String marker) {
        forgetTicks();
        cosmetics.put(alex.getUUID(), new NameCosmetics("", "", List.of(), plate));

        ticks(100);

        assertEquals(List.of(List.of(alex)), namePackets);
        assertEquals(1, publishes.size());
        assertEquals(marker, published(alex).plate());
    }

    private PeerSnapshot.Player published(ServerPlayer player) {
        return publishes.get(publishes.size() - 1).stream()
                .filter(row -> row.uuid().equals(player.getUUID())).findFirst().orElseThrow();
    }

    private String peerPlate(ServerPlayer player) {
        return PlateMarker.encode(cosmetics.getOrDefault(player.getUUID(), NameCosmetics.EMPTY).plateRgb(),
                nicknames.getOrDefault(player.getUUID(), nameOf(player)));
    }

    private String peerName(ServerPlayer player) {
        NameCosmetics equipped = cosmetics.getOrDefault(player.getUUID(), NameCosmetics.EMPTY);
        String nickname = nicknames.getOrDefault(player.getUUID(), "");
        return equipped.isEmpty() && nickname.isEmpty() ? null
                : titleColors.getOrDefault(player.getUUID(), "") + equipped.title() + "|"
                + (equipped.nameRgb().isEmpty() ? "" : equipped.nameRgb()) + "|" + nickname;
    }

    private void update() {
        updater.updateSorting(server, players -> chatRefreshes.add(List.copyOf(players)));
    }

    private void forgetUpdates() {
        clearInvocations(playerList);
        chatRefreshes.clear();
    }

    private void useNewScoreboard() {
        scoreboard = new ServerScoreboard(server);
        when(server.getScoreboard()).thenReturn(scoreboard);
    }

    private PlayerTeam externalTeam(String name, ServerPlayer member) {
        PlayerTeam team = scoreboard.addPlayerTeam(name);
        scoreboard.addPlayerToTeam(nameOf(member), team);
        return team;
    }

    private PlayerTeam teamOf(ServerPlayer player) {
        return scoreboard.getPlayersTeam(nameOf(player));
    }

    private void assertTeam(ServerPlayer player, String teamName, Component prefix) {
        PlayerTeam team = teamOf(player);
        assertEquals(teamName, team.getName());
        assertEquals(Set.of(nameOf(player)), Set.copyOf(team.getPlayers()));
        assertEquals(prefix, team.getPlayerPrefix());
    }

    private String nameOf(ServerPlayer player) {
        return names.get(player);
    }

    private static GameProfile profile(UUID uuid, String name, Property textures) {
        //? if >=1.21.9 {
        /*return new GameProfile(uuid, name, new com.mojang.authlib.properties.PropertyMap(
                com.google.common.collect.ImmutableMultimap.of("textures", textures)));*/
        //?} else {
        GameProfile profile = new GameProfile(uuid, name);
        profile.getProperties().put("textures", textures);
        return profile;
        //?}
    }

    private ServerPlayer player(String name) {
        UUID uuid = uuid(name);
        ServerPlayer player = mock(ServerPlayer.class);
        names.put(player, name);
        when(player.getUUID()).thenReturn(uuid);
        when(player.getGameProfile()).thenReturn(new GameProfile(uuid, name));
        player.connection = mock(ServerGamePacketListenerImpl.class);
        changeName(player);
        ServerLevel level = mock(ServerLevel.class);
        when(level.getServer()).thenReturn(server);
        //? if >=1.21.9 {
        /*when(player.level()).thenReturn(level);*/
        //?} else {
        when(player.getServer()).thenReturn(server);
        //?}
        return player;
    }
}
//?}
