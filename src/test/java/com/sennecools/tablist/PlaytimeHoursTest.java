//? if fabric {
package com.sennecools.tablist;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stats;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PlaytimeHoursTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void playtimeIsRoundedDownToWholeHours() {
        assertEquals(0, TabListVariables.playtimeHours(playerWithPlayTicks(71_999)));
        assertEquals(1, TabListVariables.playtimeHours(playerWithPlayTicks(72_000)));
        assertEquals(123, TabListVariables.playtimeHours(playerWithPlayTicks(123 * 72_000 + 500)));
    }

    private static ServerPlayer playerWithPlayTicks(int ticks) {
        ServerStatsCounter stats = mock(ServerStatsCounter.class);
        when(stats.getValue(Stats.CUSTOM.get(Stats.PLAY_TIME))).thenReturn(ticks);
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.getStats()).thenReturn(stats);
        return player;
    }
}
//?}
