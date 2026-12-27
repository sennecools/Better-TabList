package com.sennecools.tablist;

import com.sennecools.tablist.platform.Services;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/** Optional FTB Essentials integration; call it on the server thread because its player data is not thread-safe. */
final class FTBEssentialsIntegration {

    private static final Logger LOGGER = LoggerFactory.getLogger(FTBEssentialsIntegration.class);

    static final String MOD_ID = "ftbessentials";
    private static final String PLAYER_DATA_CLASS = "dev.ftb.mods.ftbessentials.util.FTBEPlayerData";
    /** The limit of the FTB Essentials nickname commands; edited player data can hold more. */
    private static final int MAX_LENGTH = 30;
    private static final Pattern UNSAFE_TEXT = Pattern.compile("(?i)\u00A7[0-9a-fk-orx]?|[\\p{C}\\p{Zl}\\p{Zp}]");

    private final MethodHandle getOrCreate;
    private final MethodHandle getNick;
    private final AtomicBoolean failureLogged = new AtomicBoolean();

    private FTBEssentialsIntegration(MethodHandle getOrCreate, MethodHandle getNick) {
        this.getOrCreate = getOrCreate;
        this.getNick = getNick;
    }

    /** Short single-line text to show literally, or empty; like chat it keeps a nickname while /nick is disabled. */
    static String nickname(ServerPlayer player) {
        return nickname(Loaded.INSTANCE, player);
    }

    static String nickname(FTBEssentialsIntegration ftbEssentials, ServerPlayer player) {
        return ftbEssentials == null ? "" : literal(ftbEssentials.storedNick(player));
    }

    static FTBEssentialsIntegration load(ClassLoader loader) {
        try {
            return bind(Class.forName(PLAYER_DATA_CLASS, false, loader));
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.warn("FTB Essentials is loaded but its player data is incompatible; nicknames stay hidden", e);
            return null;
        }
    }

    static FTBEssentialsIntegration bind(Class<?> playerData) throws ReflectiveOperationException {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        return new FTBEssentialsIntegration(
                lookup.findStatic(playerData, "getOrCreate", MethodType.methodType(Optional.class, Player.class))
                        .asType(MethodType.methodType(Optional.class, ServerPlayer.class)),
                lookup.findVirtual(playerData, "getNick", MethodType.methodType(String.class))
                        .asType(MethodType.methodType(String.class, Object.class)));
    }

    private String storedNick(ServerPlayer player) {
        try {
            Optional<?> data = (Optional<?>) getOrCreate.invokeExact(player);
            return data.isEmpty() ? "" : (String) getNick.invokeExact(data.get());
        } catch (Throwable t) {
            if (t instanceof Error error && !(error instanceof LinkageError)) {
                throw error;
            }
            if (failureLogged.compareAndSet(false, true)) {
                LOGGER.warn("FTB Essentials call failed; nicknames stay hidden until it recovers", t);
            }
            return "";
        }
    }

    private static String literal(String nick) {
        if (nick == null || nick.isEmpty()) return "";
        String bounded = nick.length() > MAX_LENGTH ? nick.substring(0, MAX_LENGTH) : nick;
        return UNSAFE_TEXT.matcher(bounded).replaceAll("").strip();
    }

    private static final class Loaded {
        static final FTBEssentialsIntegration INSTANCE = Services.PLATFORM.isModLoaded(MOD_ID)
                ? load(FTBEssentialsIntegration.class.getClassLoader()) : null;
    }
}
