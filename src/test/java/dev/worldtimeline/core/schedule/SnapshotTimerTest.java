package dev.worldtimeline.core.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SnapshotTimerTest {
    @Test
    void firesOnceIntervalElapsesAndRearms() {
        SnapshotTimer timer = new SnapshotTimer();
        timer.enable(60_000, 0);
        assertFalse(timer.poll(59_999));
        assertTrue(timer.poll(60_000));
        assertFalse(timer.poll(60_001));
        assertTrue(timer.poll(120_000));
    }

    @Test
    void lateTickDoesNotCauseBurstOfSnapshots() {
        SnapshotTimer timer = new SnapshotTimer();
        timer.enable(10_000, 0);
        assertTrue(timer.poll(1_000_000));
        assertFalse(timer.poll(1_000_001));
        assertEquals(10_000 - 1, timer.millisUntilNext(1_000_001).orElseThrow());
    }

    @Test
    void pauseFreezesCountdownAndResumeContinuesIt() {
        SnapshotTimer timer = new SnapshotTimer();
        timer.enable(60_000, 0);
        timer.pause(20_000);
        assertEquals(TimerStatus.PAUSED, timer.status());
        assertFalse(timer.poll(500_000));
        assertEquals(40_000, timer.millisUntilNext(500_000).orElseThrow());
        timer.resume(500_000);
        assertFalse(timer.poll(539_999));
        assertTrue(timer.poll(540_000));
    }

    @Test
    void disabledTimerNeverFiresAndReportsNoCountdown() {
        SnapshotTimer timer = new SnapshotTimer();
        assertFalse(timer.poll(Long.MAX_VALUE / 2));
        assertTrue(timer.millisUntilNext(0).isEmpty());
        timer.enable(10_000, 0);
        timer.disable();
        assertFalse(timer.poll(100_000));
    }

    @Test
    void changingIntervalWhileRunningRestartsCountdown() {
        SnapshotTimer timer = new SnapshotTimer();
        timer.enable(60_000, 0);
        timer.changeInterval(30_000, 10_000);
        assertEquals(30_000, timer.millisUntilNext(10_000).orElseThrow());
    }

    @Test
    void rejectsOutOfBoundsIntervals() {
        SnapshotTimer timer = new SnapshotTimer();
        assertThrows(IllegalArgumentException.class, () -> timer.enable(1_000, 0));
        assertThrows(IllegalArgumentException.class, () -> timer.enable(ScheduleConfig.MAX_INTERVAL_MILLIS + 1, 0));
    }

    @Test
    void durationParserHandlesCompoundValues() {
        assertEquals(90_000, DurationParser.parseMillis("90s"));
        assertEquals(5_400_000, DurationParser.parseMillis("1h30m"));
        assertEquals(300_000, DurationParser.parseMillis(" 5M "));
        assertThrows(IllegalArgumentException.class, () -> DurationParser.parseMillis("5"));
        assertThrows(IllegalArgumentException.class, () -> DurationParser.parseMillis("5s"));
        assertThrows(IllegalArgumentException.class, () -> DurationParser.parseMillis("999h"));
        assertEquals("1h30m", DurationParser.format(5_400_000));
        assertEquals("45s", DurationParser.format(45_000));
    }
}
