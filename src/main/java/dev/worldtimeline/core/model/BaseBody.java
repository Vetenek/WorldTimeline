package dev.worldtimeline.core.model;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public record BaseBody(List<ChunkImage> chunks) implements SnapshotBody {
    public static final int MAX_CHUNKS = 1 << 22;

    public BaseBody {
        chunks = List.copyOf(chunks);
        if (chunks.size() > MAX_CHUNKS) {
            throw new IllegalArgumentException("Too many chunks: " + chunks.size());
        }
        Set<ChunkKey> seen = new HashSet<>();
        for (ChunkImage chunk : chunks) {
            if (!seen.add(chunk.key())) {
                throw new IllegalArgumentException("Duplicate chunk " + chunk.key());
            }
        }
    }

    @Override
    public SnapshotKind kind() {
        return SnapshotKind.BASE;
    }

    @Override
    public int chunkCount() {
        return chunks.size();
    }
}
