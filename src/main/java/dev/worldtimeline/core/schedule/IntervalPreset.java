package dev.worldtimeline.core.schedule;

public enum IntervalPreset {
    FIVE_MINUTES(5 * 60_000L),
    TEN_MINUTES(10 * 60_000L),
    THIRTY_MINUTES(30 * 60_000L),
    ONE_HOUR(60 * 60_000L);

    private final long millis;

    IntervalPreset(long millis) {
        this.millis = millis;
    }

    public long millis() {
        return millis;
    }
}
