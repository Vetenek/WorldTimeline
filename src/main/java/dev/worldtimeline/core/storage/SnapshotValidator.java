package dev.worldtimeline.core.storage;

import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.SnapshotBody;
import dev.worldtimeline.core.model.SnapshotMeta;

public final class SnapshotValidator {
    private SnapshotValidator() {
    }

    public static void requireConsistent(SnapshotMeta meta, SnapshotBody body) {
        if (meta.kind() != body.kind()) {
            throw new IllegalArgumentException("Snapshot kind " + meta.kind() + " does not match body kind " + body.kind());
        }
        if (body instanceof IncrementBody increment) {
            if (meta.changedBlocks() != increment.changedBlockCount()) {
                throw new IllegalArgumentException("Changed block count does not match journal contents");
            }
            if (meta.modifiedBlockEntities() != increment.modifiedBlockEntityCount()) {
                throw new IllegalArgumentException("Modified block entity count does not match journal contents");
            }
        }
    }
}
