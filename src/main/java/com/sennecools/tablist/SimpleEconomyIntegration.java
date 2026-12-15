package com.sennecools.tablist;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

final class SimpleEconomyIntegration {

    private static final Logger LOGGER = LoggerFactory.getLogger(SimpleEconomyIntegration.class);

    static final String MOD_ID = "simpleeconomy";
    private static final String API_CLASS = "com.simpleeconomy.api.SimpleEconomyAPI";

    private final MethodHandle getIfAvailable;
    private final MethodHandle getBalance;
    private final MethodHandle format;
    private final AtomicBoolean failureLogged = new AtomicBoolean();

    private SimpleEconomyIntegration(MethodHandle getIfAvailable, MethodHandle getBalance, MethodHandle format) {
        this.getIfAvailable = getIfAvailable;
        this.getBalance = getBalance;
        this.format = format;
    }

    static SimpleEconomyIntegration load(ClassLoader loader) {
        try {
            Class<?> api = Class.forName(API_CLASS, false, loader);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            return new SimpleEconomyIntegration(
                    lookup.findStatic(api, "getIfAvailable", MethodType.methodType(Optional.class)),
                    lookup.findVirtual(api, "getBalance", MethodType.methodType(long.class, UUID.class))
                            .asType(MethodType.methodType(long.class, Object.class, UUID.class)),
                    lookup.findVirtual(api, "format", MethodType.methodType(String.class, long.class))
                            .asType(MethodType.methodType(String.class, Object.class, long.class)));
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.warn("SimpleEconomy is loaded but its API is incompatible; balance placeholders stay empty", e);
            return null;
        }
    }

    Account account() {
        try {
            Optional<?> api = (Optional<?>) getIfAvailable.invokeExact();
            return api.map(Account::new).orElse(null);
        } catch (Throwable t) {
            return fail(t);
        }
    }

    private <T> T fail(Throwable t) {
        if (t instanceof Error error && !(error instanceof LinkageError)) {
            throw error;
        }
        if (failureLogged.compareAndSet(false, true)) {
            LOGGER.warn("SimpleEconomy API call failed; balance placeholders stay empty", t);
        }
        return null;
    }

    final class Account {

        private final Object api;

        private Account(Object api) {
            this.api = api;
        }

        Long balance(UUID player) {
            try {
                return (long) getBalance.invokeExact(api, player);
            } catch (Throwable t) {
                return fail(t);
            }
        }

        String format(long amount) {
            try {
                return (String) format.invokeExact(api, amount);
            } catch (Throwable t) {
                return fail(t);
            }
        }
    }
}
