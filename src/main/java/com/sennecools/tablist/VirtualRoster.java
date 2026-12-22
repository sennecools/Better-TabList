package com.sennecools.tablist;

import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

public final class VirtualRoster {

    private Map<UUID, Entry> roster = Map.of();
    private Set<Object> syncedConnections = Set.of();

    public void update(List<ServerPlayer> viewers, List<PeerSnapshot> snapshots) {
        sync(connections(viewers), snapshots, VirtualRoster::send);
    }

    public void clear(List<ServerPlayer> viewers) {
        reset(connections(viewers), VirtualRoster::send);
    }

    public int remoteCount() {
        return roster.size();
    }

    // Keyed on the connection: it survives a respawn but is replaced on relogin, exactly like the client's tab list.
    <C> void sync(List<C> connections, List<PeerSnapshot> snapshots, BiConsumer<List<C>, Delta> sender) {
        Map<UUID, Entry> next = entries(snapshots);
        Delta changes = Delta.between(roster, next);
        Delta everything = Delta.between(Map.of(), next);

        List<C> known = new ArrayList<>();
        List<C> fresh = new ArrayList<>();
        Set<Object> current = Collections.newSetFromMap(new IdentityHashMap<>());
        for (C connection : connections) {
            if (current.add(connection)) {
                (syncedConnections.contains(connection) ? known : fresh).add(connection);
            }
        }

        roster = next;
        syncedConnections = current;
        deliver(known, changes, sender);
        deliver(fresh, everything, sender);
    }

    <C> void reset(List<C> connections, BiConsumer<List<C>, Delta> sender) {
        List<C> known = connections.stream().filter(syncedConnections::contains).toList();
        Delta removal = Delta.between(roster, Map.of());
        roster = Map.of();
        syncedConnections = Set.of();
        deliver(known, removal, sender);
    }

    static UUID virtualId(String serverName, UUID playerId) {
        return UUID.nameUUIDFromBytes(("remote:" + serverName + ":" + playerId).getBytes(StandardCharsets.UTF_8));
    }

    private static Map<UUID, Entry> entries(List<PeerSnapshot> snapshots) {
        Map<UUID, Entry> entries = new LinkedHashMap<>();
        for (PeerSnapshot snapshot : snapshots) {
            for (PeerSnapshot.Player player : snapshot.players()) {
                UUID id = virtualId(snapshot.serverName(), player.uuid());
                entries.putIfAbsent(id, new Entry(id, snapshot.serverTag(), player.name()));
            }
        }
        return entries;
    }

    private static <C> void deliver(List<C> connections, Delta delta, BiConsumer<List<C>, Delta> sender) {
        if (!connections.isEmpty() && !delta.isEmpty()) {
            sender.accept(connections, delta);
        }
    }

    private static List<ServerGamePacketListenerImpl> connections(List<ServerPlayer> viewers) {
        return viewers.stream().map(viewer -> viewer.connection).toList();
    }

    private static void send(List<ServerGamePacketListenerImpl> connections, Delta delta) {
        List<Packet<?>> packets = VirtualRosterPackets.create(delta);
        for (ServerGamePacketListenerImpl connection : connections) {
            packets.forEach(connection::send);
        }
    }

    record Entry(UUID id, String tag, String name) {
    }

    record Delta(List<UUID> removed, List<Entry> added, List<Entry> retagged) {

        static Delta between(Map<UUID, Entry> previous, Map<UUID, Entry> next) {
            List<UUID> removed = new ArrayList<>();
            List<Entry> added = new ArrayList<>();
            List<Entry> retagged = new ArrayList<>();
            for (UUID id : previous.keySet()) {
                if (!next.containsKey(id)) {
                    removed.add(id);
                }
            }
            for (Entry entry : next.values()) {
                Entry old = previous.get(entry.id());
                if (old == null) {
                    added.add(entry);
                } else if (!old.name().equals(entry.name())) {
                    // Clients never replace the profile of a listed id, so a rename needs a remove and re-add.
                    removed.add(entry.id());
                    added.add(entry);
                } else if (!old.equals(entry)) {
                    retagged.add(entry);
                }
            }
            return new Delta(removed, added, retagged);
        }

        boolean isEmpty() {
            return removed.isEmpty() && added.isEmpty() && retagged.isEmpty();
        }
    }
}
