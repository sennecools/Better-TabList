//? if fabric {
package com.sennecools.tablist;

import com.google.gson.Gson;
import com.sennecools.tablist.VirtualRoster.Delta;
import com.sennecools.tablist.VirtualRoster.Entry;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class VirtualRosterPlateTest {

    private static final String MARKER = "ff0000:0000ff:Sam";
    private static final String INSERTION = "betterleveling:plate:" + MARKER;

    /** The row exactly as Better-TabList 1.11.1 reads and writes it. */
    private record Row1111(UUID uuid, String name, int level, String textureValue, String textureSignature,
                           String prefix, int playtimeHours, Integer rankTier, String styledName) {
    }

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void marksOnlyTheShownNameAndSurvivesTheNetworkCodec() {
        ClientboundPlayerInfoUpdatePacket packet = (ClientboundPlayerInfoUpdatePacket) VirtualRosterPackets
                .create(new Delta(List.of(), List.of(entry(player(MARKER))), List.of())).get(0);
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);

        ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.encode(buffer, packet);
        Component received = ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.decode(buffer)
                .entries().get(0).displayName();

        assertEquals("[Lobby] [Admin] Sam  42h", received.getString());
        assertEquals("Sam", marked(received));
    }

    @Test
    void leavesTheRowUnmarkedWithoutAUsablePlate() {
        for (String unusable : new String[]{null, "", "Sam", "FF0000:0000ff:Sam", "ff0000:0000ff:\u00A7cSam",
                "ff0000:0000ff:Sam\n"}) {
            PeerSnapshot.Player player = player(unusable);

            assertNull(player.plate());
            assertEquals("", marked(VirtualRosterPackets.displayName(entry(player))));
        }
    }

    @Test
    void readsRowsFromA1111PeerWithoutAPlate() {
        Gson gson = new Gson();
        Row1111 old = new Row1111(new UUID(0, 1), "Sam", 1, null, null, "\u00A7c[Admin]", 42, 3, "\u00A7bSam");

        PeerSnapshot.Player read = gson.fromJson(gson.toJson(old), PeerSnapshot.Player.class);

        assertNull(read.plate());
        assertEquals("\u00A7bSam", read.styledName());
        assertEquals("[Lobby] [Admin] Sam  42h", VirtualRosterPackets.displayName(entry(read)).getString());
    }

    @Test
    void isStillReadableByA1111Peer() {
        Gson gson = new Gson();

        Row1111 read = gson.fromJson(gson.toJson(player(MARKER)), Row1111.class);

        assertEquals(new Row1111(new UUID(0, 1), "Sam", 1, null, null, "\u00A7c[Admin]", 42, 3, null), read);
        assertFalse(gson.toJson(player(null)).contains("plate"));
        assertEquals(player(MARKER), gson.fromJson(gson.toJson(player(MARKER)), PeerSnapshot.Player.class));
    }

    @Test
    void plateChangeRelabelsTheSameVirtualProfile() {
        VirtualRoster roster = new VirtualRoster();
        List<Object> viewers = List.of(new Object());
        List<Delta> sent = new ArrayList<>();

        roster.sync(viewers, lobby(player(null)), (connections, delta) -> sent.add(delta));
        roster.sync(viewers, lobby(player(MARKER)), (connections, delta) -> sent.add(delta));

        assertEquals(new Delta(List.of(), List.of(), List.of(entry(player(MARKER)))), sent.get(1));
    }

    private static String marked(Component component) {
        StringBuilder text = new StringBuilder();
        component.visit((style, part) -> {
            if (INSERTION.equals(style.getInsertion())) {
                text.append(part);
            }
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return text.toString();
    }

    private static PeerSnapshot.Player player(String plate) {
        return new PeerSnapshot.Player(new UUID(0, 1), "Sam", 1, null, null, "\u00A7c[Admin]", 42, 3, null, plate);
    }

    private static Entry entry(PeerSnapshot.Player player) {
        return Entry.of(VirtualRoster.virtualId("lobby", player.uuid()), "Lobby", player);
    }

    private static List<PeerSnapshot> lobby(PeerSnapshot.Player player) {
        return List.of(new PeerSnapshot("lobby", "Lobby", List.of(player)));
    }
}
//?}
