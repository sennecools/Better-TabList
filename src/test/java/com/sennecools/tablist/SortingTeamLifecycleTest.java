//? if fabric {
package com.sennecools.tablist;

import com.mojang.authlib.GameProfile;
import com.sennecools.tablist.config.TabListConfig;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.scores.PlayerTeam;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SortingTeamLifecycleTest {

    private static final Map<String, List<String>> ENABLED = Map.of("owner", List.of("#F6A6D8", "#8F7CFF"));
    private static final RankGradient OWNER = RankGradient.of("[Owner]", List.of("#F6A6D8", "#8F7CFF"));
    private static final RankGradient ADMIN = RankGradient.of("[Admin]", List.of("#FF5E7E", "#FF9A5E"));

    private final String previousSortMode = TabListConfig.sortMode;
    private final Map<String, List<String>> previousGradients = TabListConfig.rankGradients;
    private final TabListUpdater previousUpdater = TabListUpdater.INSTANCE;

    private final Map<UUID, RankGradient> gradients = new HashMap<>();
    private final Map<UUID, Integer> rankTiers = new HashMap<>();
    private final Map<ServerPlayer, String> names = new HashMap<>();
    private final List<ServerPlayer> online = new ArrayList<>();
    private final List<List<ServerPlayer>> chatRefreshes = new ArrayList<>();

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
            default -> invocation.callRealMethod();
        });
    }

    @AfterEach
    void restoreSharedState() {
        variables.close();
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

    private ServerPlayer player(String name) {
        UUID uuid = uuid(name);
        ServerPlayer player = mock(ServerPlayer.class);
        names.put(player, name);
        when(player.getUUID()).thenReturn(uuid);
        when(player.getGameProfile()).thenReturn(new GameProfile(uuid, name));
        ServerLevel level = mock(ServerLevel.class);
        when(level.getServer()).thenReturn(server);
        //? if >=1.21.9 {
        /*when(player.level()).thenReturn(level);
        *///?} else {
        when(player.getServer()).thenReturn(server);
        //?}
        return player;
    }
}
//?}
