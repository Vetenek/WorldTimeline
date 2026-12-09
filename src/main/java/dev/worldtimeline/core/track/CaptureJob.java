package dev.worldtimeline.core.track;

import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.SnapshotType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

final class CaptureJob {
    private final SnapshotType type;
    private final String description;
    private final ArrayDeque<ChunkKey> remaining;
    private final int total;
    private final List<ChunkImage> images = new ArrayList<>();
    private final Set<ChunkKey> captured = new HashSet<>();

    CaptureJob(SnapshotType type, String description, Collection<ChunkKey> chunks) {
        this.type = type;
        this.description = description;
        this.remaining = new ArrayDeque<>(chunks);
        this.total = chunks.size();
    }

    SnapshotType type() {
        return type;
    }

    String description() {
        return description;
    }

    int total() {
        return total;
    }

    int done() {
        return total - remaining.size();
    }

    boolean finished() {
        return remaining.isEmpty();
    }

    List<ChunkImage> images() {
        return images;
    }

    Set<ChunkKey> captured() {
        return captured;
    }

    void step(long budgetNanos, WorldAdapter world, ChangeCollector collector, BlockEntityScanner scanner, TrackingArea area) {
        long start = System.nanoTime();
        do {
            ChunkKey key = remaining.poll();
            if (key == null) {
                return;
            }
            Optional<ChunkImage> image = world.captureChunk(key);
            if (image.isPresent()) {
                images.add(image.get());
                captured.add(key);
                collector.clearChunk(key);
                scanner.rebase(key, image.get().blockEntities(), area);
            }
        } while (!remaining.isEmpty() && System.nanoTime() - start < budgetNanos);
    }
}
