package com.sennecools.tablist;

import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/** Optional FTB Ranks integration; call it on the server thread because FTB Ranks state is not thread-safe. */
final class FTBRanksIntegration {

    private static final Logger LOGGER = LoggerFactory.getLogger(FTBRanksIntegration.class);

    static final String MOD_ID = "ftbranks";
    private static final String API_PACKAGE = "dev.ftb.mods.ftbranks.api.";
    private static final String NAME_FORMAT_NODE = "ftbranks.name_format";
    private static final String NAME_TOKEN = "{name}";

    private final MethodHandle permissionText;
    private final MethodHandle activeRanks;
    private final MethodHandle rankName;
    private final MethodHandle rankPower;
    private final AtomicBoolean failureLogged = new AtomicBoolean();

    private FTBRanksIntegration(MethodHandle permissionText, MethodHandle activeRanks,
                                MethodHandle rankName, MethodHandle rankPower) {
        this.permissionText = permissionText;
        this.activeRanks = activeRanks;
        this.rankName = rankName;
        this.rankPower = rankPower;
    }

    static FTBRanksIntegration load(ClassLoader loader) {
        try {
            Class<?> api = Class.forName(API_PACKAGE + "FTBRanksAPI", false, loader);
            Class<?> manager = Class.forName(API_PACKAGE + "RankManager", false, loader);
            Class<?> rank = Class.forName(API_PACKAGE + "Rank", false, loader);
            Class<?> value = Class.forName(API_PACKAGE + "PermissionValue", false, loader);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            return new FTBRanksIntegration(
                    MethodHandles.filterReturnValue(
                            lookup.findStatic(api, "getPermissionValue",
                                    MethodType.methodType(value, ServerPlayer.class, String.class)),
                            lookup.findVirtual(value, "asString", MethodType.methodType(Optional.class))),
                    MethodHandles.collectArguments(
                            lookup.findVirtual(manager, "getRanks", MethodType.methodType(List.class, ServerPlayer.class)),
                            0, lookup.findStatic(api, "manager", MethodType.methodType(manager))),
                    lookup.findVirtual(rank, "getName", MethodType.methodType(String.class)),
                    lookup.findVirtual(rank, "getPower", MethodType.methodType(int.class)));
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.warn("FTB Ranks is loaded but its API is incompatible; its ranks stay hidden", e);
            return null;
        }
    }

    /** The name format of the highest-power active rank that sets one, or null. */
    String nameFormat(ServerPlayer player) {
        try {
            Optional<?> format = (Optional<?>) permissionText.invoke(player, NAME_FORMAT_NODE);
            return (String) format.orElse(null);
        } catch (Throwable t) {
            return fail(t, null);
        }
    }

    /** Read from the name format because rank names also label ranks without a prefix, such as "Member". */
    String prefix(ServerPlayer player) {
        String format = nameFormat(player);
        int name = format == null ? -1 : format.indexOf(NAME_TOKEN);
        return name < 0 ? "" : format.substring(0, name);
    }

    String rankName(ServerPlayer player) {
        try {
            List<?> ranks = (List<?>) activeRanks.invoke(player);
            return ranks.isEmpty() ? "" : (String) rankName.invoke(ranks.getFirst());
        } catch (Throwable t) {
            return fail(t, "");
        }
    }

    int rankPower(ServerPlayer player) {
        try {
            int highest = 0;
            for (Object rank : (List<?>) activeRanks.invoke(player)) {
                highest = Math.max(highest, (int) rankPower.invoke(rank));
            }
            return highest;
        } catch (Throwable t) {
            return fail(t, 0);
        }
    }

    private <T> T fail(Throwable t, T fallback) {
        if (t instanceof Error error && !(error instanceof LinkageError)) {
            throw error;
        }
        if (failureLogged.compareAndSet(false, true)) {
            LOGGER.warn("FTB Ranks API call failed; its ranks stay hidden until it recovers", t);
        }
        return fallback;
    }
}
