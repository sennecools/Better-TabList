package com.sennecools.tablist;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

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

    @Test
    void comparesInputsByValueAndNeverRendersIdleEntries() {
        Tab tab = new Tab(60);
        tab.refresh();
        assertEquals(new Cost(1, 60, 60), tab.cost());

        for (int round = 0; round < 100; round++) {
            tab.refresh();
        }

        assertEquals(new Cost(1, 60, 60), tab.cost());
    }

    @Test
    void oneChangedInputCostsOneRenderAndOneEntry() {
        Tab tab = new Tab(60);
        tab.refresh();
        tab.forgetCost();

        tab.titles.put(tab.online.get(17), "Voidwalker");
        for (int round = 0; round < 100; round++) {
            tab.refresh();
        }

        assertEquals(new Cost(1, 1, 1), tab.cost());
    }

    @Test
    void joinAndRejoinCostOneEntryAndLogoutCostsNothing() {
        Tab tab = new Tab(60);
        tab.refresh();
        tab.forgetCost();

        UUID joiner = tab.join("Joiner");
        tab.refresh();
        tab.refresh();
        assertEquals(new Cost(1, 1, 1), tab.cost());

        tab.forgetCost();
        tab.logout(joiner);
        tab.refresh();
        assertEquals(new Cost(0, 0, 0), tab.cost());

        tab.join("Joiner");
        tab.refresh();
        assertEquals(new Cost(1, 1, 1), tab.cost());
    }

    @Test
    void reloadSendsEveryEntryOnceInOneBatch() {
        Tab tab = new Tab(60);
        tab.refresh();
        tab.forgetCost();

        tab.batcher.clear();
        tab.refresh();
        tab.refresh();

        assertEquals(new Cost(1, 60, 60), tab.cost());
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

    private record Input(String line, String title) {
    }

    private record Cost(int packets, int entries, int renders) {
    }

    /** Hands the batcher a fresh but equal input every round, as resolving placeholders does. */
    private static final class Tab {
        private final DisplayNameBatcher batcher = new DisplayNameBatcher();
        private final List<UUID> online = new ArrayList<>();
        private final Map<UUID, String> titles = new HashMap<>();
        private int packets;
        private int entries;
        private int renders;

        private Tab(int players) {
            for (int i = 0; i < players; i++) {
                join("Player" + i);
            }
        }

        private UUID join(String name) {
            UUID uuid = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
            online.add(uuid);
            return uuid;
        }

        private void logout(UUID uuid) {
            online.remove(uuid);
            batcher.remove(uuid);
        }

        private void refresh() {
            batcher.update(online, Function.identity(),
                    uuid -> new Input("[ATM10] " + uuid, titles.getOrDefault(uuid, "")), changed -> {
                        packets++;
                        entries += changed.size();
                        changed.forEach(uuid -> renders++);
                    });
        }

        private Cost cost() {
            return new Cost(packets, entries, renders);
        }

        private void forgetCost() {
            packets = 0;
            entries = 0;
            renders = 0;
        }
    }
}
