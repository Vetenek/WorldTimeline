package dev.worldtimeline.core.area;

import dev.worldtimeline.core.model.ChunkKey;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

public record ChunkSetArea(Set<ChunkKey> chunks) implements TrackingArea {
    public static final ChunkSetArea EMPTY = new ChunkSetArea(Set.of());

    public ChunkSetArea {
        if (chunks.size() > MAX_TRACKED_CHUNKS) {
            throw new IllegalArgumentException("Too many chunks selected: " + chunks.size());
        }
        chunks = java.util.Collections.unmodifiableSet(new TreeSet<>(chunks));
    }

    public ChunkSetArea with(Collection<ChunkKey> additions) {
        Set<ChunkKey> merged = new TreeSet<>(chunks);
        merged.addAll(additions);
        return new ChunkSetArea(merged);
    }

    public ChunkSetArea without(Collection<ChunkKey> removals) {
        Set<ChunkKey> remaining = new TreeSet<>(chunks);
        remaining.removeAll(removals);
        return new ChunkSetArea(remaining);
    }

    public boolean isEmpty() {
        return chunks.isEmpty();
    }

    @Override
    public AreaMode mode() {
        return AreaMode.SELECTED_CHUNKS;
    }

    @Override
    public boolean containsBlock(int x, int y, int z) {
        return chunks.contains(ChunkKey.ofBlock(x, z));
    }

    @Override
    public boolean containsChunk(ChunkKey key) {
        return chunks.contains(key);
    }

    @Override
    public Optional<Set<ChunkKey>> boundedChunks() {
        return Optional.of(chunks);
    }

    @Override
    public long estimatedBlocks(int minY, int maxYExclusive) {
        return (long) chunks.size() * 256L * Math.max(0, maxYExclusive - minY);
    }

    @Override
    public String summary() {
        return chunks.size() + (chunks.size() == 1 ? " selected chunk" : " selected chunks");
    }

    @Override
    public List<String> warnings() {
        return chunks.isEmpty() ? List.of("No chunks are selected yet.") : List.of();
    }
}
