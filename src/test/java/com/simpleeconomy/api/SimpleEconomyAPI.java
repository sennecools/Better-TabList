package com.simpleeconomy.api;

import com.simpleeconomy.api.internal.ApiInstaller;

import java.util.Optional;
import java.util.UUID;

// Test double of the SimpleEconomy API subset read by Tab List; signatures must match the real jar.
public interface SimpleEconomyAPI {

    static Optional<SimpleEconomyAPI> getIfAvailable() {
        return Optional.ofNullable(ApiInstaller.current());
    }

    long getBalance(UUID player);

    String format(long amount);
}
