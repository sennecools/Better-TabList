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
import net.minecraft.server.network.ServerGamePacketListenerImpl;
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
    private static final int NAME_INTERVAL_TICKS = TICKS_PER_SECOND / 4;
    private static final int SORT_INTERVAL_TICKS = TICKS_PER_SECOND / 2;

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
    private final Map<UUID, PeerRow> peerRows = new HashMap<>();
    private List<PeerSnapshot.Player> publishedPlayers = List.of();
    private List<PeerSnapshot> appliedSnapshots = List.of();
    private List<ServerGamePacketListenerImpl> peerViewers = List.of();

    private final Map<UUID, double[]> lastPlayerPositions = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastActivityTime = new ConcurrentHashMap<>();

    public TabListUpdater() {
        INSTANCE = this;
    }

    public void resetState() {
        ServerMetricsResolver.reset();
        lastSentContent.clear();
        displayNameBatcher.clear();
        peerRows.clear();
        headerFrameIndex = 0;
        footerFrameIndex = 0;
        animationTickCounter = 0;
        ticksSinceLastUpdate = 0;
        footerTipsStartNanos = System.nanoTime();
    }

    public void onServerStopping(MinecraftServer server) {
        stopPeerSync(server);
        displayNameBatcher.clear();
        removeUnusedSortingTeams(server.getScoreboard(), Set.of());
        chatNames.clear();
        startupTeamCleanupDone = false;
    }

    public int remoteCount() {
        return virtualRoster.remoteCount();
    }

    public LiteralArgumentBuilder<CommandSourceStack> buildReloadCommand() {
        return Commands.literal("tablist")
                //? if >=1.21.11 {
                /*.requires(source -> source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))*/
                //?} else {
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

        ticksSinceLastUpdate++;
        boolean headerDue = ticksSinceLastUpdate >= TabListConfig.updateInterval / 50;
        if (headerDue) {
            ticksSinceLastUpdate = 0;
            ServerMetricsResolver.reset();
            advanceFrames();
        }

        // Names and order keep their own pace, so a slow or per-tick header does not delay or repeat that work.
        int tick = server.getTickCount();
        if (tick % NAME_INTERVAL_TICKS == 0) {
            refreshNames(server);
        }
        if (tick % SORT_INTERVAL_TICKS == 0) {
            updateSorting(server, Services.PLATFORM::refreshChatNames);
        }

        if (headerDue) {
            String footerTip = FooterTips.current(TabListConfig.footerTips, TabListConfig.tipIntervalSeconds,
                    System.nanoTime() - footerTipsStartNanos);
            server.getPlayerList().getPlayers().forEach(player -> refreshPlayerTab(player, footerTip));
        }
    }

    private void advanceFrames() {
        animationTickCounter++;
        if (animationTickCounter < TabListConfig.animationInterval) {
            return;
        }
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

    private void refreshNames(MinecraftServer server) {
        if (TabListConfig.afkEnabled) {
            updateAFKTracking(server);
        }
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        displayNameBatcher.update(players, ServerPlayer::getUUID,
                player -> new NameKey(player.connection, TabListVariables.nameInput(player), plateRgb(player)),
                Services.PLATFORM::refreshDisplayNames);
        updatePeerSync(players);
    }

    private void updatePeerSync(List<ServerPlayer> players) {
        if (!TabListConfig.peerSync.enabled()) {
            return;
        }
        if (peerSync == null) {
            peerSync = new PeerSync(TabListConfig.peerSync);
        }

        int columns = TabNameWidth.columns(players.size() + remoteCount());
        List<PeerSnapshot.Player> localPlayers = players.stream().map(player -> toPeerPlayer(player, columns)).toList();
        if (!localPlayers.equals(publishedPlayers)) {
            publishedPlayers = localPlayers;
            peerSync.publish(localPlayers);
        }

        List<PeerSnapshot> snapshots = peerSync.snapshots();
        List<ServerGamePacketListenerImpl> viewers = players.stream().map(player -> player.connection).toList();
        if (!viewers.equals(peerViewers) || !snapshots.equals(appliedSnapshots)) {
            virtualRoster.update(players, snapshots);
        }
        peerViewers = viewers;
        appliedSnapshots = snapshots;
    }

    private void stopPeerSync(MinecraftServer server) {
        if (peerSync == null) {
            return;
        }
        peerSync.close();
        peerSync = null;
        peerRows.clear();
        publishedPlayers = List.of();
        appliedSnapshots = List.of();
        peerViewers = List.of();
        virtualRoster.clear(server.getPlayerList().getPlayers());
    }

    /** Reuses the previous row, including its rendered name, until something linked servers show has changed. */
    private PeerSnapshot.Player toPeerPlayer(ServerPlayer player, int columns) {
        GameProfile profile = player.getGameProfile();
        //? if >=1.21.9 {
        /*String name = profile.name();
        PropertyMap properties = profile.properties();*/
        //?} else {
        String name = profile.getName();
        PropertyMap properties = profile.getProperties();
        //?}
        Property textures = properties.get("textures").stream().findFirst().orElse(null);
        PeerSnapshot.Player plain = new PeerSnapshot.Player(player.getUUID(), name,
                TabListVariables.playerLevel(player.getUUID()),
                textures == null ? null : textures.value(),
                textures == null ? null : textures.signature(),
                TabListVariables.peerPrefix(player),
                TabListVariables.playtimeHours(player),
                TabListVariables.getPlayerRankTier(player));
        NameCosmetics cosmetics = BetterLevelingIntegration.cosmetics(player.getUUID());
        String nickname = FTBEssentialsIntegration.nickname(player);
        // Only a title or nickname is ever shortened, so other rows ignore a change in the number of columns.
        boolean canShorten = !cosmetics.title().isEmpty() || !nickname.isEmpty();
        // The local input knows the title colors; the rest still counts when the local format leaves out {name}.
        PeerNameKey key = new PeerNameKey(displayNameBatcher.input(player.getUUID()), cosmetics, nickname,
                canShorten ? columns : 1);

        PeerRow previous = peerRows.get(player.getUUID());
        if (previous != null && previous.plain().equals(plain) && previous.key().equals(key)) {
            return previous.styled();
        }
        PeerSnapshot.Player styled = new PeerSnapshot.Player(plain.uuid(), plain.name(), plain.level(),
                plain.textureValue(), plain.textureSignature(), plain.prefix(), plain.playtimeHours(),
                plain.rankTier(), TabListVariables.peerName(player), TabListVariables.peerPlate(player));
        peerRows.put(player.getUUID(), new PeerRow(plain, key, styled));
        return styled;
    }

    private static List<Integer> plateRgb(ServerPlayer player) {
        return TabListConfig.showCosmetics
                ? BetterLevelingIntegration.cosmetics(player.getUUID()).plateRgb() : List.of();
    }

    /** Includes the connection, so a returning player is always sent again. */
    private record NameKey(ServerGamePacketListenerImpl connection, TabNameRenderer.Input input,
                           List<Integer> plateRgb) {
    }

    private record PeerNameKey(Object localName, NameCosmetics cosmetics, String nickname, int columns) {
    }

    private record PeerRow(PeerSnapshot.Player plain, PeerNameKey key, PeerSnapshot.Player styled) {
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
        /*return player.getGameProfile().name();*/
        //?} else {
        return player.getGameProfile().getName();
        //?}
    }

    private static MinecraftServer server(ServerPlayer player) {
        //? if >=1.21.9 {
        /*return player.level().getServer();*/
        //?} else {
        return player.getServer();
        //?}
    }

    public void onPlayerLogout(ServerPlayer player) {
        UUID uuid = player.getUUID();
        lastSentContent.remove(uuid);
        displayNameBatcher.remove(uuid);
        peerRows.remove(uuid);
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
