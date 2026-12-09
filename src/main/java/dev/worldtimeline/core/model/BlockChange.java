package dev.worldtimeline.core.model;

import java.util.Objects;

public record BlockChange(long pos, BlockKey before, BlockKey after) {
    public BlockChange {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        if (before.equals(after)) {
            throw new IllegalArgumentException("Block change without difference");
        }
    }
}
