package dev.worldtimeline.core.model;

public sealed interface SnapshotBody permits BaseBody, IncrementBody {
    SnapshotKind kind();

    int chunkCount();
}
