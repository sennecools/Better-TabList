package com.betterleveling.api.internal;

import com.betterleveling.api.PlayerProgressionView;

import java.util.Optional;
import java.util.UUID;

@FunctionalInterface
public interface ProgressionViewSource {

    Optional<PlayerProgressionView> view(UUID player);
}
