package com.simpleeconomy.api.internal;

import com.simpleeconomy.api.SimpleEconomyAPI;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

public final class ApiInstaller {

    private static final AtomicReference<SimpleEconomyAPI> CURRENT = new AtomicReference<>();

    private ApiInstaller() {
    }

    public static void install(SimpleEconomyAPI implementation) {
        Objects.requireNonNull(implementation, "implementation");
        if (!CURRENT.compareAndSet(null, implementation)) {
            throw new IllegalStateException("SimpleEconomy API is already installed");
        }
    }

    public static boolean uninstall(SimpleEconomyAPI implementation) {
        return CURRENT.compareAndSet(implementation, null);
    }

    public static SimpleEconomyAPI current() {
        return CURRENT.get();
    }
}
