package dev.worldtimeline.core.track;

import dev.worldtimeline.core.model.ChunkKey;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class LoadedChunkIndex {
    private final Set<ChunkKey> loaded = new HashSet<>();

    public boolean add(ChunkKey key) {
        return loaded.add(key);
    }

    public boolean remove(ChunkKey key) {
        return loaded.remove(key);
    }

    public boolean contains(ChunkKey key) {
        return loaded.contains(key);
    }

    public int size() {
        return loaded.size();
    }

    public List<ChunkKey> snapshot() {
        return new ArrayList<>(loaded);
    }
}
