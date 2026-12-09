package dev.worldtimeline.core.track;

import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.NbtBlob;
import java.util.Map;
import java.util.Optional;

public interface WorldAdapter {
    String dimensionId();

    Optional<ChunkImage> captureChunk(ChunkKey key);

    Optional<Map<Long, NbtBlob>> readBlockEntities(ChunkKey key);
}
