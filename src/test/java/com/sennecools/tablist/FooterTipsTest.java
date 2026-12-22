package com.sennecools.tablist;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FooterTipsTest {

    private static final List<String> TIPS = List.of("first", "second", "third");

    @Test
    void keepsTheTipUntilTheIntervalElapses() {
        assertEquals("first", FooterTips.current(TIPS, 15, 0));
        assertEquals("first", FooterTips.current(TIPS, 15, TimeUnit.SECONDS.toNanos(15) - 1));
        assertEquals("second", FooterTips.current(TIPS, 15, TimeUnit.SECONDS.toNanos(15)));
    }

    @Test
    void wrapsAroundAfterTheLastTip() {
        assertEquals("third", FooterTips.current(TIPS, 15, TimeUnit.SECONDS.toNanos(30)));
        assertEquals("first", FooterTips.current(TIPS, 15, TimeUnit.SECONDS.toNanos(45)));
    }

    @Test
    void honoursTheConfiguredInterval() {
        assertEquals("second", FooterTips.current(TIPS, 1, TimeUnit.SECONDS.toNanos(1)));
        assertEquals("first", FooterTips.current(TIPS, 60, TimeUnit.SECONDS.toNanos(59)));
    }

    @Test
    void emptyTipsLeaveTheFooterUntouched() {
        String tip = FooterTips.current(List.of(), 15, TimeUnit.SECONDS.toNanos(100));

        assertEquals("&7Online", FooterTips.append("&7Online", tip));
        assertEquals("", FooterTips.append("", tip));
    }

    @Test
    void appendsTheTipOnItsOwnLineWithResetFormatting() {
        assertEquals("&lOnline#N&r&eVote daily", FooterTips.append("&lOnline", "&eVote daily"));
    }

    @Test
    void showsOnlyTheTipWhenTheFooterIsEmpty() {
        assertEquals("&eVote daily", FooterTips.append("", "&eVote daily"));
    }
}
