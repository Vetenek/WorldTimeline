package dev.worldtimeline.core.model;

import java.util.Objects;

public record BlockEntityChange(long pos, NbtBlob before, NbtBlob after) {
    public BlockEntityChange {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        if (before.equals(after)) {
            throw new IllegalArgumentException("Block entity change without difference");
        }
    }
}
