package dev.kanso.tv;

import org.junit.Test;

import static org.junit.Assert.*;

public class FramePacerTest {
    private static final long TICK = 16_666_667L;

    @Test public void matchesCommonTvRefreshRatesAndCapsHighRefreshAtSixty() {
        for (float hz : new float[]{30, 50, 59.94f, 60, 120}) {
            FramePacer pacer = new FramePacer(hz);
            int draws = 0;
            for (int i = 0; i < 600; i++) {
                if (pacer.due(Math.round(i * 1_000_000_000.0 / hz))) draws++;
            }
            assertEquals("Display " + hz, hz == 120 ? 300 : 600, draws);
        }
    }

    @Test public void oneStallAndASleepGapDoNotTriggerFallback() {
        FramePacer pacer = new FramePacer(60);
        for (int i = 0; i < 360; i++) {
            if (i == 15) continue;
            assertTrue(pacer.due(i * TICK));
        }
        assertTrue(pacer.due(900 * TICK));
        assertTrue(pacer.due(901 * TICK));
    }

    @Test public void sustainedMissesLockToEveryOtherRefreshForTheSession() {
        FramePacer pacer = new FramePacer(60);
        for (int i = 0; i <= 180; i += 2) assertTrue(pacer.due(i * TICK));
        for (int i = 181; i <= 540; i++) assertEquals(i % 2 == 0, pacer.due(i * TICK));
    }
}
