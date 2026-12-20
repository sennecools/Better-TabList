package com.sennecools.tablist;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DisplayNameBatcherTest {

    @Test
    void sendsAllInitialEntriesInOneBatch() {
        DisplayNameBatcher batcher = new DisplayNameBatcher();
        Entry alex = entry("Alex", "Alex");
        Entry sam = entry("Sam", "Sam");
        List<List<Entry>> batches = new ArrayList<>();

        batcher.update(List.of(alex, sam), Entry::uuid, Entry::displayName, batches::add);

        assertEquals(List.of(List.of(alex, sam)), batches);
    }

    @Test
    void skipsUnchangedEntries() {
        DisplayNameBatcher batcher = new DisplayNameBatcher();
        Entry alex = entry("Alex", "Alex");
        List<List<Entry>> batches = new ArrayList<>();
        batcher.update(List.of(alex), Entry::uuid, Entry::displayName, batches::add);

        batcher.update(List.of(alex), Entry::uuid, Entry::displayName, batches::add);

        assertEquals(List.of(List.of(alex)), batches);
    }

    @Test
    void sendsOneChangedEntry() {
        DisplayNameBatcher batcher = new DisplayNameBatcher();
        Entry alex = entry("Alex", "Alex");
        List<List<Entry>> batches = new ArrayList<>();
        batcher.update(List.of(alex), Entry::uuid, Entry::displayName, batches::add);

        alex.displayName = "[Admin] Alex";
        batcher.update(List.of(alex), Entry::uuid, Entry::displayName, batches::add);

        assertEquals(List.of(List.of(alex), List.of(alex)), batches);
    }

    @Test
    void sendsMultipleChangedEntriesInOneBatch() {
        DisplayNameBatcher batcher = new DisplayNameBatcher();
        Entry alex = entry("Alex", "Alex");
        Entry sam = entry("Sam", "Sam");
        List<List<Entry>> batches = new ArrayList<>();
        batcher.update(List.of(alex, sam), Entry::uuid, Entry::displayName, batches::add);

        alex.displayName = "[Admin] Alex";
        sam.displayName = "[Mod] Sam";
        batcher.update(List.of(alex, sam), Entry::uuid, Entry::displayName, batches::add);

        assertEquals(List.of(List.of(alex, sam), List.of(alex, sam)), batches);
    }

    @Test
    void sendsAnAfkDisplayNameChange() {
        DisplayNameBatcher batcher = new DisplayNameBatcher();
        Entry alex = entry("Alex", "Alex");
        List<List<Entry>> batches = new ArrayList<>();
        batcher.update(List.of(alex), Entry::uuid, Entry::displayName, batches::add);

        alex.displayName = "Alex &7AFK";
        batcher.update(List.of(alex), Entry::uuid, Entry::displayName, batches::add);

        assertEquals(List.of(List.of(alex), List.of(alex)), batches);
    }

    @Test
    void clearMakesEntriesChangedAgain() {
        DisplayNameBatcher batcher = new DisplayNameBatcher();
        Entry alex = entry("Alex", "Alex");
        List<List<Entry>> batches = new ArrayList<>();
        batcher.update(List.of(alex), Entry::uuid, Entry::displayName, batches::add);

        batcher.clear();
        batcher.update(List.of(alex), Entry::uuid, Entry::displayName, batches::add);

        assertEquals(List.of(List.of(alex), List.of(alex)), batches);
    }

    @Test
    void removalMakesReconnectedEntryChangedAgain() {
        DisplayNameBatcher batcher = new DisplayNameBatcher();
        Entry alex = entry("Alex", "Alex");
        List<List<Entry>> batches = new ArrayList<>();
        batcher.update(List.of(alex), Entry::uuid, Entry::displayName, batches::add);

        batcher.remove(alex.uuid);
        batcher.update(List.of(alex), Entry::uuid, Entry::displayName, batches::add);

        assertEquals(List.of(List.of(alex), List.of(alex)), batches);
    }

    @Test
    void skipsAnEmptyInput() {
        DisplayNameBatcher batcher = new DisplayNameBatcher();
        List<List<Entry>> batches = new ArrayList<>();

        batcher.update(List.of(), Entry::uuid, Entry::displayName, batches::add);

        assertEquals(List.of(), batches);
    }

    private static Entry entry(String name, String displayName) {
        return new Entry(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), displayName);
    }

    private static final class Entry {
        private final UUID uuid;
        private String displayName;

        private Entry(UUID uuid, String displayName) {
            this.uuid = uuid;
            this.displayName = displayName;
        }

        private UUID uuid() {
            return uuid;
        }

        private String displayName() {
            return displayName;
        }
    }
}
