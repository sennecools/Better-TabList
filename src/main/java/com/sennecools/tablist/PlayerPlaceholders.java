package com.sennecools.tablist;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

/** Per-player placeholders from optional SimpleEconomy and Better Leveling; both are read reflectively. */
final class PlayerPlaceholders {

    private static final int MAX_TOKEN_LENGTH = "{balance_formatted}".length();

    private final SimpleEconomyIntegration economy;
    private final BetterLevelingIntegration leveling;

    private PlayerPlaceholders(SimpleEconomyIntegration economy, BetterLevelingIntegration leveling) {
        this.economy = economy;
        this.leveling = leveling;
    }

    static PlayerPlaceholders load(Predicate<String> loaded, ClassLoader loader) {
        Objects.requireNonNull(loaded, "loaded");
        Objects.requireNonNull(loader, "loader");
        return new PlayerPlaceholders(
                loaded.test(SimpleEconomyIntegration.MOD_ID) ? SimpleEconomyIntegration.load(loader) : null,
                loaded.test(BetterLevelingIntegration.MOD_ID) ? BetterLevelingIntegration.load(loader) : null);
    }

    String expand(String template, UUID player) {
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(player, "player");
        int open = template.indexOf('{');
        if (open < 0) {
            return template;
        }
        Lookup lookup = new Lookup(player);
        StringBuilder out = new StringBuilder(template.length());
        int cursor = 0;
        while (open >= 0) {
            int close = template.indexOf('}', open + 1);
            if (close < 0) {
                break;
            }
            String value = close - open + 1 > MAX_TOKEN_LENGTH ? null : lookup.resolve(template.substring(open + 1, close));
            if (value == null) {
                open = template.indexOf('{', open + 1);
                continue;
            }
            out.append(template, cursor, open).append(value);
            cursor = close + 1;
            open = template.indexOf('{', cursor);
        }
        return out.append(template, cursor, template.length()).toString();
    }

    /** Committed Better Leveling level, or 0 when the mod or the player's progression is absent. */
    int level(UUID player) {
        Objects.requireNonNull(player, "player");
        BetterLevelingIntegration.Progress progress = leveling == null ? null : leveling.progress(player);
        Integer level = progress == null ? null : progress.level();
        return level == null ? 0 : level;
    }

    private final class Lookup {

        private final UUID player;
        private SimpleEconomyIntegration.Account account;
        private boolean balanceResolved;
        private Long balance;
        private boolean progressResolved;
        private BetterLevelingIntegration.Progress progress;

        private Lookup(UUID player) {
            this.player = player;
        }

        String resolve(String name) {
            return switch (name) {
                case "balance" -> text(balance());
                case "balance_formatted" -> {
                    Long amount = balance();
                    yield amount == null ? "" : text(account.format(amount));
                }
                case "level" -> progress() == null ? "" : text(progress.level());
                case "xp" -> progress() == null ? "" : text(progress.xp());
                case "star" -> progress() == null ? "" : text(progress.star());
                case "title" -> progress() == null ? "" : text(progress.title());
                case "badge" -> progress() == null ? "" : text(progress.badge());
                default -> null;
            };
        }

        private Long balance() {
            if (!balanceResolved) {
                balanceResolved = true;
                account = economy == null ? null : economy.account();
                balance = account == null ? null : account.balance(player);
            }
            return balance;
        }

        private BetterLevelingIntegration.Progress progress() {
            if (!progressResolved) {
                progressResolved = true;
                progress = leveling == null ? null : leveling.progress(player);
            }
            return progress;
        }

        private static String text(Object value) {
            return value == null ? "" : value.toString();
        }
    }
}
