//? if fabric {
package com.sennecools.tablist;

import com.sennecools.tablist.VirtualRoster.Delta;
import com.sennecools.tablist.VirtualRoster.Entry;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class VirtualRosterPacketsTest {

    private static final Entry ALEX = new Entry(new UUID(1, 1), "Lobby", "Alex");
    private static final Entry LONG_NAME = new Entry(new UUID(1, 2), "Lobby", "ANameLongerThanSixteen");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void addsListedPlayersWithATaggedDisplayName() {
        ClientboundPlayerInfoUpdatePacket packet = updatePacket(new Delta(List.of(), List.of(ALEX), List.of()));

        assertEquals(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED, Action.UPDATE_DISPLAY_NAME), packet.actions());
        ClientboundPlayerInfoUpdatePacket.Entry entry = packet.entries().get(0);
        assertEquals(ALEX.id(), entry.profileId());
        assertEquals("Alex", profileName(entry));
        assertTrue(entry.listed());
        assertEquals("[Lobby] Alex", entry.displayName().getString());
        assertEquals(VirtualRosterPackets.displayName(ALEX), entry.displayName());
    }

    @Test
    void preservesAlreadyBracketedServerTags() {
        Entry entry = new Entry(ALEX.id(), "[Mons]", "Alex");
        assertEquals("[Mons] Alex", VirtualRosterPackets.displayName(entry).getString());
    }

    @Test
    void shortensOnlyTheProfileNameToTheProtocolLimit() {
        ClientboundPlayerInfoUpdatePacket packet = updatePacket(new Delta(List.of(), List.of(LONG_NAME), List.of()));

        ClientboundPlayerInfoUpdatePacket.Entry entry = packet.entries().get(0);
        assertEquals("ANameLongerThanS", profileName(entry));
        assertEquals("[Lobby] ANameLongerThanSixteen", entry.displayName().getString());
    }

    @Test
    void sendsOnlyTheDisplayNameForATagChange() {
        ClientboundPlayerInfoUpdatePacket packet = updatePacket(new Delta(List.of(), List.of(), List.of(ALEX)));

        assertEquals(EnumSet.of(Action.UPDATE_DISPLAY_NAME), packet.actions());
        assertEquals("[Lobby] Alex", packet.entries().get(0).displayName().getString());
    }

    @Test
    void removesBeforeAdding() {
        List<Packet<?>> packets = VirtualRosterPackets.create(new Delta(List.of(ALEX.id()), List.of(ALEX), List.of()));

        assertEquals(2, packets.size());
        assertEquals(List.of(ALEX.id()),
                assertInstanceOf(ClientboundPlayerInfoRemovePacket.class, packets.get(0)).profileIds());
        assertInstanceOf(ClientboundPlayerInfoUpdatePacket.class, packets.get(1));
    }

    @Test
    void survivesTheNetworkCodec() {
        ClientboundPlayerInfoUpdatePacket packet =
                updatePacket(new Delta(List.of(), List.of(ALEX, LONG_NAME), List.of()));
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);

        ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.encode(buffer, packet);
        ClientboundPlayerInfoUpdatePacket received = ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.decode(buffer);

        assertEquals(0, buffer.readableBytes());
        assertEquals(packet.actions(), received.actions());
        assertEquals(packet.entries(), received.entries());
    }

    @Test
    void respawnKeepsTheRosterAndRelogResendsIt() {
        VirtualRoster roster = new VirtualRoster();
        List<PeerSnapshot> snapshots = List.of(new PeerSnapshot("lobby", "Lobby",
                List.of(new PeerSnapshot.Player(new UUID(0, 1), "Alex", 1))));
        ServerGamePacketListenerImpl connection = mock(ServerGamePacketListenerImpl.class);
        ServerGamePacketListenerImpl relogged = mock(ServerGamePacketListenerImpl.class);

        roster.update(List.of(viewer(connection)), snapshots);
        roster.update(List.of(viewer(connection)), snapshots);
        roster.update(List.of(viewer(relogged)), snapshots);
        verify(connection, times(1)).send(any(ClientboundPlayerInfoUpdatePacket.class));
        verify(relogged, times(1)).send(any(ClientboundPlayerInfoUpdatePacket.class));

        roster.clear(List.of(viewer(relogged)));
        verify(relogged, times(1)).send(any(ClientboundPlayerInfoRemovePacket.class));
        assertEquals(0, roster.remoteCount());
    }

    private static ServerPlayer viewer(ServerGamePacketListenerImpl connection) {
        ServerPlayer viewer = mock(ServerPlayer.class);
        viewer.connection = connection;
        return viewer;
    }

    private static ClientboundPlayerInfoUpdatePacket updatePacket(Delta delta) {
        List<Packet<?>> packets = VirtualRosterPackets.create(delta);
        assertEquals(1, packets.size());
        return assertInstanceOf(ClientboundPlayerInfoUpdatePacket.class, packets.get(0));
    }

    private static String profileName(ClientboundPlayerInfoUpdatePacket.Entry entry) {
        //? if >=1.21.9 {
        /*return entry.profile().name();*/
        //?} else {
        return entry.profile().getName();
        //?}
    }
}
//?}
