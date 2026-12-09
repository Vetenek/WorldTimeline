package dev.worldtimeline.core.area;

import dev.worldtimeline.core.model.ChunkKey;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public record EntireDimensionArea() implements TrackingArea {
    public static final EntireDimensionArea INSTANCE = new EntireDimensionArea();

    @Override
    public AreaMode mode() {
        return AreaMode.ENTIRE_DIMENSION;
    }

    @Override
    public boolean containsBlock(int x, int y, int z) {
        return true;
    }

    @Override
    public boolean containsChunk(ChunkKey key) {
        return true;
    }

    @Override
    public Optional<Set<ChunkKey>> boundedChunks() {
        return Optional.empty();
    }

    @Override
    public long estimatedBlocks(int minY, int maxYExclusive) {
        return -1;
    }

    @Override
    public String summary() {
        return "Entire dimension (loaded chunks)";
    }

    @Override
    public List<String> warnings() {
        return List.of(
                "Entire dimension tracking records every loaded chunk and can use a lot of disk space.",
                "Only chunks that are naturally loaded are tracked; unloaded chunks are never force-loaded.");
    }
}
