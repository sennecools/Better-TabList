package com.betterleveling.api;

import com.betterleveling.api.internal.ApiInstaller;
import com.betterleveling.api.internal.ProgressionViewSource;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

// Test double of the Better Leveling API; signatures must match the real jar.
public final class BetterLevelingAPI {

    private BetterLevelingAPI() {
    }

    public static Optional<PlayerProgressionView> getProgressionView(UUID player) {
        Objects.requireNonNull(player, "player");
        ProgressionViewSource source = ApiInstaller.current();
        return source == null ? Optional.empty() : source.view(player);
    }
}
