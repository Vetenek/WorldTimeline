package dev.worldtimeline.core.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public final class ChunkJournalBuilder {
    private final ChunkKey key;
    private final Map<Long, Pending<BlockKey>> blocks = new TreeMap<>();
    private final Map<Long, Pending<NbtBlob>> blockEntities = new TreeMap<>();

    public ChunkJournalBuilder(ChunkKey key) {
        this.key = Objects.requireNonNull(key, "key");
    }

    public ChunkKey key() {
        return key;
    }

    public void recordBlock(long pos, BlockKey before, BlockKey after) {
        requireInside(pos);
        merge(blocks, pos, before, after);
    }

    public void recordBlockEntity(long pos, NbtBlob before, NbtBlob after) {
        requireInside(pos);
        merge(blockEntities, pos, before, after);
    }

    public int pendingCount() {
        return blocks.size() + blockEntities.size();
    }

    public ChunkJournal build() {
        List<BlockChange> blockChanges = new ArrayList<>();
        for (Map.Entry<Long, Pending<BlockKey>> entry : blocks.entrySet()) {
            Pending<BlockKey> pending = entry.getValue();
            if (!pending.original.equals(pending.current)) {
                blockChanges.add(new BlockChange(entry.getKey(), pending.original, pending.current));
            }
        }
        List<BlockEntityChange> entityChanges = new ArrayList<>();
        for (Map.Entry<Long, Pending<NbtBlob>> entry : blockEntities.entrySet()) {
            Pending<NbtBlob> pending = entry.getValue();
            if (!pending.original.equals(pending.current)) {
                entityChanges.add(new BlockEntityChange(entry.getKey(), pending.original, pending.current));
            }
        }
        return new ChunkJournal(key, blockChanges, entityChanges);
    }

    private void requireInside(long pos) {
        if (!key.contains(pos)) {
            throw new IllegalArgumentException("Position outside chunk " + key);
        }
    }

    private static <T> void merge(Map<Long, Pending<T>> target, long pos, T before, T after) {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        Pending<T> existing = target.get(pos);
        if (existing == null) {
            target.put(pos, new Pending<>(before, after));
        } else {
            existing.current = after;
        }
    }

    private static final class Pending<T> {
        private final T original;
        private T current;

        private Pending(T original, T current) {
            this.original = original;
            this.current = current;
        }
    }
}
