package com.sennecools.tablist;

import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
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
        if (!delta.relabeled().isEmpty()) {
            packets.add(update(EnumSet.of(Action.UPDATE_DISPLAY_NAME), delta.relabeled()));
        }
        return packets;
    }

    static Component displayName(VirtualRoster.Entry entry) {
        String tag = entry.tag();
        if (!tag.startsWith("[") || !tag.endsWith("]")) {
            tag = "[" + tag + "]";
        }
        MutableComponent label = Component.empty()
                .append(Component.literal(tag + " ").withStyle(ChatFormatting.DARK_GRAY));
        Component prefix = TabListVariables.parseColoredText(entry.prefix());
        if (!prefix.getString().isBlank()) {
            label.append(prefix).append(" ");
        }
        Component name = entry.styledName() == null
                ? Component.literal(entry.name()) : TabListVariables.parseColoredText(entry.styledName());
        return label.append(Component.empty().withStyle(ChatFormatting.WHITE)
                        .append(PlateMarker.apply(name, entry.plate())))
                .append(Component.literal("  " + entry.playtimeHours() + "h").withStyle(ChatFormatting.GRAY));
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
                writeProperties(buffer, entry.skin());
            }
            case UPDATE_LISTED -> buffer.writeBoolean(true);
            case UPDATE_DISPLAY_NAME -> FriendlyByteBuf.writeNullable(
                    buffer, displayName(entry), ComponentSerialization.TRUSTED_STREAM_CODEC);
            default -> throw new IllegalArgumentException("Unsupported player info action: " + action);
        }
    }

    private static void writeProperties(RegistryFriendlyByteBuf buffer, VirtualRoster.Skin skin) {
        buffer.writeVarInt(skin == null ? 0 : 1);
        if (skin != null) {
            buffer.writeUtf("textures");
            buffer.writeUtf(skin.value());
            buffer.writeBoolean(true);
            buffer.writeUtf(skin.signature());
        }
    }

    static String profileName(String name) {
        return name.length() <= MAX_PROFILE_NAME_LENGTH ? name : name.substring(0, MAX_PROFILE_NAME_LENGTH);
    }
}
