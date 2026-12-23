package com.sennecools.tablist;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record PeerSnapshot(String serverName, String serverTag, List<Player> players) {

    public PeerSnapshot {
        Objects.requireNonNull(serverName, "serverName");
        Objects.requireNonNull(serverTag, "serverTag");
        players = List.copyOf(players);
    }

    public record Player(UUID uuid, String name, int level, String textureValue, String textureSignature,
                         String prefix, int playtimeHours) {

        public Player {
            Objects.requireNonNull(uuid, "uuid");
            Objects.requireNonNull(name, "name");
            // Peers running an older version omit this field.
            prefix = Objects.requireNonNullElse(prefix, "");
        }

        public Player(UUID uuid, String name, int level) {
            this(uuid, name, level, null, null, "", 0);
        }
    }
}
