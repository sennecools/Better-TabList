package com.betterleveling.api.internal;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

public final class ApiInstaller {

    private static final AtomicReference<ProgressionViewSource> CURRENT = new AtomicReference<>();

    private ApiInstaller() {
    }

    public static void install(ProgressionViewSource source) {
        Objects.requireNonNull(source, "source");
        if (!CURRENT.compareAndSet(null, source)) {
            throw new IllegalStateException("a ProgressionViewSource is already installed");
        }
    }

    public static boolean uninstall(ProgressionViewSource source) {
        return CURRENT.compareAndSet(Objects.requireNonNull(source, "source"), null);
    }

    public static ProgressionViewSource current() {
        return CURRENT.get();
    }
}
