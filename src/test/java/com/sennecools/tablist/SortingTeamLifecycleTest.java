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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
    private final Map<UUID, Integer> rankPowers = new HashMap<>();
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
            case "getPlayerRankPower" ->
                    rankPowers.getOrDefault(invocation.getArgument(0, ServerPlayer.class).getUUID(), 0);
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
        rankPowers.putAll(Map.of(alex.getUUID(), 10, sam.getUUID(), 20));
        update();
        assertTeam(sam, "tl_00001", OWNER.component());
        assertTeam(alex, "tl_00002", ADMIN.component());
        forgetUpdates();

        rankPowers.put(alex.getUUID(), 30);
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
        return player == alex ? "Alex" : "Sam";
    }

    private ServerPlayer player(String name) {
        UUID uuid = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(uuid);
        when(player.getGameProfile()).thenReturn(new GameProfile(uuid, name));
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
