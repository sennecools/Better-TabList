package com.sennecools.tablist;

import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Locale;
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
    private final RankFormats rankFormats;
    private final AtomicBoolean failureLogged = new AtomicBoolean();

    private FTBRanksIntegration(MethodHandle permissionText, MethodHandle activeRanks,
                                MethodHandle rankName, MethodHandle rankPower, RankFormats rankFormats) {
        this.permissionText = permissionText;
        this.activeRanks = activeRanks;
        this.rankName = rankName;
        this.rankPower = rankPower;
        this.rankFormats = rankFormats;
    }

    static FTBRanksIntegration load(ClassLoader loader) {
        try {
            Class<?> api = Class.forName(API_PACKAGE + "FTBRanksAPI", false, loader);
            Class<?> manager = Class.forName(API_PACKAGE + "RankManager", false, loader);
            Class<?> rank = Class.forName(API_PACKAGE + "Rank", false, loader);
            Class<?> value = Class.forName(API_PACKAGE + "PermissionValue", false, loader);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle asString = lookup.findVirtual(value, "asString", MethodType.methodType(Optional.class));
            return new FTBRanksIntegration(
                    MethodHandles.filterReturnValue(
                            lookup.findStatic(api, "getPermissionValue",
                                    MethodType.methodType(value, ServerPlayer.class, String.class)),
                            asString),
                    MethodHandles.collectArguments(
                            lookup.findVirtual(manager, "getRanks", MethodType.methodType(List.class, ServerPlayer.class)),
                            0, lookup.findStatic(api, "manager", MethodType.methodType(manager))),
                    lookup.findVirtual(rank, "getName", MethodType.methodType(String.class)),
                    lookup.findVirtual(rank, "getPower", MethodType.methodType(int.class)),
                    RankFormats.load(lookup, rank, value, asString));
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
    static String prefix(String nameFormat) {
        int name = nameFormat == null ? -1 : nameFormat.indexOf(NAME_TOKEN);
        return name < 0 ? "" : nameFormat.substring(0, name);
    }

    /** The id of the first active rank that sets the resolved name format itself, or null. */
    String rankId(ServerPlayer player, String nameFormat) {
        if (rankFormats == null) return null;
        try {
            Optional<String> resolved = Optional.of(nameFormat);
            for (Object rank : (List<?>) activeRanks.invoke(player)) {
                Optional<?> own = (Optional<?>) rankFormats.permissionText().invoke(rank, NAME_FORMAT_NODE);
                if (resolved.equals(own)) {
                    return (String) rankFormats.id().invoke(rank);
                }
            }
            return null;
        } catch (Throwable t) {
            return fail(t, null);
        }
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

    /** The best tier among the active ranks, so an unknown rank never hides a known one. */
    int rankTier(ServerPlayer player) {
        try {
            int best = RankOrder.DEFAULT;
            for (Object rank : (List<?>) activeRanks.invoke(player)) {
                best = Math.min(best, tierOf(rank));
            }
            return best;
        } catch (Throwable t) {
            return fail(t, RankOrder.DEFAULT);
        }
    }

    /** Without a rank id a known rank name decides, then the exact power. */
    private int tierOf(Object rank) throws Throwable {
        int power = (int) rankPower.invoke(rank);
        String id = rankFormats == null ? null : (String) rankFormats.id().invoke(rank);
        if (id != null) return RankOrder.tier(id, power, false);
        int named = RankOrder.tier(idFromName((String) rankName.invoke(rank)), power, false);
        return named != RankOrder.DEFAULT ? named : RankOrder.tier(null, power, false);
    }

    /** Turns a display name such as "&a[Inferium Essence]" into "inferium_essence". */
    private static String idFromName(String name) {
        return name.replaceAll("(?i)[&\u00A7](?:#[0-9a-f]{6}|[0-9a-fk-or])", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_|_$", "");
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

    /** Loaded apart from the rest so an API without these methods only loses the rank gradients. */
    private record RankFormats(MethodHandle permissionText, MethodHandle id) {

        static RankFormats load(MethodHandles.Lookup lookup, Class<?> rank, Class<?> value, MethodHandle asString) {
            try {
                return new RankFormats(
                        MethodHandles.filterReturnValue(
                                lookup.findVirtual(rank, "getPermission", MethodType.methodType(value, String.class)),
                                asString),
                        lookup.findVirtual(rank, "getId", MethodType.methodType(String.class)));
            } catch (ReflectiveOperationException | LinkageError e) {
                LOGGER.warn("FTB Ranks does not expose rank ids or their name formats; rank gradients stay off", e);
                return null;
            }
        }
    }
}
