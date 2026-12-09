package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.ChunkKey;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

public record WorldDiff(SortedMap<ChunkKey, ChunkDiff> chunks, SortedSet<ChunkKey> unavailable) {
    public WorldDiff {
        SortedMap<ChunkKey, ChunkDiff> copy = new TreeMap<>();
        chunks.forEach((key, diff) -> {
            if (!key.equals(diff.key())) {
                throw new IllegalArgumentException("Chunk diff key mismatch " + key);
            }
            if (!diff.isEmpty()) {
                copy.put(key, diff);
            }
        });
        chunks = Collections.unmodifiableSortedMap(copy);
        unavailable = Collections.unmodifiableSortedSet(new TreeSet<>(unavailable));
    }

    public boolean isEmpty() {
        return chunks.isEmpty();
    }

    public List<BlockDiff> blocks() {
        List<BlockDiff> all = new ArrayList<>();
        chunks.values().forEach(chunk -> all.addAll(chunk.blocks()));
        return all;
    }

    public List<BlockEntityDiff> blockEntities() {
        List<BlockEntityDiff> all = new ArrayList<>();
        chunks.values().forEach(chunk -> all.addAll(chunk.blockEntities()));
        return all;
    }

    public DiffStats stats() {
        long added = 0;
        long removed = 0;
        long modified = 0;
        long beAdded = 0;
        long beRemoved = 0;
        long beModified = 0;
        for (ChunkDiff chunk : chunks.values()) {
            for (BlockDiff diff : chunk.blocks()) {
                switch (diff.kind()) {
                    case ADDED -> added++;
                    case REMOVED -> removed++;
                    case MODIFIED -> modified++;
                }
            }
            for (BlockEntityDiff diff : chunk.blockEntities()) {
                switch (diff.kind()) {
                    case ADDED -> beAdded++;
                    case REMOVED -> beRemoved++;
                    case MODIFIED -> beModified++;
                }
            }
        }
        return new DiffStats(added, removed, modified, beAdded, beRemoved, beModified, chunks.size());
    }

    public WorldDiff reverse() {
        SortedMap<ChunkKey, ChunkDiff> reversed = new TreeMap<>();
        chunks.forEach((key, diff) -> reversed.put(key, diff.reverse()));
        return new WorldDiff(reversed, unavailable);
    }
}
