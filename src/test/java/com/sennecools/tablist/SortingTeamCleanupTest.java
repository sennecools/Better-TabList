package com.sennecools.tablist;

import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SortingTeamCleanupTest {

    @Test
    void removesStaleGeneratedTeamAtStartupAndPreservesUnrelatedTeams() {
        Map<String, PlayerTeam> teams = new LinkedHashMap<>();
        Map<String, PlayerTeam> playerTeams = new HashMap<>();
        PlayerTeam stale = team("tl_00001", "Alex", teams, playerTeams);
        PlayerTeam custom = team("tl_custom", "Sam", teams, playerTeams);
        Scoreboard scoreboard = mock(Scoreboard.class);
        when(scoreboard.getPlayerTeams()).thenAnswer(invocation -> List.copyOf(teams.values()));
        when(scoreboard.getPlayerTeam(anyString()))
                .thenAnswer(invocation -> teams.get(invocation.getArgument(0, String.class)));
        when(scoreboard.getPlayersTeam(anyString()))
                .thenAnswer(invocation -> playerTeams.get(invocation.getArgument(0, String.class)));
        doAnswer(invocation -> {
            PlayerTeam removed = invocation.getArgument(0);
            teams.remove(removed.getName());
            playerTeams.values().removeIf(team -> team == removed);
            return null;
        }).when(scoreboard).removePlayerTeam(any(PlayerTeam.class));

        SortingTeamCleanup.removeStaleTeams(scoreboard);

        assertNull(scoreboard.getPlayerTeam("tl_00001"));
        assertNull(scoreboard.getPlayersTeam("Alex"));
        assertSame(custom, scoreboard.getPlayerTeam("tl_custom"));
        assertSame(custom, scoreboard.getPlayersTeam("Sam"));
        assertEquals(Set.of("Sam"), custom.getPlayers());
        verify(scoreboard).removePlayerTeam(stale);
        verify(scoreboard, never()).removePlayerTeam(custom);
    }

    private static PlayerTeam team(String name, String player, Map<String, PlayerTeam> teams,
                                   Map<String, PlayerTeam> playerTeams) {
        PlayerTeam team = mock(PlayerTeam.class);
        when(team.getName()).thenReturn(name);
        when(team.getPlayers()).thenReturn(Set.of(player));
        teams.put(name, team);
        playerTeams.put(player, team);
        return team;
    }
}
