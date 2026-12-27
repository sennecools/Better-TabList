//? if fabric {
package com.sennecools.tablist;

import com.google.gson.Gson;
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
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    @Test
    void rendersTheStyledNameBetweenThePrefixAndPlaytime() {
        Component name = VirtualRosterPackets.displayName(entry(styled(
                "\u00A76\u265B\u00A7r \u00A77Mythic\u00A7r " + hex("ff0000") + "S" + hex("00ff00") + "a" + hex("0000ff") + "m")));

        assertEquals("[Lobby] [Admin] \u265B Mythic Sam  42h", name.getString());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.DARK_GRAY), colorOf(name, "[Lobby] "));
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.RED), colorOf(name, "[Admin]"));
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GOLD), colorOf(name, "\u265B"));
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GRAY), colorOf(name, "Mythic"));
        assertEquals(TextColor.fromRgb(0xFF0000), colorOf(name, "S"));
        assertEquals(TextColor.fromRgb(0x00FF00), colorOf(name, "a"));
        assertEquals(TextColor.fromRgb(0x0000FF), colorOf(name, "m"));
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GRAY), colorOf(name, "  42h"));
    }

    @Test
    void styledNameReplacesThePlainNameInsteadOfRepeatingIt() {
        assertEquals("[Lobby] [Admin] Sammy  42h",
                VirtualRosterPackets.displayName(entry(styled("\u00A7bSammy"))).getString());
    }

    @Test
    void styledNameFormattingStaysInsideTheName() {
        Component name = VirtualRosterPackets.displayName(entry(styled("\u00A7lMythic\u00A7r Sam \u00A7k\u00A7n!")));

        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.WHITE), colorOf(name, " Sam "));
        assertTrue(styleOf(name, "Mythic").isBold());
        assertFalse(styleOf(name, "  42h").isBold());
        assertFalse(styleOf(name, "  42h").isObfuscated());
        assertFalse(styleOf(name, "  42h").isUnderlined());
    }

    @Test
    void styledNameIsNotReadAsATemplate() {
        String text = "&c<gradient:#ff0000:#0000ff>{player}</gradient> %player:name%";

        assertEquals("[Lobby] [Admin] " + text + "  42h",
                VirtualRosterPackets.displayName(entry(styled(text))).getString());
    }

    @Test
    void readsRowsFromPeersWithAndWithoutAStyledName() {
        String old = "{\"uuid\":\"00000000-0000-0000-0000-000000000001\",\"name\":\"Sam\",\"level\":1,"
                + "\"prefix\":\"\u00A7c[Admin]\",\"playtimeHours\":42,\"rankTier\":3";
        PeerSnapshot.Player legacy = new Gson().fromJson(old + "}", PeerSnapshot.Player.class);
        PeerSnapshot.Player current = new Gson().fromJson(old + ",\"styledName\":\"\u00A7bSammy\"}",
                PeerSnapshot.Player.class);

        assertNull(legacy.styledName());
        assertEquals(new PeerSnapshot.Player(new UUID(0, 1), "Sam", 1, null, null, "\u00A7c[Admin]", 42, 3), legacy);
        assertEquals("[Lobby] [Admin] Sam  42h", VirtualRosterPackets.displayName(entry(legacy)).getString());
        assertEquals(styled("\u00A7bSammy"), current);
        assertEquals("[Lobby] [Admin] Sammy  42h", VirtualRosterPackets.displayName(entry(current)).getString());
    }

    @Test
    void omitsAnAbsentStyledNameFromTheWire() {
        Gson gson = new Gson();

        assertFalse(gson.toJson(styled(null)).contains("styledName"));
        assertEquals(styled("\u00A7bSammy"), gson.fromJson(gson.toJson(styled("\u00A7bSammy")), PeerSnapshot.Player.class));
    }

    @Test
    void olderConstructorsHaveNoStyledName() {
        UUID id = new UUID(0, 1);

        assertNull(new PeerSnapshot.Player(id, "Sam", 1).styledName());
        assertNull(new PeerSnapshot.Player(id, "Sam", 1, null, null, "", 0).styledName());
        assertNull(new PeerSnapshot.Player(id, "Sam", 1, null, null, "", 0, 3).styledName());
    }

    @Test
    void fallsBackToThePlainNameForAnUnusableStyledName() {
        for (String unusable : List.of("", "  ", "\u00A7b", hex("ff0000") + " ", "Sam\nAdmin", "Sam\u0000",
                "W".repeat(PeerSnapshot.Player.MAX_STYLED_NAME_TEXT + 1),
                "\u00A7l".repeat(PeerSnapshot.Player.MAX_STYLED_NAME_LENGTH) + "Sam")) {
            PeerSnapshot.Player player = styled(unusable);

            assertNull(player.styledName());
            assertEquals("[Lobby] [Admin] Sam  42h", VirtualRosterPackets.displayName(entry(player)).getString());
        }
    }

    @Test
    void keepsAGradientOverTheLongestAllowedStyledName() {
        int length = PeerSnapshot.Player.MAX_STYLED_NAME_TEXT;
        String longest = (hex("12ab9f") + "W").repeat(length);
        ClientboundPlayerInfoUpdatePacket packet =
                updatePacket(new Delta(List.of(), List.of(entry(styled(longest))), List.of()));

        assertEquals(longest, styled(longest).styledName());
        assertEquals("[Lobby] [Admin] " + "W".repeat(length) + "  42h",
                packet.entries().get(0).displayName().getString());
    }

    @Test
    void styledNameChangeRelabelsTheSameVirtualProfile() {
        VirtualRoster roster = new VirtualRoster();
        List<Object> viewers = List.of(new Object());
        List<Delta> sent = new ArrayList<>();
        PeerSnapshot.Player before = styled(null);
        PeerSnapshot.Player after = styled("\u00A7bSammy");

        roster.sync(viewers, lobby(before), (connections, delta) -> sent.add(delta));
        roster.sync(viewers, lobby(after), (connections, delta) -> sent.add(delta));
        roster.sync(viewers, lobby(styled("\u00A7bSammy")), (connections, delta) -> sent.add(delta));
        roster.sync(viewers, lobby(before), (connections, delta) -> sent.add(delta));

        assertEquals(List.of(new Delta(List.of(), List.of(entry(before)), List.of()),
                new Delta(List.of(), List.of(), List.of(entry(after))),
                new Delta(List.of(), List.of(), List.of(entry(before)))), sent);
        assertEquals(1, roster.remoteCount());
        assertEquals(EnumSet.of(Action.UPDATE_DISPLAY_NAME), updatePacket(sent.get(1)).actions());
    }

    @Test
    void keepsTheRealNameInTheVirtualProfile() {
        Entry entry = entry(styled("\u00A7bSammy"));
        ClientboundPlayerInfoUpdatePacket packet = updatePacket(new Delta(List.of(), List.of(entry), List.of()));

        assertEquals(VirtualRoster.virtualId("lobby", new UUID(0, 1)), packet.entries().get(0).profileId());
        assertEquals("Sam", profileName(packet.entries().get(0)));
    }

    private static Entry entry(String tag, String name, String prefix, int playtimeHours, Skin skin) {
        return new Entry(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)),
                tag, name, prefix, playtimeHours, skin, null);
    }

    private static PeerSnapshot.Player styled(String styledName) {
        return new PeerSnapshot.Player(new UUID(0, 1), "Sam", 1, null, null, "\u00A7c[Admin]", 42, 3, styledName);
    }

    private static Entry entry(PeerSnapshot.Player player) {
        return Entry.of(VirtualRoster.virtualId("lobby", player.uuid()), "Lobby", player);
    }

    private static List<PeerSnapshot> lobby(PeerSnapshot.Player player) {
        return List.of(new PeerSnapshot("lobby", "Lobby", List.of(player)));
    }

    private static String hex(String digits) {
        return "\u00A7x" + digits.replaceAll(".", "\u00A7$0");
    }

    private static TextColor colorOf(Component component, String text) {
        return styleOf(component, text).getColor();
    }

    private static Style styleOf(Component component, String text) {
        return component.toFlatList().stream()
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
        /*return entry.profile().name();*/
        //?} else {
        return entry.profile().getName();
        //?}
    }

    private static PropertyMap profileProperties(ClientboundPlayerInfoUpdatePacket.Entry entry) {
        //? if >=1.21.9 {
        /*return entry.profile().properties();*/
        //?} else {
        return entry.profile().getProperties();
        //?}
    }
}
//?}
