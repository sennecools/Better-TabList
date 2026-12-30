package com.sennecools.tablist;

import com.sennecools.tablist.platform.Services;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

final class BetterLevelingIntegration {

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterLevelingIntegration.class);

    static final String MOD_ID = "betterleveling";
    private static final String API_CLASS = "com.betterleveling.api.BetterLevelingAPI";
    private static final String VIEW_CLASS = "com.betterleveling.api.PlayerProgressionView";

    private final MethodHandle getProgressionView;
    private final MethodHandle level;
    private final MethodHandle xp;
    private final MethodHandle star;
    private final MethodHandle title;
    private final MethodHandle badge;
    private final MethodHandle nameGradientRgb;
    private final MethodHandle namePlateRgb;
    private final AtomicBoolean failureLogged = new AtomicBoolean();

    private BetterLevelingIntegration(MethodHandle getProgressionView, MethodHandle level, MethodHandle xp,
                                      MethodHandle star, MethodHandle title, MethodHandle badge,
                                      MethodHandle nameGradientRgb, MethodHandle namePlateRgb) {
        this.getProgressionView = getProgressionView;
        this.level = level;
        this.xp = xp;
        this.star = star;
        this.title = title;
        this.badge = badge;
        this.nameGradientRgb = nameGradientRgb;
        this.namePlateRgb = namePlateRgb;
    }

    /** Whether the player has a title, badge, name gradient or name plate equipped; false without a usable Better Leveling. */
    static boolean hasCosmetic(UUID playerId) {
        return !cosmetics(playerId).isEmpty();
    }

    /** The player's equipped title, badge, name gradient and name plate; empty without a usable Better Leveling. */
    static NameCosmetics cosmetics(UUID playerId) {
        return cosmetics(Loaded.INSTANCE, playerId);
    }

    static NameCosmetics cosmetics(BetterLevelingIntegration leveling, UUID playerId) {
        Progress progress = leveling == null ? null : leveling.progress(playerId);
        return progress == null ? NameCosmetics.EMPTY : progress.cosmetics();
    }

    static BetterLevelingIntegration load(ClassLoader loader) {
        try {
            Class<?> api = Class.forName(API_CLASS, false, loader);
            Class<?> view = Class.forName(VIEW_CLASS, false, loader);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            return new BetterLevelingIntegration(
                    lookup.findStatic(api, "getProgressionView", MethodType.methodType(Optional.class, UUID.class)),
                    accessor(lookup, view, "level", int.class),
                    accessor(lookup, view, "xp", long.class),
                    accessor(lookup, view, "star", int.class),
                    accessor(lookup, view, "title", Optional.class),
                    accessor(lookup, view, "badge", Optional.class),
                    optionalAccessor(lookup, view, "nameGradientRgb", List.class),
                    optionalAccessor(lookup, view, "namePlateRgb", List.class));
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.warn("Better Leveling is loaded but its API is incompatible; progression placeholders stay empty", e);
            return null;
        }
    }

    private static MethodHandle accessor(MethodHandles.Lookup lookup, Class<?> view, String name, Class<?> type)
            throws ReflectiveOperationException {
        return lookup.findVirtual(view, name, MethodType.methodType(type))
                .asType(MethodType.methodType(type, Object.class));
    }

    /** Null when an older Better Leveling API does not have the accessor yet. */
    private static MethodHandle optionalAccessor(MethodHandles.Lookup lookup, Class<?> view, String name, Class<?> type)
            throws ReflectiveOperationException {
        try {
            return accessor(lookup, view, name, type);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    Progress progress(UUID player) {
        try {
            Optional<?> view = (Optional<?>) getProgressionView.invokeExact(player);
            return view.map(Progress::new).orElse(null);
        } catch (Throwable t) {
            return fail(t);
        }
    }

    private <T> T fail(Throwable t) {
        if (t instanceof Error error && !(error instanceof LinkageError)) {
            throw error;
        }
        if (failureLogged.compareAndSet(false, true)) {
            LOGGER.warn("Better Leveling API call failed; progression placeholders stay empty", t);
        }
        return null;
    }

    final class Progress {

        private final Object view;

        private Progress(Object view) {
            this.view = view;
        }

        Integer level() {
            try {
                return (int) level.invokeExact(view);
            } catch (Throwable t) {
                return fail(t);
            }
        }

        Long xp() {
            try {
                return (long) xp.invokeExact(view);
            } catch (Throwable t) {
                return fail(t);
            }
        }

        Integer star() {
            try {
                return (int) star.invokeExact(view);
            } catch (Throwable t) {
                return fail(t);
            }
        }

        String title() {
            return text(title);
        }

        String badge() {
            return text(badge);
        }

        NameCosmetics cosmetics() {
            return new NameCosmetics(title(), badge(), nameRgb(), plateRgb());
        }

        private List<Integer> nameRgb() {
            if (nameGradientRgb == null) {
                return List.of();
            }
            try {
                return NameCosmetics.stops((List<?>) nameGradientRgb.invokeExact(view));
            } catch (Throwable t) {
                fail(t);
                return List.of();
            }
        }

        private List<Integer> plateRgb() {
            if (namePlateRgb == null) {
                return List.of();
            }
            try {
                return NameCosmetics.plate((List<?>) namePlateRgb.invokeExact(view));
            } catch (Throwable t) {
                fail(t);
                return List.of();
            }
        }

        private String text(MethodHandle accessor) {
            try {
                Optional<?> value = (Optional<?>) accessor.invokeExact(view);
                return value.map(String::valueOf).orElse(null);
            } catch (Throwable t) {
                return fail(t);
            }
        }
    }

    private static final class Loaded {
        static final BetterLevelingIntegration INSTANCE = Services.PLATFORM.isModLoaded(MOD_ID)
                ? load(BetterLevelingIntegration.class.getClassLoader()) : null;
    }
}
