package dev.worldtimeline.core.storage;

import dev.worldtimeline.core.model.SnapshotBody;
import dev.worldtimeline.core.model.SnapshotMeta;

public record LoadedSnapshot(SnapshotMeta meta, SnapshotBody body, long sizeBytes) {
}
