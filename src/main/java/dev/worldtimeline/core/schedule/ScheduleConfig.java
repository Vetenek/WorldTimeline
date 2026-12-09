package dev.worldtimeline.core.schedule;

public record ScheduleConfig(boolean autoEnabled, long intervalMillis, boolean saveOnWorldExit, boolean saveOnDisconnect) {
    public static final long MIN_INTERVAL_MILLIS = 10_000L;
    public static final long MAX_INTERVAL_MILLIS = 7L * 24 * 60 * 60 * 1000;
    public static final ScheduleConfig DEFAULT = new ScheduleConfig(false, IntervalPreset.TEN_MINUTES.millis(), true, true);

    public ScheduleConfig {
        if (intervalMillis < MIN_INTERVAL_MILLIS || intervalMillis > MAX_INTERVAL_MILLIS) {
            throw new IllegalArgumentException("Interval must be between 10 seconds and 7 days");
        }
    }

    public ScheduleConfig withAutoEnabled(boolean value) {
        return new ScheduleConfig(value, intervalMillis, saveOnWorldExit, saveOnDisconnect);
    }

    public ScheduleConfig withInterval(long millis) {
        return new ScheduleConfig(autoEnabled, millis, saveOnWorldExit, saveOnDisconnect);
    }

    public ScheduleConfig withSaveOnWorldExit(boolean value) {
        return new ScheduleConfig(autoEnabled, intervalMillis, value, saveOnDisconnect);
    }

    public ScheduleConfig withSaveOnDisconnect(boolean value) {
        return new ScheduleConfig(autoEnabled, intervalMillis, saveOnWorldExit, value);
    }
}
