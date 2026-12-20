package com.sennecools.tablist;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OwnedTeamTrackerTest {

    @Test
    void doesNotClaimAPreExistingTeamWithTheSameName() {
        OwnedTeamTracker<Object> tracker = new OwnedTeamTracker<>();
        Object existingTeam = new Object();

        assertFalse(tracker.owns("tl_00001", existingTeam));
    }

    @Test
    void releasesOnlyTeamsCreatedByThisUpdater() {
        OwnedTeamTracker<Object> tracker = new OwnedTeamTracker<>();
        Object ownedTeam = new Object();
        Object externalTeam = new Object();
        Map<String, Object> scoreboard = new HashMap<>();
        scoreboard.put("tl_00001", ownedTeam);
        scoreboard.put("tl_legacy", externalTeam);
        tracker.track("tl_00001", ownedTeam);

        assertEquals(Set.of(ownedTeam), Set.copyOf(tracker.releaseUnused(Set.of(), scoreboard::get)));
        assertEquals(externalTeam, scoreboard.get("tl_legacy"));
    }

    @Test
    void dropsOwnershipWhenANameIsReusedByAnotherTeam() {
        OwnedTeamTracker<Object> tracker = new OwnedTeamTracker<>();
        Object originalTeam = new Object();
        Object replacementTeam = new Object();
        tracker.track("tl_00001", originalTeam);

        assertFalse(tracker.owns("tl_00001", replacementTeam));
        assertTrue(tracker.releaseUnused(Set.of(), name -> replacementTeam).isEmpty());
    }
}
