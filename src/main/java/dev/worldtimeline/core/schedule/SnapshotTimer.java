package dev.worldtimeline.core.schedule;

import java.util.OptionalLong;

public final class SnapshotTimer {
    private TimerStatus status = TimerStatus.DISABLED;
    private long intervalMillis = ScheduleConfig.DEFAULT.intervalMillis();
    private long dueAt;
    private long remainingWhilePaused;

    public TimerStatus status() {
        return status;
    }

    public long intervalMillis() {
        return intervalMillis;
    }

    public void enable(long intervalMillis, long now) {
        validate(intervalMillis);
        this.intervalMillis = intervalMillis;
        this.status = TimerStatus.RUNNING;
        this.dueAt = now + intervalMillis;
    }

    public void disable() {
        status = TimerStatus.DISABLED;
    }

    public void changeInterval(long newIntervalMillis, long now) {
        validate(newIntervalMillis);
        if (status == TimerStatus.RUNNING) {
            enable(newIntervalMillis, now);
        } else {
            intervalMillis = newIntervalMillis;
            if (status == TimerStatus.PAUSED) {
                remainingWhilePaused = Math.min(remainingWhilePaused, newIntervalMillis);
            }
        }
    }

    public void pause(long now) {
        if (status == TimerStatus.RUNNING) {
            remainingWhilePaused = Math.max(0, dueAt - now);
            status = TimerStatus.PAUSED;
        }
    }

    public void resume(long now) {
        if (status == TimerStatus.PAUSED) {
            dueAt = now + remainingWhilePaused;
            status = TimerStatus.RUNNING;
        }
    }

    public boolean poll(long now) {
        if (status != TimerStatus.RUNNING || now < dueAt) {
            return false;
        }
        dueAt = now + intervalMillis;
        return true;
    }

    public OptionalLong millisUntilNext(long now) {
        return switch (status) {
            case DISABLED -> OptionalLong.empty();
            case PAUSED -> OptionalLong.of(remainingWhilePaused);
            case RUNNING -> OptionalLong.of(Math.max(0, dueAt - now));
        };
    }

    private static void validate(long interval) {
        if (interval < ScheduleConfig.MIN_INTERVAL_MILLIS || interval > ScheduleConfig.MAX_INTERVAL_MILLIS) {
            throw new IllegalArgumentException("Interval out of bounds");
        }
    }
}
