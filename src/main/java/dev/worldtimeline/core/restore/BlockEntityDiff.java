package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.PackedPos;
import java.util.Objects;

public record BlockEntityDiff(long pos, NbtBlob before, NbtBlob after) {
    public BlockEntityDiff {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        if (before.equals(after)) {
            throw new IllegalArgumentException("Block entity diff without difference");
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
        if (before.isAbsent()) {
            return DiffKind.ADDED;
        }
        return after.isAbsent() ? DiffKind.REMOVED : DiffKind.MODIFIED;
    }

    public BlockEntityDiff reverse() {
        return new BlockEntityDiff(pos, after, before);
    }
}
