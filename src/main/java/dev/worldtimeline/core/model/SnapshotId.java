package dev.worldtimeline.core.model;

import java.util.Objects;
import java.util.UUID;

public record SnapshotId(UUID value) {
    public SnapshotId {
        Objects.requireNonNull(value, "value");
    }

    public static SnapshotId random() {
        return new SnapshotId(UUID.randomUUID());
    }

    public static SnapshotId parse(String text) {
        return new SnapshotId(UUID.fromString(text));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
