package com.sennecools.tablist;

import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

final class VirtualRosterPackets {

    private static final int MAX_PROFILE_NAME_LENGTH = 16;

    private VirtualRosterPackets() {
    }

    static List<Packet<?>> create(VirtualRoster.Delta delta) {
        List<Packet<?>> packets = new ArrayList<>();
        if (!delta.removed().isEmpty()) {
            packets.add(new ClientboundPlayerInfoRemovePacket(delta.removed()));
        }
        if (!delta.added().isEmpty()) {
            packets.add(update(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED, Action.UPDATE_DISPLAY_NAME),
                    delta.added()));
        }
        if (!delta.retagged().isEmpty()) {
            packets.add(update(EnumSet.of(Action.UPDATE_DISPLAY_NAME), delta.retagged()));
        }
        return packets;
    }

    static Component displayName(VirtualRoster.Entry entry) {
        String tag = entry.tag();
        if (!tag.startsWith("[") || !tag.endsWith("]")) {
            tag = "[" + tag + "]";
        }
        return Component.literal(tag + " ").withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal(entry.name()).withStyle(ChatFormatting.GRAY));
    }

    // Vanilla only builds this packet from ServerPlayers, so go through its codec; the layout is equal on all targets.
    private static ClientboundPlayerInfoUpdatePacket update(EnumSet<Action> actions, List<VirtualRoster.Entry> entries) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            buffer.writeEnumSet(actions, Action.class);
            buffer.writeVarInt(entries.size());
            for (VirtualRoster.Entry entry : entries) {
                buffer.writeUUID(entry.id());
                for (Action action : actions) {
                    writeAction(buffer, action, entry);
                }
            }
            return ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.decode(buffer);
        } finally {
            buffer.release();
        }
    }

    private static void writeAction(RegistryFriendlyByteBuf buffer, Action action, VirtualRoster.Entry entry) {
        switch (action) {
            case ADD_PLAYER -> {
                buffer.writeUtf(profileName(entry.name()), MAX_PROFILE_NAME_LENGTH);
                buffer.writeVarInt(0);
            }
            case UPDATE_LISTED -> buffer.writeBoolean(true);
            case UPDATE_DISPLAY_NAME -> FriendlyByteBuf.writeNullable(
                    buffer, displayName(entry), ComponentSerialization.TRUSTED_STREAM_CODEC);
            default -> throw new IllegalArgumentException("Unsupported player info action: " + action);
        }
    }

    private static String profileName(String name) {
        return name.length() <= MAX_PROFILE_NAME_LENGTH ? name : name.substring(0, MAX_PROFILE_NAME_LENGTH);
    }
}
