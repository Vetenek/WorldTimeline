package dev.worldtimeline.core.track;

import dev.worldtimeline.core.model.SnapshotType;
import dev.worldtimeline.core.storage.SnapshotRecord;

public interface SnapshotListener {
    SnapshotListener NONE = new SnapshotListener() {
        @Override
        public void completed(SnapshotType type, SnapshotRecord record) {
        }

        @Override
        public void skipped(SnapshotType type, String reason) {
        }

        @Override
        public void failed(SnapshotType type, String reason) {
        }
    };

    void completed(SnapshotType type, SnapshotRecord record);

    void skipped(SnapshotType type, String reason);

    void failed(SnapshotType type, String reason);
}
