package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.ChunkKey;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public record ChunkDiff(ChunkKey key, List<BlockDiff> blocks, List<BlockEntityDiff> blockEntities) {
    public ChunkDiff {
        Objects.requireNonNull(key, "key");
        blocks = blocks.stream().sorted(Comparator.comparing(BlockDiff::pos, Positions.ASCENDING)).toList();
        blockEntities = blockEntities.stream().sorted(Comparator.comparing(BlockEntityDiff::pos, Positions.ASCENDING)).toList();
        for (BlockDiff diff : blocks) {
            if (!key.contains(diff.pos())) {
                throw new IllegalArgumentException("Block diff outside chunk " + key);
            }
        }
        for (BlockEntityDiff diff : blockEntities) {
            if (!key.contains(diff.pos())) {
                throw new IllegalArgumentException("Block entity diff outside chunk " + key);
            }
        }
    }

    public boolean isEmpty() {
        return blocks.isEmpty() && blockEntities.isEmpty();
    }

    public ChunkDiff reverse() {
        return new ChunkDiff(key, blocks.stream().map(BlockDiff::reverse).toList(),
                blockEntities.stream().map(BlockEntityDiff::reverse).toList());
    }
}
