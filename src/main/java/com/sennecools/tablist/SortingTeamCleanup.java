package com.sennecools.tablist;

import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.regex.Pattern;

final class SortingTeamCleanup {

    private static final Pattern GENERATED_TEAM_NAME = Pattern.compile("^tl_[0-9]+$");

    private SortingTeamCleanup() {
    }

    static void removeStaleTeams(Scoreboard scoreboard) {
        for (PlayerTeam team : new ArrayList<>(scoreboard.getPlayerTeams())) {
            if (GENERATED_TEAM_NAME.matcher(team.getName()).matches()) {
                scoreboard.removePlayerTeam(team);
            }
        }
    }
}
