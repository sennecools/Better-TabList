package com.sennecools.tablist.platform;

import net.minecraft.server.MinecraftServer;

import java.nio.file.Path;

public interface PlatformHelper {

    boolean isModLoaded(String modId);

    Path getConfigDir();

    void refreshDisplayNames(MinecraftServer server);
}
