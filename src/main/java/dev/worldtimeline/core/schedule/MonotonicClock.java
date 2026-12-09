package dev.worldtimeline.core.schedule;

public interface MonotonicClock {
    long nowMillis();

    MonotonicClock SYSTEM = () -> System.nanoTime() / 1_000_000L;
}
