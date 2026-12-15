//? if fabric && >=26.3 {
/*package com.sennecools.tablist.fabric;

import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FabricDisplayNameBatchTest {
    private final MinecraftServer server = mock(MinecraftServer.class);
    private final PlayerList playerList = mock(PlayerList.class);
    private final FabricPlatformHelper platform = new FabricPlatformHelper();

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void broadcastsOneNamePacketWithAllOnlinePlayers() {
        List<ServerPlayer> players = IntStream.range(0, 6).mapToObj(index -> {
            ServerPlayer player = mock(ServerPlayer.class);
            player.connection = mock(ServerGamePacketListenerImpl.class);
            when(player.getUUID()).thenReturn(new UUID(0, index));
            when(player.getTabListDisplayName()).thenReturn(Component.literal("Player " + index));
            return player;
        }).toList();
        when(server.getPlayerList()).thenReturn(playerList);
        when(playerList.getPlayers()).thenReturn(players);

        platform.refreshDisplayNames(server);

        var sent = ArgumentCaptor.forClass(ClientboundPlayerInfoUpdatePacket.class);
        verify(playerList).broadcastAll(sent.capture());
        var packet = sent.getValue();
        assertEquals(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME), packet.actions());
        assertEquals(players.stream().map(ServerPlayer::getUUID).toList(),
                packet.entries().stream().map(ClientboundPlayerInfoUpdatePacket.Entry::profileId).toList());
        assertEquals(players.stream().map(ServerPlayer::getTabListDisplayName).toList(),
                packet.entries().stream().map(ClientboundPlayerInfoUpdatePacket.Entry::displayName).toList());
    }

    @Test
    void skipsBroadcastForEmptyPlayerList() {
        when(server.getPlayerList()).thenReturn(playerList);
        when(playerList.getPlayers()).thenReturn(List.of());

        platform.refreshDisplayNames(server);

        verify(playerList, never()).broadcastAll(any());
    }
}
*///?}
