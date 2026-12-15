package com.betterleveling.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record PlayerProgressionView(
        UUID uuid,
        int level,
        long xp,
        long xpForNextLevel,
        int star,
        String starIcon,
        Optional<String> title,
        Optional<String> badge,
        List<Integer> nameGradientRgb,
        String formattedStar) {
}
