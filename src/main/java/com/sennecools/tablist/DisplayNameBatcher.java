package com.sennecools.tablist;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

final class DisplayNameBatcher {

    private final Map<UUID, String> displayNames = new HashMap<>();

    <T> void update(Collection<T> entries, Function<T, UUID> uuidGetter, Function<T, String> displayNameGetter,
                    Consumer<List<T>> changedEntriesConsumer) {
        List<T> changedEntries = new ArrayList<>();
        for (T entry : entries) {
            UUID uuid = uuidGetter.apply(entry);
            String displayName = displayNameGetter.apply(entry);
            boolean hadDisplayName = displayNames.containsKey(uuid);
            String previousDisplayName = displayNames.put(uuid, displayName);
            if (!hadDisplayName || !Objects.equals(displayName, previousDisplayName)) {
                changedEntries.add(entry);
            }
        }

        if (!changedEntries.isEmpty()) {
            changedEntriesConsumer.accept(changedEntries);
        }
    }

    void clear() {
        displayNames.clear();
    }

    void remove(UUID uuid) {
        displayNames.remove(uuid);
    }
}
