package dev.worldtimeline.core.track;

import dev.worldtimeline.core.model.ChunkKey;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

final class ChunkCoverage {
    private Set<ChunkKey> covered = new HashSet<>();
    private final Set<ChunkKey> uncovered = new HashSet<>();

    void reset() {
        covered = new HashSet<>();
        uncovered.clear();
    }

    void markLoaded(ChunkKey key) {
        if (!covered.contains(key)) {
            uncovered.add(key);
        }
    }

    void markUnloaded(ChunkKey key) {
        uncovered.remove(key);
    }

    void forget(ChunkKey key) {
        covered.remove(key);
        uncovered.remove(key);
    }

    void replace(Set<ChunkKey> captured, Collection<ChunkKey> trackedLoaded) {
        covered = new HashSet<>(captured);
        uncovered.clear();
        for (ChunkKey key : trackedLoaded) {
            if (!covered.contains(key)) {
                uncovered.add(key);
            }
        }
    }

    boolean hasUncovered() {
        return !uncovered.isEmpty();
    }

    int uncoveredCount() {
        return uncovered.size();
    }
}
