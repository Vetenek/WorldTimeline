package dev.worldtimeline.core.track;

import dev.worldtimeline.core.storage.CompressionSettings;

public record TrackerSettings(
        int checkpointEvery,
        long maxPendingChanges,
        int maxBaseChunks,
        int scanChunksPerTick,
        long scanCycleMinMillis,
        int syncScanChunkLimit,
        long captureBudgetNanos,
        int writeQueueCapacity,
        int maxQueuedRequests,
        CompressionSettings compression) {

    public static final TrackerSettings DEFAULT = new TrackerSettings(
            48, 500_000L, 4096, 4, 3_000L, 512, 4_000_000L, 2, 8, CompressionSettings.DEFAULT);

    public TrackerSettings {
        if (checkpointEvery < 1 || checkpointEvery > 100_000) {
            throw new IllegalArgumentException("checkpointEvery out of range");
        }
        if (maxPendingChanges < 1_000) {
            throw new IllegalArgumentException("maxPendingChanges too small");
        }
        if (maxBaseChunks < 1 || maxBaseChunks > (1 << 20)) {
            throw new IllegalArgumentException("maxBaseChunks out of range");
        }
        if (scanChunksPerTick < 1 || scanCycleMinMillis < 0 || syncScanChunkLimit < 0) {
            throw new IllegalArgumentException("Invalid scan limits");
        }
        if (captureBudgetNanos < 0 || writeQueueCapacity < 1 || maxQueuedRequests < 1) {
            throw new IllegalArgumentException("Invalid pipeline limits");
        }
        if (compression == null) {
            throw new IllegalArgumentException("compression");
        }
    }

    public TrackerSettings withCheckpointEvery(int value) {
        return new TrackerSettings(value, maxPendingChanges, maxBaseChunks, scanChunksPerTick, scanCycleMinMillis,
                syncScanChunkLimit, captureBudgetNanos, writeQueueCapacity, maxQueuedRequests, compression);
    }

    public TrackerSettings withCompression(CompressionSettings value) {
        return new TrackerSettings(checkpointEvery, maxPendingChanges, maxBaseChunks, scanChunksPerTick,
                scanCycleMinMillis, syncScanChunkLimit, captureBudgetNanos, writeQueueCapacity, maxQueuedRequests, value);
    }
}
