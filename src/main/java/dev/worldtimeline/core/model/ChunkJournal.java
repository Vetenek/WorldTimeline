package dev.worldtimeline.core.model;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record ChunkJournal(ChunkKey key, List<BlockChange> blockChanges, List<BlockEntityChange> blockEntityChanges) {
    public ChunkJournal {
        Objects.requireNonNull(key, "key");
        blockChanges = List.copyOf(blockChanges);
        blockEntityChanges = List.copyOf(blockEntityChanges);
        Set<Long> seenBlocks = new HashSet<>();
        for (BlockChange change : blockChanges) {
            if (!key.contains(change.pos()) || !seenBlocks.add(change.pos())) {
                throw new IllegalArgumentException("Invalid block change position in chunk " + key);
            }
        }
        Set<Long> seenEntities = new HashSet<>();
        for (BlockEntityChange change : blockEntityChanges) {
            if (!key.contains(change.pos()) || !seenEntities.add(change.pos())) {
                throw new IllegalArgumentException("Invalid block entity change position in chunk " + key);
            }
        }
    }

    public boolean isEmpty() {
        return blockChanges.isEmpty() && blockEntityChanges.isEmpty();
    }
}
