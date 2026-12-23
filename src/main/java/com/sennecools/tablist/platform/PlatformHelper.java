package com.sennecools.tablist.platform;

import net.minecraft.server.level.ServerPlayer;

import java.nio.file.Path;
import java.util.Collection;

public interface PlatformHelper {

    boolean isModLoaded(String modId);

    Path getConfigDir();

    void refreshDisplayNames(Collection<ServerPlayer> players);

    default void refreshChatNames(Collection<ServerPlayer> players) {
    }
}
