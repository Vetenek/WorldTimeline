package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.BaseBody;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.NbtBlob;
import java.util.Collection;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

public record WorldImage(SortedMap<ChunkKey, ChunkImage> chunks) {
    public static final WorldImage EMPTY = new WorldImage(new TreeMap<>());

    public WorldImage {
        chunks = Collections.unmodifiableSortedMap(new TreeMap<>(chunks));
    }

    public static WorldImage of(BaseBody base) {
        return of(base.chunks());
    }

    public static WorldImage of(Collection<ChunkImage> images) {
        SortedMap<ChunkKey, ChunkImage> map = new TreeMap<>();
        for (ChunkImage image : images) {
            map.put(image.key(), image);
        }
        return new WorldImage(map);
    }

    public Optional<ChunkImage> chunk(ChunkKey key) {
        return Optional.ofNullable(chunks.get(key));
    }

    public BlockKey blockAt(int x, int y, int z) {
        return ChunkOps.block(chunks.get(ChunkKey.ofBlock(x, z)), x, y, z);
    }

    public NbtBlob blockEntityAt(long pos) {
        return ChunkOps.entity(chunks.get(ChunkKey.ofPacked(pos)), pos);
    }

    public WorldImage retain(Set<ChunkKey> keys) {
        SortedMap<ChunkKey, ChunkImage> kept = new TreeMap<>(chunks);
        kept.keySet().retainAll(keys);
        return new WorldImage(kept);
    }
}
