package dev.worldtimeline.core.area;

import dev.worldtimeline.core.model.ChunkKey;
import java.util.HashSet;
import java.util.Set;

public record AreaTransition(Set<ChunkKey> entered, Set<ChunkKey> left) {
    public AreaTransition {
        entered = Set.copyOf(entered);
        left = Set.copyOf(left);
    }

    public static AreaTransition between(Set<ChunkKey> previous, Set<ChunkKey> next) {
        Set<ChunkKey> entered = new HashSet<>(next);
        entered.removeAll(previous);
        Set<ChunkKey> left = new HashSet<>(previous);
        left.removeAll(next);
        return new AreaTransition(entered, left);
    }

    public boolean isEmpty() {
        return entered.isEmpty() && left.isEmpty();
    }
}
