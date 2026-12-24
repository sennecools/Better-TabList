//? if fabric {
package com.sennecools.tablist;

import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import com.sennecools.tablist.VirtualRoster.Delta;
import com.sennecools.tablist.VirtualRoster.Entry;
import com.sennecools.tablist.VirtualRoster.Skin;
import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class VirtualRosterPacketsTest {

    private static final Entry ALEX = entry("Lobby", "Alex", "", 0, null);
    private static final Entry LONG_NAME = entry("Lobby", "ANameLongerThanSixteen", "", 0, null);
    private static final Skin SKIN = new Skin("dGV4dHVyZXM=", "c2lnbmF0dXJl");
    private static final Entry ADMIN = entry("Lobby", "Sam", "\u00A7c[Admin]", 42, SKIN);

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
        assertEquals("[Lobby] Alex  0h", entry.displayName().getString());
        assertEquals(VirtualRosterPackets.displayName(ALEX), entry.displayName());
    }

    @Test
    void preservesAlreadyBracketedServerTags() {
        Entry entry = entry("[Mons]", "Alex", "", 0, null);
        assertEquals("[Mons] Alex  0h", VirtualRosterPackets.displayName(entry).getString());
    }

    @Test
    void rendersTagPrefixNameAndPlaytimeInTheirOwnColors() {
        Component name = VirtualRosterPackets.displayName(ADMIN);

        assertEquals("[Lobby] [Admin] Sam  42h", name.getString());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.DARK_GRAY), colorOf(name, "[Lobby] "));
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.RED), colorOf(name, "[Admin]"));
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.WHITE), colorOf(name, "Sam"));
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GRAY), colorOf(name, "  42h"));
    }

    @Test
    void prefixFormattingDoesNotLeakIntoTheName() {
        Component name = VirtualRosterPackets.displayName(entry("Lobby", "Sam", "\u00A7c\u00A7lAdmin", 0, null));

        assertTrue(styleOf(name, "Admin").isBold());
        assertFalse(styleOf(name, "Sam").isBold());
    }

    @Test
    void leavesNoGapForAPrefixWithoutVisibleText() {
        assertEquals("[Lobby] Sam  7h",
                VirtualRosterPackets.displayName(entry("Lobby", "Sam", "\u00A77", 7, null)).getString());
    }

    @Test
    void addsTheSignedTexturesToTheProfile() {
        ClientboundPlayerInfoUpdatePacket packet = updatePacket(new Delta(List.of(), List.of(ADMIN, ALEX), List.of()));

        assertEquals(List.of(new Property("textures", SKIN.value(), SKIN.signature())),
                List.copyOf(profileProperties(packet.entries().get(0)).get("textures")));
        assertTrue(profileProperties(packet.entries().get(1)).isEmpty());
    }

    @Test
    void acceptsTexturesAtTheProtocolLimits() {
        Skin largest = new Skin("v".repeat(32767), "s".repeat(1024));
        ClientboundPlayerInfoUpdatePacket packet = updatePacket(
                new Delta(List.of(), List.of(entry("Lobby", "Sam", "", 0, largest)), List.of()));

        assertEquals(List.of(new Property("textures", largest.value(), largest.signature())),
                List.copyOf(profileProperties(packet.entries().get(0)).get("textures")));
    }

    @Test
    void shortensOnlyTheProfileNameToTheProtocolLimit() {
        ClientboundPlayerInfoUpdatePacket packet = updatePacket(new Delta(List.of(), List.of(LONG_NAME), List.of()));

        ClientboundPlayerInfoUpdatePacket.Entry entry = packet.entries().get(0);
        assertEquals("ANameLongerThanS", profileName(entry));
        assertEquals("[Lobby] ANameLongerThanSixteen  0h", entry.displayName().getString());
    }

    @Test
    void sendsOnlyTheDisplayNameForALabelChange() {
        ClientboundPlayerInfoUpdatePacket packet = updatePacket(new Delta(List.of(), List.of(), List.of(ALEX)));

        assertEquals(EnumSet.of(Action.UPDATE_DISPLAY_NAME), packet.actions());
        assertEquals("[Lobby] Alex  0h", packet.entries().get(0).displayName().getString());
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
                updatePacket(new Delta(List.of(), List.of(ALEX, LONG_NAME, ADMIN), List.of()));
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

    private static Entry entry(String tag, String name, String prefix, int playtimeHours, Skin skin) {
        return new Entry(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)),
                tag, name, prefix, playtimeHours, skin);
    }

    private static TextColor colorOf(Component component, String text) {
        return styleOf(component, text).getColor();
    }

    private static Style styleOf(Component component, String text) {
        return toFlatList(component, Style.EMPTY).stream()
                .filter(part -> part.getString().equals(text)).findFirst().orElseThrow().getStyle();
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
        /*return entry.profile().name();
        *///?} else {
        return entry.profile().getName();
        //?}
    }

    private static PropertyMap profileProperties(ClientboundPlayerInfoUpdatePacket.Entry entry) {
        //? if >=1.21.9 {
        /*return entry.profile().properties();
        *///?} else {
        return entry.profile().getProperties();
        //?}
    }

    public static List<Component> toFlatList(Component component, Style base) {
        List<Component> list = new ArrayList<>();
        //? if >=26.4 {
        /*component.visitUnbounded((style, text) -> {
            *///?} else {
            component.visit((style, text) -> {
            //?}
            if (!text.isEmpty()) list.add(Component.literal(text).withStyle(style));
            return Optional.empty();
        }, base);
        return list;
    }
}
//?}
