package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.PackedPos;
import java.util.Objects;

public record BlockDiff(long pos, BlockKey before, BlockKey after) {
    public BlockDiff {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        if (before.equals(after)) {
            throw new IllegalArgumentException("Block diff without difference");
        }
    }

    public int x() {
        return PackedPos.x(pos);
    }

    public int y() {
        return PackedPos.y(pos);
    }

    public int z() {
        return PackedPos.z(pos);
    }

    public DiffKind kind() {
        if (before.isAir() && !after.isAir()) {
            return DiffKind.ADDED;
        }
        return !before.isAir() && after.isAir() ? DiffKind.REMOVED : DiffKind.MODIFIED;
    }

    public BlockDiff reverse() {
        return new BlockDiff(pos, after, before);
    }
}
