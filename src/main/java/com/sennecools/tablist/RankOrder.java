package com.sennecools.tablist;

import java.util.Locale;

/** Rank order of the player list: the lowest tier first, then by name. */
final class RankOrder {

    static final int WARDROBE = 9;
    static final int DEFAULT = 10;

    private RankOrder() {
    }

    /** Power only counts when there is no id (null), so an unknown id such as vip is never promoted by its power. */
    static int tier(String rankId, int power, boolean cosmetic) {
        int tier = rankId == null ? tierOfPower(power) : tierOfId(rankId);
        return tier == DEFAULT && cosmetic ? WARDROBE : tier;
    }

    private static int tierOfId(String rankId) {
        return switch (rankId.toLowerCase(Locale.ROOT)) {
            case "owner" -> 0;
            case "admin" -> 1;
            case "moderator", "mod" -> 2;
            case "insanium", "insanium_essence" -> 3;
            case "supremium", "supremium_essence" -> 4;
            case "imperium", "imperium_essence" -> 5;
            case "tertium", "tertium_essence" -> 6;
            case "prudentium", "prudentium_essence" -> 7;
            case "inferium", "inferium_essence" -> 8;
            default -> DEFAULT;
        };
    }

    /** The exact powers of the server ranks; 50 is left out because imperium shares it with vip. */
    private static int tierOfPower(int power) {
        return switch (power) {
            case 2000 -> 0;
            case 1000 -> 1;
            case 900 -> 2;
            case 70 -> 3;
            case 60 -> 4;
            case 40 -> 6;
            case 30 -> 7;
            case 20 -> 8;
            default -> DEFAULT;
        };
    }

    static int compare(int leftTier, String leftName, int rightTier, String rightName) {
        int byTier = Integer.compare(leftTier, rightTier);
        return byTier != 0 ? byTier : String.CASE_INSENSITIVE_ORDER.compare(leftName, rightName);
    }
}
