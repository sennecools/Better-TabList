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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TabListUpdater {

    public static TabListUpdater INSTANCE;

    private static final String TEAM_PREFIX = "tl_";
    private static final int TICKS_PER_SECOND = 20;

    private int ticksSinceLastUpdate = 0;
    private final Map<UUID, String> lastSentContent = new ConcurrentHashMap<>();
    private final DisplayNameBatcher displayNameBatcher = new DisplayNameBatcher();
    private final OwnedTeamTracker<PlayerTeam> ownedSortingTeams = new OwnedTeamTracker<>();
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

        updateSorting(server);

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
        PropertyMap properties = profile.properties();*/
        //?} else {
        String name = profile.getName();
        PropertyMap properties = profile.getProperties();
        //?}
        Property textures = properties.get("textures").stream().findFirst().orElse(null);
        return new PeerSnapshot.Player(player.getUUID(), name, TabListVariables.playerLevel(player.getUUID()),
                textures == null ? null : textures.value(),
                textures == null ? null : textures.signature(),
                TabListVariables.peerPrefix(player),
                TabListVariables.playtimeHours(player));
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

    private void updateSorting(MinecraftServer server) {
        String mode = TabListConfig.sortMode;
        if (mode == null) {
            mode = "NONE";
        }
        mode = mode.toUpperCase(Locale.ROOT);

        Scoreboard scoreboard = server.getScoreboard();
        if (!startupTeamCleanupDone) {
            SortingTeamCleanup.removeStaleTeams(scoreboard);
            startupTeamCleanupDone = true;
        }

        if ("NONE".equals(mode)) {
            removeUnusedSortingTeams(scoreboard, Set.of());
            return;
        }

        List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());

        // Compute integration weights once per player, rather than on every comparison.
        Map<UUID, Integer> rankPowers = new HashMap<>();
        if ("RANK".equals(mode)) {
            for (ServerPlayer player : players) {
                rankPowers.put(player.getUUID(), TabListVariables.getPlayerRankPower(player));
            }
        }

        Comparator<ServerPlayer> comparator;
        //? if >=1.21.9 {
        /*if ("RANK".equals(mode)) {
            comparator = Comparator
                    .comparingInt((ServerPlayer p) -> rankPowers.get(p.getUUID()))
                    .reversed()
                    .thenComparing(p -> p.getGameProfile().name(), String.CASE_INSENSITIVE_ORDER);
        } else {
            comparator = Comparator.comparing(
                    p -> p.getGameProfile().name(), String.CASE_INSENSITIVE_ORDER);
        }*/
        //?} else {
        if ("RANK".equals(mode)) {
            comparator = Comparator
                    .comparingInt((ServerPlayer p) -> rankPowers.get(p.getUUID()))
                    .reversed()
                    .thenComparing(p -> p.getGameProfile().getName(), String.CASE_INSENSITIVE_ORDER);
        } else {
            comparator = Comparator.comparing(
                    p -> p.getGameProfile().getName(), String.CASE_INSENSITIVE_ORDER);
        }
        //?}

        players.sort(comparator);

        int index = 0;
        Set<String> neededTeams = new HashSet<>();

        for (ServerPlayer player : players) {
            //? if >=1.21.9 {
            /*String playerName = player.getGameProfile().name();*/
            //?} else {
            String playerName = player.getGameProfile().getName();
            //?}

            PlayerTeam currentTeam = scoreboard.getPlayersTeam(playerName);
            if (currentTeam != null && !ownedSortingTeams.owns(currentTeam.getName(), currentTeam)) {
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

            if (currentTeam != null && currentTeam.getName().equals(teamName)) {
                continue;
            }

            if (currentTeam != null) {
                scoreboard.removePlayerFromTeam(playerName, currentTeam);
            }

            if (team == null) {
                team = scoreboard.addPlayerTeam(teamName);
                ownedSortingTeams.track(teamName, team);
                team.setNameTagVisibility(PlayerTeam.Visibility.ALWAYS);
                team.setPlayerPrefix(Component.empty());
                team.setPlayerSuffix(Component.empty());
            }

            scoreboard.addPlayerToTeam(playerName, team);
        }

        removeUnusedSortingTeams(scoreboard, neededTeams);
    }

    private void removeUnusedSortingTeams(Scoreboard scoreboard, Set<String> neededTeams) {
        for (PlayerTeam team : ownedSortingTeams.releaseUnused(neededTeams, scoreboard::getPlayerTeam)) {
            scoreboard.removePlayerTeam(team);
        }
    }

    public void onPlayerLogout(ServerPlayer player) {
        UUID uuid = player.getUUID();
        lastSentContent.remove(uuid);
        displayNameBatcher.remove(uuid);
        lastPlayerPositions.remove(uuid);
        lastActivityTime.remove(uuid);

        //? if >=1.21.9 {
        /*MinecraftServer server = player.level().getServer();*/
        //?} else {
        MinecraftServer server = player.getServer();
        //?}
        if (server != null) {
            Scoreboard scoreboard = server.getScoreboard();
            //? if >=1.21.9 {
            /*String playerName = player.getGameProfile().name();*/
            //?} else {
            String playerName = player.getGameProfile().getName();
            //?}
            PlayerTeam team = scoreboard.getPlayersTeam(playerName);
            if (team != null && ownedSortingTeams.owns(team.getName(), team)) {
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
}
