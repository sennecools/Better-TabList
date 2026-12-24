package com.sennecools.tablist;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.sennecools.tablist.config.TabListConfig;
import com.sennecools.tablist.metrics.ServerMetricsResolver;
import com.sennecools.tablist.platform.Services;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class TabListUpdater {

    public static TabListUpdater INSTANCE;

    private static final String TEAM_PREFIX = "tl_";
    private static final int TICKS_PER_SECOND = 20;

    private int ticksSinceLastUpdate = 0;
    private final Map<UUID, String> lastSentContent = new ConcurrentHashMap<>();
    private final DisplayNameBatcher displayNameBatcher = new DisplayNameBatcher();
    private final OwnedTeamTracker<PlayerTeam> ownedSortingTeams = new OwnedTeamTracker<>();
    private final Map<UUID, ChatName> chatNames = new HashMap<>();
    private boolean startupTeamCleanupDone = false;

    private int headerFrameIndex = 0;
    private int footerFrameIndex = 0;
    private int animationTickCounter = 0;
    private long footerTipsStartNanos = System.nanoTime();

    private final VirtualRoster virtualRoster = new VirtualRoster();
    private PeerSync peerSync;
    private List<ServerPlayer> peerViewers = List.of();
    private int ticksSincePeerPublish = 0;

    private final Map<UUID, double[]> lastPlayerPositions = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastActivityTime = new ConcurrentHashMap<>();

    public TabListUpdater() {
        INSTANCE = this;
    }

    public void resetState() {
        ServerMetricsResolver.reset();
        lastSentContent.clear();
        displayNameBatcher.clear();
        headerFrameIndex = 0;
        footerFrameIndex = 0;
        animationTickCounter = 0;
        ticksSinceLastUpdate = 0;
        footerTipsStartNanos = System.nanoTime();
    }

    public void onServerStopping(MinecraftServer server) {
        stopPeerSync(server);
        removeUnusedSortingTeams(server.getScoreboard(), Set.of());
        chatNames.clear();
        startupTeamCleanupDone = false;
    }

    public int remoteCount() {
        return virtualRoster.remoteCount();
    }

    public LiteralArgumentBuilder<CommandSourceStack> buildReloadCommand() {
        return Commands.literal("tablist")
                //? if >=26.4 {
                /*.requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                *///?} else if >=1.21.11 {
                /*.requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                 *///?} else {
                .requires(source -> source.hasPermission(2))
                 //?}
                .then(Commands.literal("reload")
                        .executes(context -> {
                            TabListConfig.load();
                            resetState();
                            stopPeerSync(context.getSource().getServer());
                            context.getSource().sendSuccess(() -> Component.literal("\u00A7aTabList config reloaded."), true);
                            return 1;
                        })
                );
    }

    public void onServerTick(MinecraftServer server) {
        if (server == null) {
            return;
        }

        updatePeerSync(server);

        ticksSinceLastUpdate++;
        int updateIntervalTicks = TabListConfig.updateInterval / 50;
        if (ticksSinceLastUpdate < updateIntervalTicks) {
            return;
        }
        ticksSinceLastUpdate = 0;

        ServerMetricsResolver.reset();
        animationTickCounter++;
        if (animationTickCounter >= TabListConfig.animationInterval) {
            animationTickCounter = 0;
            List<String> headerFrames = TabListConfig.headerFrames;
            List<String> footerFrames = TabListConfig.footerFrames;
            if (headerFrames != null && headerFrames.size() > 1) {
                headerFrameIndex = (headerFrameIndex + 1) % headerFrames.size();
            }
            if (footerFrames != null && footerFrames.size() > 1) {
                footerFrameIndex = (footerFrameIndex + 1) % footerFrames.size();
            }
        }

        if (TabListConfig.afkEnabled) {
            updateAFKTracking(server);
        }

        updateSorting(server, Services.PLATFORM::refreshChatNames);

        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        String footerTip = FooterTips.current(TabListConfig.footerTips, TabListConfig.tipIntervalSeconds,
                System.nanoTime() - footerTipsStartNanos);
        players.forEach(player -> refreshPlayerTab(player, footerTip));
        displayNameBatcher.update(players, ServerPlayer::getUUID, TabListVariables::resolveDisplayName,
                Services.PLATFORM::refreshDisplayNames);
    }

    private void updatePeerSync(MinecraftServer server) {
        if (!TabListConfig.peerSync.enabled()) {
            return;
        }

        boolean starting = peerSync == null;
        if (starting) {
            peerSync = new PeerSync(TabListConfig.peerSync);
        }

        ticksSincePeerPublish++;
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        boolean publish = starting
                || ticksSincePeerPublish >= TabListConfig.peerSync.pollIntervalSeconds() * TICKS_PER_SECOND
                || !players.equals(peerViewers);
        if (!publish && ticksSincePeerPublish % TICKS_PER_SECOND != 0) {
            return;
        }

        peerViewers = List.copyOf(players);
        if (publish) {
            ticksSincePeerPublish = 0;
            peerSync.publish(peerViewers.stream().map(TabListUpdater::toPeerPlayer).toList());
        }
        virtualRoster.update(peerViewers, peerSync.snapshots());
    }

    private void stopPeerSync(MinecraftServer server) {
        if (peerSync == null) {
            return;
        }
        peerSync.close();
        peerSync = null;
        peerViewers = List.of();
        ticksSincePeerPublish = 0;
        virtualRoster.clear(server.getPlayerList().getPlayers());
    }

    private static PeerSnapshot.Player toPeerPlayer(ServerPlayer player) {
        GameProfile profile = player.getGameProfile();
        //? if >=1.21.9 {
        /*String name = profile.name();
        PropertyMap properties = profile.properties();
        *///?} else {
        String name = profile.getName();
        PropertyMap properties = profile.getProperties();
        //?}
        Property textures = properties.get("textures").stream().findFirst().orElse(null);
        return new PeerSnapshot.Player(player.getUUID(), name, TabListVariables.playerLevel(player.getUUID()),
                textures == null ? null : textures.value(),
                textures == null ? null : textures.signature(),
                TabListVariables.peerPrefix(player),
                TabListVariables.playtimeHours(player),
                TabListVariables.getPlayerRankTier(player));
    }

    private void updateAFKTracking(MinecraftServer server) {
        long now = System.currentTimeMillis();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID uuid = player.getUUID();
            double x = player.getX();
            double z = player.getZ();
            double yRot = player.getYRot();

            double[] lastPos = lastPlayerPositions.get(uuid);
            if (lastPos == null || lastPos[0] != x || lastPos[1] != z || lastPos[2] != yRot) {
                lastPlayerPositions.put(uuid, new double[]{x, z, yRot});
                lastActivityTime.put(uuid, now);
            } else if (!lastActivityTime.containsKey(uuid)) {
                lastActivityTime.put(uuid, now);
            }
        }
    }

    public boolean isPlayerAFK(ServerPlayer player) {
        if (!TabListConfig.afkEnabled) return false;
        Long lastActive = lastActivityTime.get(player.getUUID());
        if (lastActive == null) return false;
        return (System.currentTimeMillis() - lastActive) >= TabListConfig.afkTimeout * 1000L;
    }

    public void onPlayerChat(ServerPlayer player) {
        if (player != null) {
            lastActivityTime.put(player.getUUID(), System.currentTimeMillis());
        }
    }

    private void refreshPlayerTab(ServerPlayer player, String footerTip) {
        List<String> headerFrames = TabListConfig.headerFrames;
        List<String> footerFrames = TabListConfig.footerFrames;

        String headerTemplate = (headerFrames != null && !headerFrames.isEmpty())
                ? headerFrames.get(headerFrameIndex % headerFrames.size())
                : "";
        String footerTemplate = (footerFrames != null && !footerFrames.isEmpty())
                ? footerFrames.get(footerFrameIndex % footerFrames.size())
                : "";

        String header = TabListVariables.tablistChars(headerTemplate, player);
        String footer = TabListVariables.tablistChars(FooterTips.append(footerTemplate, footerTip), player);

        String combined = header + "\0" + footer;
        String previous = lastSentContent.put(player.getUUID(), combined);
        if (!combined.equals(previous)) {
            ClientboundTabListPacket packet =
                new ClientboundTabListPacket(
                    TabListVariables.parseColoredText(header),
                    TabListVariables.parseColoredText(footer)
                );
            player.connection.send(packet);
        }
    }

    void updateSorting(MinecraftServer server, Consumer<Collection<ServerPlayer>> chatNameRefresher) {
        String mode = TabListConfig.sortMode == null ? "NONE" : TabListConfig.sortMode.toUpperCase(Locale.ROOT);

        Scoreboard scoreboard = server.getScoreboard();
        if (!startupTeamCleanupDone) {
            SortingTeamCleanup.removeStaleTeams(scoreboard);
            startupTeamCleanupDone = true;
        }

        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        Map<UUID, Component> rankPrefixes = rankPrefixes(players);
        if ("NONE".equals(mode) && !needsPrefixTeams(scoreboard, players, rankPrefixes)) {
            removeUnusedSortingTeams(scoreboard, Set.of());
        } else {
            assignSortingTeams(scoreboard, players, "RANK".equals(mode), rankPrefixes);
        }
        refreshChatNames(scoreboard, players, rankPrefixes, chatNameRefresher);
    }

    private static Map<UUID, Component> rankPrefixes(List<ServerPlayer> players) {
        if (TabListConfig.rankGradients.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Component> prefixes = new HashMap<>();
        for (ServerPlayer player : players) {
            RankGradient gradient = TabListVariables.rankGradient(player);
            if (gradient != null) {
                prefixes.put(player.getUUID(), gradient.component());
            }
        }
        return prefixes;
    }

    private boolean needsPrefixTeams(Scoreboard scoreboard, List<ServerPlayer> players,
                                     Map<UUID, Component> rankPrefixes) {
        return !rankPrefixes.isEmpty() && players.stream().anyMatch(player ->
                rankPrefixes.containsKey(player.getUUID()) && !hasExternalTeam(scoreboard, playerName(player)));
    }

    // Everyone gets a team, not only prefixed players: clients list players without a team first.
    private void assignSortingTeams(Scoreboard scoreboard, List<ServerPlayer> players, boolean sortByRank,
                                    Map<UUID, Component> rankPrefixes) {
        int index = 0;
        Set<String> neededTeams = new HashSet<>();

        for (TeamMember member : sortedMembers(players, sortByRank, rankPrefixes)) {
            String playerName = member.name();
            if (hasExternalTeam(scoreboard, playerName)) {
                continue;
            }

            index++;
            String teamName = String.format(Locale.ROOT, "%s%05d", TEAM_PREFIX, index);
            PlayerTeam team = scoreboard.getPlayerTeam(teamName);
            while (team != null && !ownedSortingTeams.owns(teamName, team)) {
                teamName = String.format(Locale.ROOT, "%s%05d", TEAM_PREFIX, ++index);
                team = scoreboard.getPlayerTeam(teamName);
            }
            neededTeams.add(teamName);

            if (team == null) {
                team = scoreboard.addPlayerTeam(teamName);
                ownedSortingTeams.track(teamName, team);
            }

            // Every setter call broadcasts, even when the value stays the same.
            if (!member.prefix().equals(team.getPlayerPrefix())) {
                team.setPlayerPrefix(member.prefix());
            }

            // Remote players leave without a logout here, so drop everyone this team no longer belongs to.
            for (String teamPlayer : List.copyOf(team.getPlayers())) {
                if (!teamPlayer.equals(playerName)) {
                    scoreboard.removePlayerFromTeam(teamPlayer, team);
                }
            }

            PlayerTeam currentTeam = scoreboard.getPlayersTeam(playerName);
            if (currentTeam != team) {
                if (currentTeam != null) {
                    scoreboard.removePlayerFromTeam(playerName, currentTeam);
                }
                scoreboard.addPlayerToTeam(playerName, team);
            }
        }

        removeUnusedSortingTeams(scoreboard, neededTeams);
    }

    private List<TeamMember> sortedMembers(List<ServerPlayer> players, boolean sortByRank,
                                           Map<UUID, Component> rankPrefixes) {
        // Keyed by name because a name has one team, even when a peer still lists a player who is online here.
        Map<String, TeamMember> members = new LinkedHashMap<>();
        for (ServerPlayer player : players) {
            String name = playerName(player);
            int tier = sortByRank ? TabListVariables.getPlayerRankTier(player) : 0;
            members.put(name, new TeamMember(name, tier,
                    rankPrefixes.getOrDefault(player.getUUID(), Component.empty())));
        }
        if (sortByRank) {
            virtualRoster.rankTiers().forEach((name, tier) ->
                    members.putIfAbsent(name, new TeamMember(name, tier, Component.empty())));
        }

        Comparator<TeamMember> order = (left, right) ->
                RankOrder.compare(left.tier(), left.name(), right.tier(), right.name());
        return members.values().stream().sorted(order.thenComparing(TeamMember::name)).toList();
    }

    private void removeUnusedSortingTeams(Scoreboard scoreboard, Set<String> neededTeams) {
        for (PlayerTeam team : ownedSortingTeams.releaseUnused(neededTeams, scoreboard::getPlayerTeam)) {
            scoreboard.removePlayerTeam(team);
        }
    }

    private void refreshChatNames(Scoreboard scoreboard, List<ServerPlayer> players, Map<UUID, Component> rankPrefixes,
                                  Consumer<Collection<ServerPlayer>> chatNameRefresher) {
        if (rankPrefixes.isEmpty() && chatNames.isEmpty()) {
            return;
        }
        List<ServerPlayer> changedPlayers = new ArrayList<>();
        for (ServerPlayer player : players) {
            UUID uuid = player.getUUID();
            Component prefix = rankPrefixes.get(uuid);
            ChatName current = prefix == null ? null
                    : new ChatName(prefix, ownedTeam(scoreboard, playerName(player)) != null);
            ChatName previous = current == null ? chatNames.remove(uuid) : chatNames.put(uuid, current);
            if (!Objects.equals(previous, current)) {
                changedPlayers.add(player);
            }
        }
        if (!changedPlayers.isEmpty()) {
            chatNameRefresher.accept(changedPlayers);
        }
    }

    public boolean ownsTeam(ServerPlayer player) {
        return ownedTeam(player) != null;
    }

    public boolean teamShowsRank(ServerPlayer player, RankGradient gradient) {
        if (gradient == null) return false;
        // A remote team can still exist when the player joins locally, before the next sorting update.
        PlayerTeam team = ownedTeam(player);
        return team != null && team.getPlayerPrefix().equals(gradient.component());
    }

    private PlayerTeam ownedTeam(ServerPlayer player) {
        MinecraftServer server = server(player);
        return server == null ? null : ownedTeam(server.getScoreboard(), playerName(player));
    }

    private PlayerTeam ownedTeam(Scoreboard scoreboard, String playerName) {
        PlayerTeam team = scoreboard.getPlayersTeam(playerName);
        return team != null && ownedSortingTeams.owns(team.getName(), team) ? team : null;
    }

    private boolean hasExternalTeam(Scoreboard scoreboard, String playerName) {
        return scoreboard.getPlayersTeam(playerName) != null && ownedTeam(scoreboard, playerName) == null;
    }

    private static String playerName(ServerPlayer player) {
        //? if >=1.21.9 {
        /*return player.getGameProfile().name();
        *///?} else {
        return player.getGameProfile().getName();
        //?}
    }

    private static MinecraftServer server(ServerPlayer player) {
        //? if >=1.21.9 {
        /*return player.level().getServer();
        *///?} else {
        return player.getServer();
        //?}
    }

    public void onPlayerLogout(ServerPlayer player) {
        UUID uuid = player.getUUID();
        lastSentContent.remove(uuid);
        displayNameBatcher.remove(uuid);
        lastPlayerPositions.remove(uuid);
        lastActivityTime.remove(uuid);
        chatNames.remove(uuid);

        MinecraftServer server = server(player);
        if (server != null) {
            Scoreboard scoreboard = server.getScoreboard();
            String playerName = playerName(player);
            PlayerTeam team = ownedTeam(scoreboard, playerName);
            if (team != null) {
                scoreboard.removePlayerFromTeam(playerName, team);
                if (team.getPlayers().isEmpty()) {
                    PlayerTeam releasedTeam = ownedSortingTeams.release(team.getName(), team);
                    if (releasedTeam != null) {
                        scoreboard.removePlayerTeam(releasedTeam);
                    }
                }
            }
        }
    }

    private record ChatName(Component prefix, boolean ownedTeam) {
    }

    private record TeamMember(String name, int tier, Component prefix) {
    }
}
