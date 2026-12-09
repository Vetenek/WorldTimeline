package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.PackedPos;
import java.util.Comparator;
import java.util.Objects;

public record RestoreOp(RestorePhase phase, long pos, BlockKey block, NbtBlob blockEntity) {
    public static final Comparator<RestoreOp> ORDER = (a, b) -> {
        int byPhase = a.phase.compareTo(b.phase);
        if (byPhase != 0) {
            return byPhase;
        }
        return (a.phase.descending() ? Positions.DESCENDING : Positions.ASCENDING).compare(a.pos, b.pos);
    };

    public RestoreOp {
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(block, "block");
        Objects.requireNonNull(blockEntity, "blockEntity");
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

    public boolean changesBlock() {
        return phase != RestorePhase.UPDATE_BLOCK_ENTITY;
    }
}
