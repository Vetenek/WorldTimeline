package dev.worldtimeline.core.storage;

import java.util.List;
import java.util.Objects;

public record RetentionReport(
        List<SnapshotRecord> deleted,
        long bytesFreed,
        int remainingSnapshots,
        long remainingBytes,
        int skippedManual,
        int skippedInUse) {

    public RetentionReport {
        Objects.requireNonNull(deleted, "deleted");
        deleted = List.copyOf(deleted);
    }

    public int deletedCount() {
        return deleted.size();
    }
}
