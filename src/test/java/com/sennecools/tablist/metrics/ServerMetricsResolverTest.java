package com.sennecools.tablist.metrics;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

class ServerMetricsResolverTest {

    @AfterEach
    void clearSample() {
        ServerMetricsResolver.reset();
    }

    @Test
    void vanillaDoesNotInventRollingAveragesOrPercentiles() {
        String result = ServerMetricsResolver.replacePlaceholders(
                "#TPS #CTPS #MSPT #CMSPT #TPS_1M #CTPS_5M #MSPT_P95 #CMSPT_P95",
                () -> ServerMetricsResolver.vanillaMetrics(40.0, Double.NaN));
        assertEquals("20.0 &a20.0 40.0 &a40.0 N/A N/A N/A N/A", result);
    }

    @Test
    void samplesOncePerUpdateAndResetsForNextUpdate() {
        Object server = new Object();
        AtomicInteger polls = new AtomicInteger();
        Supplier<ServerMetrics> supplier = () -> ServerMetricsResolver.sample(server,
                () -> ServerMetricsResolver.vanillaMetrics(polls.incrementAndGet() == 1 ? 100.0 : 50.0, Double.NaN));
        assertEquals("&c10.0 &c100.0", ServerMetricsResolver.replacePlaceholders("#CTPS #CMSPT", supplier));
        assertEquals("100.0", ServerMetricsResolver.replacePlaceholders("#MSPT", supplier));
        assertEquals(1, polls.get());
        ServerMetricsResolver.reset();
        assertEquals("&a20.0 &e50.0", ServerMetricsResolver.replacePlaceholders("#CTPS #CMSPT", supplier));
        assertEquals(2, polls.get());
    }

    @Test
    void readsTheProcessLoadOncePerUpdateAndOnlyWhenShown() {
        Object server = new Object();
        AtomicInteger reads = new AtomicInteger();
        Supplier<ServerMetrics> unread = () -> ServerMetricsResolver.sample(server,
                () -> ServerMetricsResolver.vanillaMetrics(50.0, ServerMetricsResolver.UNREAD_CPU));
        Supplier<ServerMetrics> shown = () -> ServerMetricsResolver.withCpu(unread.get(),
                () -> reads.incrementAndGet() * 40.0);

        assertEquals("20.0 50.0", ServerMetricsResolver.replacePlaceholders("#TPS #MSPT", unread));
        assertEquals(0, reads.get());
        assertEquals("20.0 40.0 &a40.0", ServerMetricsResolver.replacePlaceholders("#TPS #CPU #CCPU", shown));
        assertEquals("40.0", ServerMetricsResolver.replacePlaceholders("#CPU", shown));
        assertEquals(1, reads.get());
        ServerMetricsResolver.reset();
        assertEquals("&e80.0", ServerMetricsResolver.replacePlaceholders("#CCPU", shown));
        assertEquals(2, reads.get());
    }

    @Test
    void unavailableProcessLoadAndSparkLoadAreNotReadAgain() {
        ServerMetrics unavailable = ServerMetricsResolver.vanillaMetrics(50.0, Double.NaN);
        assertSame(unavailable, ServerMetricsResolver.withCpu(unavailable, () -> {
            throw new AssertionError("A sampled load must not be read again");
        }));
        assertEquals("N/A N/A", ServerMetricsResolver.replacePlaceholders("#CPU #CCPU", () -> unavailable));
    }

    @Test
    void longerNamesWinOverTheirShorterAliases() {
        ServerMetrics metrics = new ServerMetrics(20.0, 19.0, 16.0, 10.0, 45.0, 90.0);
        assertEquals("19.0 16.0 &a19.0 &e16.0 20.0 &a20.0 45.0 &e45.0 10.0 &a10.0 90.0 &c90.0",
                ServerMetricsResolver.replacePlaceholders("#TPS_1M #TPS_5M #CTPS_1M #CTPS_5M #TPS #CTPS "
                        + "#MSPT_P95 #CMSPT_P95 #MSPT #CMSPT #CPU #CCPU", () -> metrics));
    }

    @Test
    void leavesTemplatesWithoutMetricsUntouched() {
        assertEquals("{name} #AFK", ServerMetricsResolver.replacePlaceholders("{name} #AFK", () -> {
            throw new AssertionError("Templates without metrics must not poll the provider");
        }));
    }

    @Test
    void numbersAreLocaleIndependent() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            assertEquals("42.5", ServerMetricsResolver.replacePlaceholders("#MSPT",
                    () -> ServerMetricsResolver.vanillaMetrics(42.5, Double.NaN)));
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    void optionalSparkApiCanBeAbsentAtRuntime() {
        assertNull(getClass().getClassLoader().getResource("me/lucko/spark/api/SparkProvider.class"));
        assertNull(ServerMetricsResolver.pollSpark());
    }
}
