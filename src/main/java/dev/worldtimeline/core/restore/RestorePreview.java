package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.model.SnapshotId;
import java.util.Objects;

public record RestorePreview(
        SnapshotId targetId,
        TrackingArea area,
        WorldImage targetImage,
        DiffStats stats,
        RestorePlan plan) {

    public RestorePreview {
        Objects.requireNonNull(targetId, "targetId");
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(targetImage, "targetImage");
        Objects.requireNonNull(stats, "stats");
        Objects.requireNonNull(plan, "plan");
    }

    public String fingerprint() {
        return plan.fingerprint();
    }

    public boolean isNoOp() {
        return plan.isEmpty() && plan.skippedChunks().isEmpty();
    }
}
