package com.sennecools.tablist;

import com.sennecools.tablist.VirtualRoster.Delta;
import com.sennecools.tablist.VirtualRoster.Entry;
import com.sennecools.tablist.VirtualRoster.Skin;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class VirtualRosterTest {

    private static final UUID ALEX = new UUID(0, 1);
    private static final UUID SAM = new UUID(0, 2);

    private final VirtualRoster roster = new VirtualRoster();
    private final List<Sent> sent = new ArrayList<>();
    private final Object viewer = new Object();

    @Test
    void addsEveryRemotePlayerForANewViewer() {
        sync(List.of(viewer), peer("lobby", "L", player(ALEX, "Alex"), player(SAM, "Sam")));

        assertSent(new Sent(List.of(viewer), new Delta(List.of(),
                List.of(entry("lobby", "L", ALEX, "Alex"), entry("lobby", "L", SAM, "Sam")), List.of())));
        assertEquals(2, roster.remoteCount());
    }

    @Test
    void sendsNothingWhenNothingVisibleChanged() {
        sync(List.of(viewer), peer("lobby", "L", player(ALEX, "Alex")));
        sent.clear();

        sync(List.of(viewer), peer("lobby", "L", new PeerSnapshot.Player(ALEX, "Alex", 50)));

        assertSent();
    }

    @Test
    void sendsNothingForAnEmptyRoster() {
        sync(List.of(viewer));

        assertSent();
        assertEquals(0, roster.remoteCount());
    }

    @Test
    void removesOnlyThePlayerWhoLeft() {
        sync(List.of(viewer), peer("lobby", "L", player(ALEX, "Alex"), player(SAM, "Sam")));
        sent.clear();

        sync(List.of(viewer), peer("lobby", "L", player(SAM, "Sam")));

        assertSent(new Sent(List.of(viewer), removal(VirtualRoster.virtualId("lobby", ALEX))));
        assertEquals(1, roster.remoteCount());
    }

    @Test
    void removesAllPlayersOfAnOfflineServer() {
        PeerSnapshot survival = peer("survival", "S", player(SAM, "Sam"));
        sync(List.of(viewer), peer("lobby", "L", player(ALEX, "Alex")), survival);
        sent.clear();

        sync(List.of(viewer), survival);

        assertSent(new Sent(List.of(viewer), removal(VirtualRoster.virtualId("lobby", ALEX))));
    }

    @Test
    void movesAPlayerBetweenServers() {
        sync(List.of(viewer), peer("lobby", "L", player(ALEX, "Alex")));
        sent.clear();

        sync(List.of(viewer), peer("survival", "S", player(ALEX, "Alex")));

        assertSent(new Sent(List.of(viewer), new Delta(List.of(VirtualRoster.virtualId("lobby", ALEX)),
                List.of(entry("survival", "S", ALEX, "Alex")), List.of())));
    }

    @Test
    void updatesOnlyTheDisplayNameWhenTheTagChanges() {
        sync(List.of(viewer), peer("lobby", "L", player(ALEX, "Alex")));
        sent.clear();

        sync(List.of(viewer), peer("lobby", "Hub", player(ALEX, "Alex")));

        assertSent(new Sent(List.of(viewer),
                new Delta(List.of(), List.of(), List.of(entry("lobby", "Hub", ALEX, "Alex")))));
    }

    @Test
    void updatesOnlyTheDisplayNameWhenThePrefixOrPlaytimeChanges() {
        sync(List.of(viewer), peer("lobby", "L", player("value", "signature", "Member", 1)));
        sent.clear();

        PeerSnapshot.Player promoted = player("value", "signature", "Admin", 1);
        PeerSnapshot.Player veteran = player("value", "signature", "Admin", 2);
        sync(List.of(viewer), peer("lobby", "L", promoted));
        sync(List.of(viewer), peer("lobby", "L", veteran));

        assertSent(new Sent(List.of(viewer), new Delta(List.of(), List.of(), List.of(entry(promoted)))),
                new Sent(List.of(viewer), new Delta(List.of(), List.of(), List.of(entry(veteran)))));
    }

    @Test
    void readdsAPlayerWhoseSkinAppearsChangesOrDisappears() {
        PeerSnapshot.Player plain = player(ALEX, "Alex");
        PeerSnapshot.Player first = player("value", "signature", "", 0);
        PeerSnapshot.Player second = player("other", "signature", "", 0);
        sync(List.of(viewer), peer("lobby", "L", plain));
        sent.clear();

        sync(List.of(viewer), peer("lobby", "L", first));
        sync(List.of(viewer), peer("lobby", "L", second));
        sync(List.of(viewer), peer("lobby", "L", plain));

        List<UUID> removed = List.of(VirtualRoster.virtualId("lobby", ALEX));
        assertSent(new Sent(List.of(viewer), new Delta(removed, List.of(entry(first)), List.of())),
                new Sent(List.of(viewer), new Delta(removed, List.of(entry(second)), List.of())),
                new Sent(List.of(viewer), new Delta(removed, List.of(entry(plain)), List.of())));
    }

    @Test
    void dropsSkinsAClientCannotUse() {
        assertEquals(new Skin("v", "s"), Skin.of("v", "s"));
        assertEquals(new Skin("v".repeat(32767), "s".repeat(1024)), Skin.of("v".repeat(32767), "s".repeat(1024)));
        assertNull(Skin.of(null, null));
        assertNull(Skin.of("v", null));
        assertNull(Skin.of("v", ""));
        assertNull(Skin.of("", "s"));
        assertNull(Skin.of("v".repeat(32768), "s"));
        assertNull(Skin.of("v", "s".repeat(1025)));
    }

    @Test
    void readdsARenamedPlayer() {
        sync(List.of(viewer), peer("lobby", "L", player(ALEX, "Alex")));
        sent.clear();

        sync(List.of(viewer), peer("lobby", "L", player(ALEX, "Alexa")));

        assertSent(new Sent(List.of(viewer), new Delta(List.of(VirtualRoster.virtualId("lobby", ALEX)),
                List.of(entry("lobby", "L", ALEX, "Alexa")), List.of())));
    }

    @Test
    void sendsTheFullRosterToAJoiningViewerAndOnlyChangesToTheRest() {
        sync(List.of(viewer), peer("lobby", "L", player(ALEX, "Alex")));
        sent.clear();
        Object joining = new Object();

        sync(List.of(viewer, joining), peer("lobby", "L", player(ALEX, "Alex"), player(SAM, "Sam")));

        Entry alex = entry("lobby", "L", ALEX, "Alex");
        Entry sam = entry("lobby", "L", SAM, "Sam");
        assertSent(new Sent(List.of(viewer), new Delta(List.of(), List.of(sam), List.of())),
                new Sent(List.of(joining), new Delta(List.of(), List.of(alex, sam), List.of())));
    }

    @Test
    void resendsTheRosterAfterARelogBetweenUpdates() {
        PeerSnapshot lobby = peer("lobby", "L", player(ALEX, "Alex"));
        sync(List.of(viewer), lobby);
        sent.clear();
        Object relogged = new Object();

        sync(List.of(relogged), lobby);

        assertSent(new Sent(List.of(relogged),
                new Delta(List.of(), List.of(entry("lobby", "L", ALEX, "Alex")), List.of())));
    }

    @Test
    void tracksTheRosterWithoutViewers() {
        PeerSnapshot lobby = peer("lobby", "L", player(ALEX, "Alex"));
        sync(List.of(), lobby);

        assertSent();
        assertEquals(1, roster.remoteCount());
    }

    @Test
    void ignoresDuplicatePlayersOfOneServer() {
        sync(List.of(viewer), peer("lobby", "L", player(ALEX, "Alex"), player(ALEX, "Alex")));

        assertEquals(1, roster.remoteCount());
        assertEquals(1, sent.get(0).delta().added().size());
    }

    @Test
    void clearRemovesTheRosterFromSyncedViewersOnly() {
        PeerSnapshot lobby = peer("lobby", "L", player(ALEX, "Alex"));
        sync(List.of(viewer), lobby);
        sent.clear();

        roster.reset(List.of(viewer, new Object()), this::record);

        assertSent(new Sent(List.of(viewer), removal(VirtualRoster.virtualId("lobby", ALEX))));
        assertEquals(0, roster.remoteCount());
    }

    @Test
    void updateAfterClearSendsTheRosterAgain() {
        PeerSnapshot lobby = peer("lobby", "L", player(ALEX, "Alex"));
        sync(List.of(viewer), lobby);
        roster.reset(List.of(viewer), this::record);
        sent.clear();

        sync(List.of(viewer), lobby);

        assertSent(new Sent(List.of(viewer),
                new Delta(List.of(), List.of(entry("lobby", "L", ALEX, "Alex")), List.of())));
    }

    @Test
    void virtualIdsDifferFromTheRealIdAndPerServer() {
        UUID lobby = VirtualRoster.virtualId("lobby", ALEX);

        assertNotEquals(ALEX, lobby);
        assertNotEquals(VirtualRoster.virtualId("survival", ALEX), lobby);
        assertEquals(lobby, VirtualRoster.virtualId("lobby", ALEX));
    }

    private void sync(List<Object> viewers, PeerSnapshot... snapshots) {
        roster.sync(viewers, List.of(snapshots), this::record);
    }

    private void record(List<Object> viewers, Delta delta) {
        sent.add(new Sent(viewers, delta));
    }

    private void assertSent(Sent... expected) {
        assertEquals(List.of(expected), sent);
    }

    private static Delta removal(UUID... ids) {
        return new Delta(List.of(ids), List.of(), List.of());
    }

    private static Entry entry(String server, String tag, UUID playerId, String name) {
        return Entry.of(VirtualRoster.virtualId(server, playerId), tag, player(playerId, name));
    }

    private static Entry entry(PeerSnapshot.Player player) {
        return Entry.of(VirtualRoster.virtualId("lobby", player.uuid()), "L", player);
    }

    private static PeerSnapshot peer(String server, String tag, PeerSnapshot.Player... players) {
        return new PeerSnapshot(server, tag, List.of(players));
    }

    private static PeerSnapshot.Player player(UUID uuid, String name) {
        return new PeerSnapshot.Player(uuid, name, 1);
    }

    private static PeerSnapshot.Player player(String texture, String signature, String prefix, int playtimeHours) {
        return new PeerSnapshot.Player(ALEX, "Alex", 1, texture, signature, prefix, playtimeHours);
    }

    private record Sent(List<Object> viewers, Delta delta) {
    }
}
