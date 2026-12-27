package com.sennecools.tablist.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.core.io.WritingMode;
import com.electronwill.nightconfig.toml.TomlWriter;
import com.sennecools.tablist.Constants;
import com.sennecools.tablist.PeerConfig;
import com.sennecools.tablist.platform.Services;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public class TabListConfig {

    private static final List<String> DEFAULT_FOOTER = List.of(
            "&fOnline: &e#PLAYERCOUNT&7/&e#MAXPLAYERS #N&7TPS: #CTPS &7| MSPT: &#55FFFF#MSPT #N&7Memory: &#AA55FF#MEMORY &7| Uptime: &#FFAA00#UPTIME",
            "&fOnline: &e#PLAYERCOUNT&7/&e#MAXPLAYERS #N&7TPS: #CTPS &7| Ping: &#55FFFF#PING&7ms #N&7Memory: &#AA55FF#MEMORY &7| Uptime: &#FFAA00#UPTIME");

    private static final List<String> DEFAULT_FOOTER_TIPS = List.of(
            "&7Use &e/today &7for your daily claim, streak and challenges",
            "&7Use &e/event &7to see what is happening on the server",
            "&7Use &e/rtp &7to teleport somewhere random",
            "&7Use &e/bal &7to check your balance",
            "&7Use &e/level &7to see your level and next reward",
            "&7Use &e/lagwatch scan &7to find out what is causing lag");

    private static final int MAX_RANK_GRADIENTS = 128;
    private static final int MAX_RANK_ID_LENGTH = 64;
    private static final Pattern HEX_COLOR = Pattern.compile("#[0-9A-Fa-f]{6}");

    // Runtime values
    public static String serverName;
    public static List<String> headerFrames;
    public static List<String> footerFrames;
    public static List<String> footerTips;
    public static int tipIntervalSeconds;
    public static int updateInterval;
    public static int animationInterval;
    public static String displayNameFormat;
    public static boolean showCosmetics = true;
    public static NameFormattingProvider nameFormattingProvider;
    public static Map<String, List<String>> rankGradients = Map.of();
    public static String sortMode;
    public static boolean afkEnabled;
    public static int afkTimeout;
    public static boolean useSparkMetrics;
    public static PeerConfig peerSync = PeerConfig.DISABLED;

    public static void load() {
        load(Services.PLATFORM.getConfigDir().resolve("tablist.toml"));
    }

    static void load(Path configPath) {
        try (CommentedFileConfig config = CommentedFileConfig.builder(configPath)
                .sync()
                .preserveInsertionOrder()
                .build()) {

            config.load();
            PeerConfig loadedPeerSync = PeerConfig.load(configPath.resolveSibling("bettertablist.json"));

            boolean needsSave = false;

            // Preserve the old FTB setting when upgrading an existing config.
            String defaultProvider = config.getOrElse("ftbranks.enable_ftbranks_formatting", true)
                    ? "FTB" : "NONE";

            Object existingFooter = config.get("appearance.footer");
            List<String> defaultTips = existingFooter == null || existingFooter.equals(DEFAULT_FOOTER)
                    ? DEFAULT_FOOTER_TIPS : List.of();

            // ── Appearance ──
            needsSave |= setDefaultIfMissing(config, "appearance.server_name", "Your Server",
                    "Your server's name, shown wherever you use #SERVERNAME.");
            needsSave |= setDefaultIfMissing(config, "appearance.header", List.of(
                    "#N        &#FF5555&l#SERVERNAME        #N&#AAAAAA&m            #N",
                    "#N        &#5555FF&l#SERVERNAME        #N&#AAAAAA&m            #N"
            ), """
                    Text above the player list. Each quoted entry is one animation frame.
                    Use #N for a new line WITHIN a frame; extra entries create animation, not extra lines.
                    One entry = static header. An empty list [] hides the header.
                    Colors: &a = green, &l = bold, &r = reset, &#FF5555 = hex color.
                    """.stripTrailing());
            needsSave |= setDefaultIfMissing(config, "appearance.footer", DEFAULT_FOOTER, """
                    Text below the player list. Same frame/new-line rules as the header.
                    Common placeholders: #PLAYERCOUNT, #MAXPLAYERS, #CTPS, #MSPT, #PING, #MEMORY, #UPTIME.
                    Example: "&fOnline: &e#PLAYERCOUNT&7/#MAXPLAYERS #N&7TPS: #CTPS"
                    """.stripTrailing());
            needsSave |= setDefaultIfMissing(config, "appearance.footer_tips", defaultTips, """
                    Helpful tips shown one at a time below the footer. Colors and placeholders work here too.
                    An empty list [] disables tips. Existing configs with a custom footer start with [].
                    Example: "&7Use &e/rtp &7to teleport somewhere random"
                    """.stripTrailing());
            needsSave |= setDefaultIfMissing(config, "appearance.tip_interval_seconds", 15,
                    "Delay in SECONDS before the next footer tip. Range: 1-3600. Default: 15.");
            needsSave |= setDefaultIfMissing(config, "appearance.name_formatting_provider", defaultProvider,
                    """
                    Choose ONE optional integration for name formatting:
                    "NONE" = use display_name_format without rank integration.
                    "FTB"  = use FTB Ranks; ftbranks.name_format overrides display_name_format when set.
                    "LP"   = use LuckPerms prefixes, suffixes, and primary groups.
                    Install the chosen integration separately. Without it, names still work.
                    The default is FTB for compatibility with older configs.
                    """.stripTrailing());
            needsSave |= setDefaultIfMissing(config, "appearance.display_name_format", "{name} &7#AFK",
                    """
                    How each player's name appears in the tab list.
                    Simple:    "{name} &7#AFK"
                    Status:    "{dimension} {name} {health} &7#AFK"
                    LuckPerms: "{prefix}{name}{suffix}&r &7#AFK" (set provider to "LP" above)
                    Placeholders: {name}, {rank}, {prefix}, {suffix}, {primary_group},
                    {dimension}, {health}, {world}, {ping}, {gamemode}, and #AFK.
                    {display_name} wraps the FTB Ranks name_format instead of being replaced by it.
                    {rank_prefix} is the FTB Ranks prefix, or with "LP" the LuckPerms prefix if FTB Ranks has none.
                    Optional mods: {balance}, {balance_formatted} (SimpleEconomy) and
                    {level}, {xp}, {star}, {title}, {badge} (Better Leveling); empty without the mod.
                    Health includes absorption; 20 health points = 10 hearts. #AFK is empty when active.
                    """.stripTrailing());
            needsSave |= setDefaultIfMissing(config, "appearance.show_cosmetics", true,
                    """
                    true  = {name} also shows the player's equipped badge, title and name gradient (Better Leveling).
                    false = {name} adds none of these. FTB Essentials nicknames stay visible.
                    Your name format itself is never changed. If it contains {title} or {badge}, only the ones
                    you placed are shown. In a list with several columns, added titles may be shortened or left out.
                    """.stripTrailing());
            needsSave |= setDefaultIfMissing(config, "appearance.update_interval", 500,
                    """
                    Header and footer refresh delay in MILLISECONDS. 500 = twice per second; 1000 = once per second.
                    Range: 1-10000. Default: 500. Actual updates happen on server ticks (normally 50 ms).
                    Names and sorting do not use this: they are checked every 5 and every 10 server ticks.
                    """.stripTrailing());
            needsSave |= setDefaultIfMissing(config, "appearance.animation_interval", 4,
                    """
                    Number of refreshes before switching to the next header/footer frame.
                    With update_interval = 500 and animation_interval = 4, frames change every 2 seconds.
                    Range: 1-200. Default: 4. This does nothing when there is only one frame.
                    """.stripTrailing());

            // ── Sorting ──
            needsSave |= setDefaultIfMissing(config, "sorting.sort_mode", "NONE",
                    """
                    "NONE" = leave ordering alone. "ALPHABETICAL" = sort by player name.
                    "RANK" = owner, admin, moderator, insanium, supremium, imperium, tertium, prudentium,
                    inferium, players with an equipped Wardrobe title, badge or name gradient, then everyone
                    else; alphabetical within each rank. IDs like insanium_essence count as the same rank.
                    FTB Ranks is used first, then LuckPerms groups if no FTB rank is in this list.
                    name_formatting_provider does not affect sorting; this also works with "NONE" there.
                    Players already on another scoreboard team stay on that team.
                    """.stripTrailing());

            // ── Rank gradients ──
            needsSave |= setDefaultIfMissing(config, "rank_gradients", config.createSubConfig(),
                    """
                    RANK GRADIENTS - optional rank label colors; leave empty to disable
                    Add one line per rank below: rank ID = [start color, end color], both as #RRGGBB.
                    Example: owner = ["#F6A6D8", "#8F7CFF"]
                    Rank IDs ignore upper/lower case. Quote IDs containing dots: "vip.plus" = ["#FFAA00", "#FF5555"]
                    """.stripTrailing());

            // ── AFK ──
            needsSave |= setDefaultIfMissing(config, "afk.afk_enabled", true,
                    """
                    true = enable inactivity detection and grey out AFK player names.
                    Add #AFK to display_name_format to also show an AFK label.
                    Movement, turning, or chatting marks a player as active.
                    """.stripTrailing());
            needsSave |= setDefaultIfMissing(config, "afk.afk_timeout", 300,
                    "Inactivity timeout in SECONDS. 300 = 5 minutes. Range: 10-3600. Default: 300.");

            needsSave |= setDefaultIfMissing(config, "performance.metrics_provider", "VANILLA",
                    """
                    "VANILLA" = built-in estimated TPS, average MSPT, and JVM process CPU usage.
                    "SPARK" = use spark statistics when the spark mod is installed and ready.
                    Basic placeholders: #TPS, #CTPS, #MSPT, #CMSPT, #CPU, #CCPU.
                    Spark-only: #TPS_1M, #TPS_5M, #MSPT_P95; colored variants start with #C.
                    Missing spark falls back to vanilla. Unavailable rolling statistics show N/A.
                    """.stripTrailing());

            needsSave |= setCommentIfMissing(config, "appearance", """
                    Better TabList - config/tablist.toml
                    Edit this file, then run /tablist reload as an operator (permission level 2).
                    Quick setup: change server_name, choose a provider, then customize display_name_format.
                    Full guide: https://github.com/sennecools/Better-TabList#configuration

                    APPEARANCE - server branding, animated text, and player names
                    """.stripTrailing());
            needsSave |= setCommentIfMissing(config, "sorting", "PLAYER ORDER - optional alphabetical or rank sorting");
            needsSave |= setCommentIfMissing(config, "afk", "INACTIVITY - AFK detection and name appearance");
            needsSave |= setCommentIfMissing(config, "performance", "SERVER METRICS - built-in values or optional spark statistics");

            String loadedServerName = config.getOrElse("appearance.server_name", "Your Server");
            List<String> loadedHeaderFrames = strings(config, "appearance.header");
            List<String> loadedFooterFrames = strings(config, "appearance.footer");
            List<String> loadedFooterTips = strings(config, "appearance.footer_tips");
            int loadedTipIntervalSeconds = clamp(config.getOrElse("appearance.tip_interval_seconds", 15), 1, 3600);
            int loadedUpdateInterval = clamp(config.getOrElse("appearance.update_interval", 500), 1, 10000);
            int loadedAnimationInterval = clamp(config.getOrElse("appearance.animation_interval", 4), 1, 200);
            String loadedDisplayNameFormat = config.getOrElse("appearance.display_name_format", "{name} &7#AFK");
            boolean loadedShowCosmetics = config.getOrElse("appearance.show_cosmetics", true);
            String provider = config.getOrElse("appearance.name_formatting_provider", defaultProvider);
            NameFormattingProvider loadedProvider = NameFormattingProvider.fromString(provider);
            if (provider == null || !provider.trim().equalsIgnoreCase(loadedProvider.name())) {
                Constants.LOGGER.warn("Unknown name_formatting_provider '{}'. Falling back to NONE.", provider);
            }
            Map<String, List<String>> loadedRankGradients = gradients(config, "rank_gradients");
            String loadedSortMode = config.getOrElse("sorting.sort_mode", "NONE");
            boolean loadedAfkEnabled = config.getOrElse("afk.afk_enabled", true);
            int loadedAfkTimeout = clamp(config.getOrElse("afk.afk_timeout", 300), 10, 3600);
            String metricsProvider = config.getOrElse("performance.metrics_provider", "VANILLA").trim();
            boolean loadedUseSparkMetrics = "SPARK".equalsIgnoreCase(metricsProvider);
            if (!loadedUseSparkMetrics && !"VANILLA".equalsIgnoreCase(metricsProvider)) {
                Constants.LOGGER.warn("Unknown metrics_provider '{}'. Falling back to VANILLA.", metricsProvider);
            }

            if (needsSave) {
                TomlWriter writer = new TomlWriter();
                writer.setIndent("    ");
                writer.setIndentArrayElementsPredicate(array -> !array.isEmpty());
                // Keeps an empty table as a [header] that entries can be added below.
                writer.setWriteTableInlinePredicate(table -> false);
                writer.write(config, configPath, WritingMode.REPLACE);
            }

            // Publish only after both files are valid, so a failed reload keeps the previous settings.
            serverName = loadedServerName;
            headerFrames = loadedHeaderFrames;
            footerFrames = loadedFooterFrames;
            footerTips = loadedFooterTips;
            tipIntervalSeconds = loadedTipIntervalSeconds;
            updateInterval = loadedUpdateInterval;
            animationInterval = loadedAnimationInterval;
            displayNameFormat = loadedDisplayNameFormat;
            showCosmetics = loadedShowCosmetics;
            nameFormattingProvider = loadedProvider;
            rankGradients = loadedRankGradients;
            sortMode = loadedSortMode;
            afkEnabled = loadedAfkEnabled;
            afkTimeout = loadedAfkTimeout;
            useSparkMetrics = loadedUseSparkMetrics;
            peerSync = loadedPeerSync;

            Constants.LOGGER.info("TabList config loaded. Update interval: {} ms", updateInterval);
        }
    }

    private static <T> boolean setDefaultIfMissing(CommentedConfig config, String path, T defaultValue, String comment) {
        boolean changed = false;
        if (!config.contains(path)) {
            config.set(path, defaultValue);
            changed = true;
        }
        return setCommentIfMissing(config, path, comment) || changed;
    }

    private static boolean setCommentIfMissing(CommentedConfig config, String path, String comment) {
        if (config.getComment(path) != null) return false;
        // TomlWriter prefixes each line with '#'; add a space for readable '# comment' output.
        config.setComment(path, " " + comment.replace("\n", "\n "));
        return true;
    }

    private static List<String> strings(CommentedConfig config, String path) {
        List<?> values = config.get(path);
        return values.stream().map(String.class::cast).toList();
    }

    private static Map<String, List<String>> gradients(CommentedConfig config, String path) {
        Object value = config.get(path);
        if (!(value instanceof UnmodifiableConfig table)) {
            throw new IllegalArgumentException(path + " must be a table");
        }
        if (table.size() > MAX_RANK_GRADIENTS) {
            throw new IllegalArgumentException(path + " supports at most " + MAX_RANK_GRADIENTS + " ranks");
        }
        Map<String, List<String>> gradients = new HashMap<>();
        for (UnmodifiableConfig.Entry entry : table.entrySet()) {
            String rankId = entry.getKey().toLowerCase(Locale.ROOT);
            if (rankId.isBlank() || rankId.length() > MAX_RANK_ID_LENGTH) {
                throw new IllegalArgumentException(path + " rank IDs must have 1-" + MAX_RANK_ID_LENGTH + " characters");
            }
            if (gradients.put(rankId, gradientColors(path, rankId, entry.getValue())) != null) {
                throw new IllegalArgumentException(path + " defines rank '" + rankId + "' more than once");
            }
        }
        return Map.copyOf(gradients);
    }

    private static List<String> gradientColors(String path, String rankId, Object value) {
        if (value instanceof UnmodifiableConfig) {
            throw new IllegalArgumentException(path + " rank IDs containing dots must be quoted: '" + rankId + "'");
        }
        if (!(value instanceof List<?> colors) || colors.size() != 2) {
            throw new IllegalArgumentException(path + " rank '" + rankId + "' needs exactly two colors");
        }
        return colors.stream().map(color -> {
            if (!(color instanceof String hex) || !HEX_COLOR.matcher(hex).matches()) {
                throw new IllegalArgumentException(path + " rank '" + rankId + "' colors must use #RRGGBB");
            }
            return hex;
        }).toList();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
