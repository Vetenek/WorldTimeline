package dev.worldtimeline.core.track;

import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.SectionImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

final class FakeWorld implements WorldAdapter {
    final LoadedChunkIndex index = new LoadedChunkIndex();
    final Map<ChunkKey, Map<Long, NbtBlob>> blockEntities = new HashMap<>();
    int captures;

    @Override
    public String dimensionId() {
        return "minecraft:overworld";
    }

    void load(ChunkKey key) {
        index.add(key);
        blockEntities.putIfAbsent(key, new HashMap<>());
    }

    void unload(ChunkKey key) {
        index.remove(key);
        blockEntities.remove(key);
    }

    @Override
    public Optional<ChunkImage> captureChunk(ChunkKey key) {
        if (!index.contains(key)) {
            return Optional.empty();
        }
        captures++;
        return Optional.of(new ChunkImage(key, List.of(SectionImage.uniform(4, new BlockKey("minecraft:stone"))),
                new TreeMap<>(blockEntities.get(key))));
    }

    @Override
    public Optional<Map<Long, NbtBlob>> readBlockEntities(ChunkKey key) {
        return index.contains(key) ? Optional.of(new HashMap<>(blockEntities.get(key))) : Optional.empty();
    }
}
