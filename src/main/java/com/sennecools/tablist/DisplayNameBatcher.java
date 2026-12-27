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

    private final Map<UUID, Object> inputs = new HashMap<>();

    /** Compares the values a name is rendered from, so only new and changed entries are rendered and sent. */
    <T> void update(Collection<T> entries, Function<T, UUID> uuidGetter, Function<T, ?> inputGetter,
                    Consumer<List<T>> changedEntriesConsumer) {
        List<T> changedEntries = new ArrayList<>();
        for (T entry : entries) {
            Object input = Objects.requireNonNull(inputGetter.apply(entry), "input");
            if (!input.equals(inputs.put(uuidGetter.apply(entry), input))) {
                changedEntries.add(entry);
            }
        }

        if (!changedEntries.isEmpty()) {
            changedEntriesConsumer.accept(changedEntries);
        }
    }

    /** The input of the last update, or null for an entry that was not in it. */
    Object input(UUID uuid) {
        return inputs.get(uuid);
    }

    void clear() {
        inputs.clear();
    }

    void remove(UUID uuid) {
        inputs.remove(uuid);
    }
}
