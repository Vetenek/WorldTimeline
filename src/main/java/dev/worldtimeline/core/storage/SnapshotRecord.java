package dev.worldtimeline.core.storage;

import dev.worldtimeline.core.model.SnapshotMeta;
import java.util.Objects;

public record SnapshotRecord(SnapshotMeta meta, long sizeBytes, String fileName) {
    public SnapshotRecord {
        Objects.requireNonNull(meta, "meta");
        Objects.requireNonNull(fileName, "fileName");
        if (sizeBytes < 0) {
            throw new IllegalArgumentException("Negative file size");
        }
        if (fileName.isEmpty() || fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
            throw new IllegalArgumentException("Invalid snapshot file name: " + fileName);
        }
    }
}
