package com.sennecools.tablist;

import com.sennecools.tablist.config.TabListConfig;
import com.sennecools.tablist.config.NameFormattingProvider;
import com.sennecools.tablist.metrics.ServerMetricsResolver;
import com.sennecools.tablist.platform.Services;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.Level;

import java.lang.management.ManagementFactory;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TabListVariables {

    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("&#([0-9a-fA-F]{6})|<#([0-9a-fA-F]{6})>");
    private static final Pattern COLOR_CODE_PATTERN = Pattern.compile("&([0-9a-fA-Fk-oK-OrR])");
    private static final Pattern GRADIENT_MINIMESSAGE_PATTERN = Pattern.compile("<gradient:(#[0-9a-fA-F]{6}(?::#[0-9a-fA-F]{6})+)>((?:(?!<gradient:).)*?)</gradient>", Pattern.DOTALL);
    private static final Pattern GRADIENT_TAB_PATTERN = Pattern.compile("<(#[0-9a-fA-F]{6})>((?:(?!<#[0-9a-fA-F]{6}>).)*?)</(#[0-9a-fA-F]{6})>", Pattern.DOTALL);
    private static final Pattern HEX_CODE_IN_TEXT_PATTERN = Pattern.compile("&#[0-9a-fA-F]{6}|&x(&[0-9a-fA-F]){6}|</?#[0-9a-fA-F]{6}>");
    private static final Pattern LEADING_BLANK_PATTERN = Pattern.compile("\\G((?:\u00A7.)*)\\s+");
    private static final Pattern TRAILING_BLANK_PATTERN = Pattern.compile("(?:\u00A7.|\\s)+$");
    private static final TextCache CONVERTED_COLORS = new TextCache(TabListVariables::translateColorCodes);
    private static final TextCache TRIMMED_PREFIXES = new TextCache(TabListVariables::trimBlankEdges);
    private static final ThreadLocal<Boolean> READING_SHOWN_NAME = ThreadLocal.withInitial(() -> false);
    private static final int TICKS_PER_HOUR = 72_000;
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    public static String tablistChars(String template, ServerPlayer player) {
        MinecraftServer server = server(player);
        if (server == null || template == null) return "";
        return convertColorCodes(resolveServerPlaceholders(resolvePlayerPlaceholders(template, player), player, server));
    }

    private static String resolveServerPlaceholders(String template, ServerPlayer player, MinecraftServer server) {
        String output = ServerMetricsResolver.replacePlaceholders(template, server);

        if (output.contains("#SERVERNAME")) {
            String name = TabListConfig.serverName != null ? TabListConfig.serverName : "";
            output = output.replace("#SERVERNAME", name);
        }
        if (output.contains("#PLAYERCOUNT")) {
            output = output.replace("#PLAYERCOUNT", String.valueOf(getPlayerCount(server)));
        }
        output = replaceNetworkPlaceholders(output, getPlayerCount(server), remotePlayerCount());
        if (output.contains("#MEMORY")) {
            output = output.replace("#MEMORY", getMemoryUsage());
        }
        if (output.contains("#UPTIME")) {
            output = output.replace("#UPTIME", getServerUptime());
        }
        if (output.contains("#PING")) {
            output = output.replace("#PING", String.valueOf(getPlayerPing(player)));
        }
        if (output.contains("#RANK")) {
            output = output.replace("#RANK", getPlayerRank(player));
        }
        if (output.contains("#DIMENSION")) {
            output = output.replace("#DIMENSION", getDimensionSymbol(player));
        }
        if (output.contains("#HEALTH")) {
            output = output.replace("#HEALTH", getHealthSymbol(player));
        }
        if (output.contains("#MAXPLAYERS")) {
            output = output.replace("#MAXPLAYERS", String.valueOf(server.getMaxPlayers()));
        }
        if (output.contains("#PLAYERNAME")) {
            output = output.replace("#PLAYERNAME", profileName(player));
        }
        if (output.contains("#WORLD")) {
            //? if >=1.21.11 {
            /*output = output.replace("#WORLD", player.level().dimension().identifier().getPath());*/
            //?} else {
            output = output.replace("#WORLD", player.level().dimension().location().getPath());
            //?}
        }
        if (output.contains("#AFK")) {
            output = output.replace("#AFK", isAfk(player) ? "AFK" : "");
        }
        if (output.contains("#DATE") || output.contains("#TIME")) {
            LocalDateTime now = LocalDateTime.now();
            if (output.contains("#DATE")) {
                output = output.replace("#DATE", now.format(DATE_FORMATTER));
            }
            if (output.contains("#TIME")) {
                output = output.replace("#TIME", now.format(TIME_FORMATTER));
            }
        }
        output = output.replace("#N", "\n");
        return OptionalPlaceholders.INSTANCE.expand(output, player.getUUID());
    }

    public static String resolveDisplayName(ServerPlayer player) {
        return TabNameRenderer.render(nameInput(player));
    }

    /** The tab name as clients get it, carrying the mark of the player's name plate. */
    public static Component tabName(ServerPlayer player) {
        TabNameRenderer.Input input = nameInput(player);
        return PlateMarker.apply(parseColoredText(TabNameRenderer.render(input)), plate(player, input));
    }

    /** The plate marker for linked servers, with the name as {@link #peerName} shows it, or null. */
    static String peerPlate(ServerPlayer player) {
        return plate(player, shortenForPeers(player, nameInput(player, TabNameRenderer.NAME, false)));
    }

    private static String plate(ServerPlayer player, TabNameRenderer.Input input) {
        if (!TabListConfig.showCosmetics || !input.line().contains(TabNameRenderer.NAME)) return null;
        return PlateMarker.encode(BetterLevelingIntegration.cosmetics(player.getUUID()).plateRgb(), input.name().text());
    }

    /** Everything the tab name depends on; cheaper to compare than to render. */
    static TabNameRenderer.Input nameInput(ServerPlayer player) {
        MinecraftServer server = server(player);
        if (server == null) return nameInput(player, "", false);

        String ftbName = TabListConfig.nameFormattingProvider == NameFormattingProvider.FTB && FTBRanks.INSTANCE != null
                ? ftbNameTemplate(FTBRanks.INSTANCE, player)
                : null;
        String template = composeDisplayNameTemplate(TabListConfig.displayNameFormat, ftbName)
                .replace("{name}", TabNameRenderer.NAME);
        String line = resolvePlayerPlaceholders(template, player)
                .replace("{title}", TabNameRenderer.TITLE)
                .replace("{badge}", TabNameRenderer.BADGE);
        TabNameRenderer.Input whole = nameInput(player, resolveServerPlaceholders(line, player, server), isAfk(player));
        // A mod that builds the display name from this one needs the whole title, or its colors are not found.
        return READING_SHOWN_NAME.get() ? whole
                : TabNameWidth.fit(player, whole, profileName(player), TabNameWidth.budget(listedPlayers(server)));
    }

    /** The styled badge, title and name for linked servers, or null when only the plain profile name is left. */
    static String peerName(ServerPlayer player) {
        TabNameRenderer.Input input = nameInput(player, TabNameRenderer.NAME, false);
        boolean plain = input.decoration().isEmpty() && input.name().rgb().isEmpty()
                && input.name().text().equals(profileName(player));
        return plain ? null : TabNameRenderer.render(shortenForPeers(player, input));
    }

    private static TabNameRenderer.Input shortenForPeers(ServerPlayer player, TabNameRenderer.Input input) {
        return TabNameWidth.shorten(input, profileName(player), peerNameBudget(player));
    }

    /** Linked servers draw the server tag, rank and playtime in the same row. */
    private static int peerNameBudget(ServerPlayer player) {
        VirtualRoster.Entry nameless = new VirtualRoster.Entry(player.getUUID(), TabListConfig.peerSync.serverTag(),
                "", peerPrefix(player), playtimeHours(player), null, null);
        return TabNameWidth.budget(listedPlayers(server(player)))
                - TabNameWidth.width(VirtualRosterPackets.displayName(nameless));
    }

    private static int listedPlayers(MinecraftServer server) {
        return getPlayerCount(server) + remotePlayerCount();
    }

    private static TabNameRenderer.Input nameInput(ServerPlayer player, String line, boolean afk) {
        boolean named = line.contains(TabNameRenderer.NAME);
        boolean placed = line.contains(TabNameRenderer.TITLE) || line.contains(TabNameRenderer.BADGE);
        boolean automatic = named && TabListConfig.showCosmetics;
        NameCosmetics cosmetics = placed || automatic
                ? BetterLevelingIntegration.cosmetics(player.getUUID()) : NameCosmetics.EMPTY;
        String nickname = named ? FTBEssentialsIntegration.nickname(player) : "";
        String name = nickname.isEmpty() ? profileName(player) : nickname;
        TabNameRenderer.Decoration decoration = cosmetics.title().isEmpty() && cosmetics.badge().isEmpty()
                ? TabNameRenderer.Decoration.EMPTY
                : TabNameRenderer.Decoration.of(cosmetics, name, shownName(player));
        return new TabNameRenderer.Input(line,
                new TabNameRenderer.Literal(name, automatic ? cosmetics.nameRgb() : List.of()),
                decoration, automatic && !placed, afk);
    }

    /** The display name used in chat, or null when a mod builds that name from the tab name asked for here. */
    private static Component shownName(ServerPlayer player) {
        if (READING_SHOWN_NAME.get()) return null;
        READING_SHOWN_NAME.set(true);
        try {
            return player.getDisplayName();
        } finally {
            READING_SHOWN_NAME.set(false);
        }
    }

    private static boolean isAfk(ServerPlayer player) {
        return TabListConfig.afkEnabled
                && TabListUpdater.INSTANCE != null
                && TabListUpdater.INSTANCE.isPlayerAFK(player);
    }

    private static MinecraftServer server(ServerPlayer player) {
        //? if >=1.21.9 {
        /*return player.level().getServer();*/
        //?} else {
        return player.getServer();
        //?}
    }

    private static String profileName(ServerPlayer player) {
        //? if >=1.21.9 {
        /*return player.getGameProfile().name();*/
        //?} else {
        return player.getGameProfile().getName();
        //?}
    }

    /** The FTB Ranks name format, with the rank's configured gradient in place of its prefix. */
    static String ftbNameTemplate(FTBRanksIntegration ftbRanks, ServerPlayer player) {
        String format = ftbRanks.nameFormat(player);
        RankGradient gradient = ftbGradient(ftbRanks, player, format);
        return gradient == null ? format
                : gradient.template() + format.substring(FTBRanksIntegration.prefix(format).length());
    }

    /** {display_name} in the configured format wraps the FTB Ranks name; without it an FTB name replaces the format. */
    static String composeDisplayNameTemplate(String configured, String ftbName) {
        String format = configured == null ? "{name}" : configured;
        if (format.contains("{display_name}")) {
            return format.replace("{display_name}", ftbName == null ? "{name}" : ftbName);
        }
        return ftbName == null ? format : ftbName;
    }

    public static String resolvePlayerPlaceholders(String format, ServerPlayer player) {
        String result = format.replace("{name}", profileName(player));

        if (result.contains("{prefix}") || result.contains("{suffix}")
                || result.contains("{primary_group}") || result.contains("{rank}")) {
            LuckPermsIntegration.PlayerMetaData metaData = luckPermsMetaData(player);
            result = result.replace("{prefix}", metaData.prefix())
                    .replace("{suffix}", metaData.suffix())
                    .replace("{primary_group}", metaData.primaryGroup())
                    .replace("{rank}", TabListConfig.nameFormattingProvider == NameFormattingProvider.LP
                            ? metaData.primaryGroup() : getPlayerRank(player));
        }

        if (result.contains("{rank_prefix}")) {
            result = result.replace("{rank_prefix}", rankPrefix(player).placeholder());
        }
        if (result.contains("{playtime}")) {
            result = result.replace("{playtime}", playtimeLabel(playtimeHours(player)));
        }
        if (result.contains("{dimension}")) result = result.replace("{dimension}", getDimensionSymbol(player));
        if (result.contains("{health}")) result = result.replace("{health}", getHealthSymbol(player));
        if (result.contains("{world}")) result = result.replace("{world}", getPlayerWorld(player));
        if (result.contains("{ping}")) result = result.replace("{ping}", String.valueOf(getPlayerPing(player)));
        if (result.contains("{gamemode}")) {
            result = result.replace("{gamemode}", player.gameMode.getGameModeForPlayer().getName());
        }
        return result;
    }

    /** The gradient configured for the rank that supplies the player's prefix, or null. */
    public static RankGradient rankGradient(ServerPlayer player) {
        return TabListConfig.rankGradients.isEmpty() ? null : rankPrefix(player).gradient();
    }

    static String peerPrefix(ServerPlayer player) {
        return rankPrefix(player).text();
    }

    private static RankPrefix rankPrefix(ServerPlayer player) {
        return TabListConfig.nameFormattingProvider == NameFormattingProvider.NONE ? RankPrefix.EMPTY
                : rankPrefix(FTBRanks.INSTANCE, player, () -> luckPermsMetaData(player));
    }

    /** FTB Ranks wins; LuckPerms only fills in when FTB Ranks has no visible prefix. */
    static RankPrefix rankPrefix(FTBRanksIntegration ftbRanks, ServerPlayer player,
                                 Supplier<LuckPermsIntegration.PlayerMetaData> luckPerms) {
        String format = ftbRanks == null ? null : ftbRanks.nameFormat(player);
        String text = trimPrefix(convertColorCodes(FTBRanksIntegration.prefix(format)));
        if (!text.isEmpty()) {
            return RankPrefix.of(text, ftbGradient(ftbRanks, player, format));
        }
        LuckPermsIntegration.PlayerMetaData metaData = luckPerms.get();
        return RankPrefix.of(trimPrefix(convertColorCodes(metaData.prefix())),
                configuredGradient(metaData.primaryGroup(), metaData.prefix()));
    }

    private static RankGradient ftbGradient(FTBRanksIntegration ftbRanks, ServerPlayer player, String format) {
        if (format == null || TabListConfig.rankGradients.isEmpty()) return null;
        String rankId = ftbRanks.rankId(player, format);
        return rankId == null ? null : configuredGradient(rankId, FTBRanksIntegration.prefix(format));
    }

    private static RankGradient configuredGradient(String rankId, String rawPrefix) {
        return RankGradient.of(rawPrefix, TabListConfig.rankGradients.get(rankId.toLowerCase(Locale.ROOT)));
    }

    /** A resolved prefix as trimmed section-sign text; the gradient is null when the rank has none. */
    record RankPrefix(String text, RankGradient gradient) {

        static final RankPrefix EMPTY = new RankPrefix("", null);

        static RankPrefix of(String plain, RankGradient gradient) {
            return new RankPrefix(gradient == null ? plain : trimPrefix(convertColorCodes(gradient.template())), gradient);
        }

        String placeholder() {
            return gradient == null ? withTrailingSpace(text) : convertColorCodes(gradient.template());
        }
    }

    static int playtimeHours(ServerPlayer player) {
        return player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / TICKS_PER_HOUR;
    }

    /** Trims visible whitespace even when color codes surround it, such as "[Admin] \u00A7r". */
    static String trimPrefix(String prefix) {
        return TRIMMED_PREFIXES.convert(prefix);
    }

    private static String trimBlankEdges(String prefix) {
        String trimmed = TRAILING_BLANK_PATTERN.matcher(prefix).replaceFirst("");
        return LEADING_BLANK_PATTERN.matcher(trimmed).replaceAll("$1");
    }

    static String withTrailingSpace(String prefix) {
        return prefix.isEmpty() ? "" : prefix + " ";
    }

    static String playtimeLabel(int hours) {
        return "  " + hours + "h";
    }

    private static LuckPermsIntegration.PlayerMetaData luckPermsMetaData(ServerPlayer player) {
        return TabListConfig.nameFormattingProvider == NameFormattingProvider.LP && isLuckPermsLoaded()
                ? LuckPermsIntegration.getPlayerMetaData(player)
                : new LuckPermsIntegration.PlayerMetaData("", "", "");
    }

    private static String getPlayerWorld(ServerPlayer player) {
        //? if >=1.21.11 {
        /*return player.level().dimension().identifier().getPath();*/
        //?} else {
        return player.level().dimension().location().getPath();
        //?}
    }

    private static String getDimensionSymbol(ServerPlayer player) {
        if (Level.OVERWORLD.equals(player.level().dimension())) return "&a\u24CC&r";
        if (Level.NETHER.equals(player.level().dimension())) return "&c\u24C3&r";
        if (Level.END.equals(player.level().dimension())) return "&d\u24BA&r";
        return "&7" + getPlayerWorld(player) + "&r";
    }

    private static String getHealthSymbol(ServerPlayer player) {
        int health = Math.max(0, (int) Math.ceil(player.getHealth() + player.getAbsorptionAmount()));
        return "&c[" + health + "\u2764]&r";
    }

    private static String getPlayerRank(ServerPlayer player) {
        if (TabListConfig.nameFormattingProvider == NameFormattingProvider.LP && isLuckPermsLoaded()) {
            return LuckPermsIntegration.getPlayerMetaData(player).primaryGroup();
        }
        if (TabListConfig.nameFormattingProvider == NameFormattingProvider.FTB && FTBRanks.INSTANCE != null) {
            return FTBRanks.INSTANCE.rankName(player);
        }
        return "";
    }

    /** The player's {@link RankOrder} tier; Wardrobe cosmetics only count for players without a known rank. */
    static int getPlayerRankTier(ServerPlayer player) {
        int tier = rankTier(FTBRanks.INSTANCE, player,
                () -> isLuckPermsLoaded() ? LuckPermsIntegration.getGroupTier(player) : RankOrder.DEFAULT);
        return tier != RankOrder.DEFAULT ? tier
                : RankOrder.tier(null, 0, BetterLevelingIntegration.hasCosmetic(player.getUUID()));
    }

    /** A known FTB Ranks rank wins; LuckPerms is only asked when there is none. */
    static int rankTier(FTBRanksIntegration ftbRanks, ServerPlayer player, IntSupplier luckPermsTier) {
        int tier = ftbRanks == null ? RankOrder.DEFAULT : ftbRanks.rankTier(player);
        return tier == RankOrder.DEFAULT ? luckPermsTier.getAsInt() : tier;
    }

    /** Remembers the most recently used results of a conversion that depends on nothing but its text. */
    private static final class TextCache extends LinkedHashMap<String, String> {

        private static final int MAX_ENTRIES = 512;

        private final transient UnaryOperator<String> conversion;

        private TextCache(UnaryOperator<String> conversion) {
            super(16, 0.75f, true);
            this.conversion = conversion;
        }

        private synchronized String convert(String text) {
            String converted = get(text);
            if (converted == null) {
                converted = conversion.apply(text);
                put(text, converted);
            }
            return converted;
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > MAX_ENTRIES;
        }
    }

    private static final class OptionalPlaceholders {
        static final PlayerPlaceholders INSTANCE =
                PlayerPlaceholders.load(Services.PLATFORM::isModLoaded, TabListVariables.class.getClassLoader());
    }

    private static final class FTBRanks {
        static final FTBRanksIntegration INSTANCE = Services.PLATFORM.isModLoaded(FTBRanksIntegration.MOD_ID)
                ? FTBRanksIntegration.load(TabListVariables.class.getClassLoader()) : null;
    }

    private static boolean isLuckPermsLoaded() {
        return Services.PLATFORM.isModLoaded("luckperms");
    }

    static int playerLevel(UUID id) {
        return OptionalPlaceholders.INSTANCE.level(id);
    }

    static int remotePlayerCount() {
        TabListUpdater updater = TabListUpdater.INSTANCE;
        return updater == null ? 0 : updater.remoteCount();
    }

    static String replaceNetworkPlaceholders(String text, int localCount, int remoteCount) {
        return text.replace("{network_online}", String.valueOf(localCount + remoteCount))
                .replace("{remote_players}", String.valueOf(remoteCount));
    }

    private static int getPlayerCount(MinecraftServer server) {
        return server.getPlayerList().getPlayerCount();
    }

    private static String getMemoryUsage() {
        long usedMemory = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long maxMemory = Runtime.getRuntime().maxMemory();
        return String.format(Locale.ROOT, "%.1f MB / %.1f MB", usedMemory / 1048576.0, maxMemory / 1048576.0);
    }

    private static String getServerUptime() {
        long uptimeMillis = ManagementFactory.getRuntimeMXBean().getUptime();
        long seconds = (uptimeMillis / 1000) % 60;
        long minutes = (uptimeMillis / (1000 * 60)) % 60;
        long hours = (uptimeMillis / (1000 * 60 * 60)) % 24;
        long days = uptimeMillis / (1000 * 60 * 60 * 24);
        return days > 0
                ? String.format("%d days %02d:%02d:%02d", days, hours, minutes, seconds)
                : String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }

    private static int getPlayerPing(ServerPlayer player) {
        return player.connection.latency();
    }

    static String convertColorCodes(String text) {
        return CONVERTED_COLORS.convert(text);
    }

    private static String translateColorCodes(String text) {
        text = processGradients(text);

        Matcher hexMatcher = HEX_COLOR_PATTERN.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (hexMatcher.find()) {
            String hex = hexMatcher.group(1) != null ? hexMatcher.group(1) : hexMatcher.group(2);
            StringBuilder replacement = new StringBuilder("\u00A7x");
            for (char c : hex.toCharArray()) {
                replacement.append('\u00A7').append(c);
            }
            hexMatcher.appendReplacement(sb, Matcher.quoteReplacement(replacement.toString()));
        }
        hexMatcher.appendTail(sb);

        return COLOR_CODE_PATTERN.matcher(sb.toString()).replaceAll("\u00A7$1");
    }

    /**
     * Parses a string with legacy color codes (§X and §x§R§R§G§G§B§B) and returns a proper Component.
     * This is necessary because Component.literal() does NOT parse formatting codes.
     */
    public static Component parseColoredText(String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }

        MutableComponent result = Component.empty();
        StringBuilder currentText = new StringBuilder();
        Style currentStyle = Style.EMPTY;

        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);

            if (c == '\u00A7' && i + 1 < text.length()) {
                // Append any accumulated text with current style
                if (currentText.length() > 0) {
                    result.append(Component.literal(currentText.toString()).withStyle(currentStyle));
                    currentText = new StringBuilder();
                }

                char code = text.charAt(i + 1);

                // Check for hex color: §x§R§R§G§G§B§B
                if ((code == 'x' || code == 'X') && i + 13 < text.length()) {
                    StringBuilder hexBuilder = new StringBuilder();
                    boolean validHex = true;
                    for (int j = 0; j < 6; j++) {
                        int idx = i + 2 + (j * 2);
                        if (idx + 1 < text.length() && text.charAt(idx) == '\u00A7') {
                            char hexChar = text.charAt(idx + 1);
                            if (isHexChar(hexChar)) {
                                hexBuilder.append(hexChar);
                            } else {
                                validHex = false;
                                break;
                            }
                        } else {
                            validHex = false;
                            break;
                        }
                    }

                    if (validHex && hexBuilder.length() == 6) {
                        int rgb = Integer.parseInt(hexBuilder.toString(), 16);
                        currentStyle = currentStyle.withColor(TextColor.fromRgb(rgb));
                        i += 14; // Skip §x + 6 * (§ + hex char)
                        continue;
                    }
                }

                // Standard color codes
                ChatFormatting formatting = getFormatting(code);
                if (formatting != null) {
                    // Color codes are exactly the hex digits (&0-&9, &a-&f). Checked on the code
                    // because ChatFormatting.isColor() was removed in Minecraft 26.2.
                    if (isHexChar(code)) {
                        // Reset formatting modifiers when applying a new color
                        currentStyle = Style.EMPTY.withColor(formatting);
                    } else if (formatting == ChatFormatting.RESET) {
                        currentStyle = Style.EMPTY;
                    } else {
                        // Apply formatting modifier (bold, italic, etc.)
                        currentStyle = applyFormatting(currentStyle, formatting);
                    }
                    i += 2;
                    continue;
                }
            }

            currentText.append(c);
            i++;
        }

        // Append any remaining text
        if (currentText.length() > 0) {
            result.append(Component.literal(currentText.toString()).withStyle(currentStyle));
        }

        return result;
    }

    private static boolean isHexChar(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static ChatFormatting getFormatting(char code) {
        return switch (Character.toLowerCase(code)) {
            case '0' -> ChatFormatting.BLACK;
            case '1' -> ChatFormatting.DARK_BLUE;
            case '2' -> ChatFormatting.DARK_GREEN;
            case '3' -> ChatFormatting.DARK_AQUA;
            case '4' -> ChatFormatting.DARK_RED;
            case '5' -> ChatFormatting.DARK_PURPLE;
            case '6' -> ChatFormatting.GOLD;
            case '7' -> ChatFormatting.GRAY;
            case '8' -> ChatFormatting.DARK_GRAY;
            case '9' -> ChatFormatting.BLUE;
            case 'a' -> ChatFormatting.GREEN;
            case 'b' -> ChatFormatting.AQUA;
            case 'c' -> ChatFormatting.RED;
            case 'd' -> ChatFormatting.LIGHT_PURPLE;
            case 'e' -> ChatFormatting.YELLOW;
            case 'f' -> ChatFormatting.WHITE;
            case 'k' -> ChatFormatting.OBFUSCATED;
            case 'l' -> ChatFormatting.BOLD;
            case 'm' -> ChatFormatting.STRIKETHROUGH;
            case 'n' -> ChatFormatting.UNDERLINE;
            case 'o' -> ChatFormatting.ITALIC;
            case 'r' -> ChatFormatting.RESET;
            default -> null;
        };
    }

    private static Style applyFormatting(Style style, ChatFormatting formatting) {
        return switch (formatting) {
            case BOLD -> style.withBold(true);
            case ITALIC -> style.withItalic(true);
            case UNDERLINE -> style.withUnderlined(true);
            case STRIKETHROUGH -> style.withStrikethrough(true);
            case OBFUSCATED -> style.withObfuscated(true);
            default -> style;
        };
    }

    private static String processGradients(String text) {
        // Process MiniMessage-style gradients first: <gradient:#FF0000:#0000FF>text</gradient>
        Matcher miniMatcher = GRADIENT_MINIMESSAGE_PATTERN.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (miniMatcher.find()) {
            String colorsStr = miniMatcher.group(1);
            String innerText = miniMatcher.group(2);
            String[] colorHexes = colorsStr.split(":");
            List<int[]> stops = new ArrayList<>();
            for (String hex : colorHexes) {
                stops.add(parseHexColor(hex));
            }
            miniMatcher.appendReplacement(sb, Matcher.quoteReplacement(applyGradient(innerText, stops)));
        }
        miniMatcher.appendTail(sb);
        text = sb.toString();

        // Process TAB-style gradients: <#FF0000>text</#0000FF>
        Matcher tabMatcher = GRADIENT_TAB_PATTERN.matcher(text);
        sb = new StringBuilder();
        while (tabMatcher.find()) {
            String startHex = tabMatcher.group(1);
            String innerText = tabMatcher.group(2);
            String endHex = tabMatcher.group(3);
            List<int[]> stops = new ArrayList<>();
            stops.add(parseHexColor(startHex));
            stops.add(parseHexColor(endHex));
            tabMatcher.appendReplacement(sb, Matcher.quoteReplacement(applyGradient(innerText, stops)));
        }
        tabMatcher.appendTail(sb);

        return sb.toString();
    }

    private static int[] parseHexColor(String hex) {
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        return new int[]{
                Integer.parseInt(hex.substring(0, 2), 16),
                Integer.parseInt(hex.substring(2, 4), 16),
                Integer.parseInt(hex.substring(4, 6), 16)
        };
    }

    private static String applyGradient(String innerText, List<int[]> stops) {
        String stripped = HEX_CODE_IN_TEXT_PATTERN.matcher(innerText).replaceAll("");

        List<String> visibleChars = new ArrayList<>();
        List<String> formattingAtChar = new ArrayList<>();
        String activeFormatting = "";

        int index = 0;
        while (index < stripped.length()) {
            if (stripped.charAt(index) == '&' && index + 1 < stripped.length()) {
                char code = stripped.charAt(index + 1);
                if (getFormatting(code) != null) {
                    boolean clearsFormatting = isHexChar(code) || code == 'r' || code == 'R';
                    activeFormatting = clearsFormatting ? "" : activeFormatting + "\u00A7" + code;
                    index += 2;
                    continue;
                }
            }
            int next = stripped.offsetByCodePoints(index, 1);
            visibleChars.add(stripped.substring(index, next));
            formattingAtChar.add(activeFormatting);
            index = next;
        }

        int charCount = visibleChars.size();
        if (charCount == 0) {
            return stripped;
        }

        StringBuilder result = new StringBuilder();
        int segments = stops.size() - 1;

        for (int i = 0; i < charCount; i++) {
            double t = charCount == 1 ? 0.0 : (double) i / (charCount - 1);

            double segmentPos = t * segments;
            int segIndex = Math.min((int) segmentPos, segments - 1);
            double localT = segmentPos - segIndex;

            int[] startColor = stops.get(segIndex);
            int[] endColor = stops.get(segIndex + 1);

            int r = (int) Math.round(startColor[0] + (endColor[0] - startColor[0]) * localT);
            int g = (int) Math.round(startColor[1] + (endColor[1] - startColor[1]) * localT);
            int b = (int) Math.round(startColor[2] + (endColor[2] - startColor[2]) * localT);

            r = Math.max(0, Math.min(255, r));
            g = Math.max(0, Math.min(255, g));
            b = Math.max(0, Math.min(255, b));

            String hexColor = String.format("\u00A7x\u00A7%x\u00A7%x\u00A7%x\u00A7%x\u00A7%x\u00A7%x",
                    (r >> 4) & 0xF, r & 0xF,
                    (g >> 4) & 0xF, g & 0xF,
                    (b >> 4) & 0xF, b & 0xF);

            result.append(hexColor).append(formattingAtChar.get(i)).append(visibleChars.get(i));
        }

        return result.toString();
    }
}
