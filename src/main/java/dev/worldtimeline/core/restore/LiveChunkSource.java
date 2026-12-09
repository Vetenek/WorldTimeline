package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkKey;
import java.util.Optional;

@FunctionalInterface
public interface LiveChunkSource {
    Optional<ChunkImage> capture(ChunkKey key);
}
