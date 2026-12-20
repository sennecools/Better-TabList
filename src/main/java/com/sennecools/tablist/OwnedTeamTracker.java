package com.sennecools.tablist;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

final class OwnedTeamTracker<T> {

    private final Map<String, T> teams = new HashMap<>();

    void track(String name, T team) {
        teams.put(name, team);
    }

    boolean owns(String name, T team) {
        T ownedTeam = teams.get(name);
        if (ownedTeam == team && ownedTeam != null) {
            return true;
        }
        if (ownedTeam != null) {
            teams.remove(name);
        }
        return false;
    }

    List<T> releaseUnused(Set<String> neededNames, Function<String, T> currentTeam) {
        List<T> unusedTeams = new ArrayList<>();
        for (var iterator = teams.entrySet().iterator(); iterator.hasNext(); ) {
            Map.Entry<String, T> entry = iterator.next();
            if (currentTeam.apply(entry.getKey()) != entry.getValue()) {
                iterator.remove();
            } else if (!neededNames.contains(entry.getKey())) {
                unusedTeams.add(entry.getValue());
                iterator.remove();
            }
        }
        return unusedTeams;
    }

    T release(String name, T team) {
        return owns(name, team) && teams.remove(name, team) ? team : null;
    }
}
