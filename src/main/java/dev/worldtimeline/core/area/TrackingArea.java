package dev.worldtimeline.core.area;

import dev.worldtimeline.core.model.ChunkKey;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public sealed interface TrackingArea permits EntireDimensionArea, PlayerRadiusArea, CuboidArea, ChunkSetArea {
    int MAX_TRACKED_CHUNKS = 16384;

    AreaMode mode();

    boolean containsBlock(int x, int y, int z);

    boolean containsChunk(ChunkKey key);

    Optional<Set<ChunkKey>> boundedChunks();

    long estimatedBlocks(int minY, int maxYExclusive);

    String summary();

    List<String> warnings();

    default boolean isBounded() {
        return boundedChunks().isPresent();
    }
}
