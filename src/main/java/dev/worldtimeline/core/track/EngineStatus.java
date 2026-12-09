package dev.worldtimeline.core.track;

import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.schedule.TimerStatus;
import dev.worldtimeline.core.storage.SnapshotRecord;
import java.util.Optional;
import java.util.OptionalLong;

public record EngineStatus(
        boolean active,
        Optional<TrackingArea> area,
        TimerStatus timerStatus,
        OptionalLong millisUntilNext,
        int trackedLoadedChunks,
        int uncoveredChunks,
        long pendingChanges,
        int queuedRequests,
        boolean capturing,
        int captureDone,
        int captureTotal,
        boolean baseRequired,
        int incrementsSinceBase,
        Optional<SnapshotRecord> lastSnapshot) {
}
