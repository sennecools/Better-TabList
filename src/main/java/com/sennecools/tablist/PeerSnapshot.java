package com.sennecools.tablist;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

public record PeerSnapshot(String serverName, String serverTag, List<Player> players) {

    public PeerSnapshot {
        Objects.requireNonNull(serverName, "serverName");
        Objects.requireNonNull(serverTag, "serverTag");
        players = List.copyOf(players);
    }

    public record Player(UUID uuid, String name, int level, String textureValue, String textureSignature,
                         String prefix, int playtimeHours, Integer rankTier, String styledName, String plate) {

        static final int MAX_STYLED_NAME_TEXT = 192;
        static final int MAX_STYLED_NAME_LENGTH = 4096;
        private static final Pattern FORMATTING_CODE = Pattern.compile("\u00A7[0-9a-fk-orxA-FK-ORX]");

        // Peers running an older version omit prefix, rankTier, styledName and plate; an unknown value stays null.
        public Player {
            Objects.requireNonNull(uuid, "uuid");
            Objects.requireNonNull(name, "name");
            prefix = Objects.requireNonNullElse(prefix, "");
            styledName = isUsable(styledName) ? styledName : null;
            plate = plate != null && PlateMarker.valid(plate) ? plate : null;
        }

        public Player(UUID uuid, String name, int level, String textureValue, String textureSignature,
                      String prefix, int playtimeHours, Integer rankTier, String styledName) {
            this(uuid, name, level, textureValue, textureSignature, prefix, playtimeHours, rankTier, styledName, null);
        }

        public Player(UUID uuid, String name, int level, String textureValue, String textureSignature,
                      String prefix, int playtimeHours, Integer rankTier) {
            this(uuid, name, level, textureValue, textureSignature, prefix, playtimeHours, rankTier, null);
        }

        public Player(UUID uuid, String name, int level, String textureValue, String textureSignature,
                      String prefix, int playtimeHours) {
            this(uuid, name, level, textureValue, textureSignature, prefix, playtimeHours, null);
        }

        public Player(UUID uuid, String name, int level) {
            this(uuid, name, level, null, null, "", 0);
        }

        private static boolean isUsable(String styledName) {
            if (styledName == null || styledName.length() > MAX_STYLED_NAME_LENGTH
                    || styledName.chars().anyMatch(Character::isISOControl)) {
                return false;
            }
            String text = FORMATTING_CODE.matcher(styledName).replaceAll("");
            return !text.isBlank() && text.length() <= MAX_STYLED_NAME_TEXT;
        }
    }
}
