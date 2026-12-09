package dev.worldtimeline.core.track;

import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.PackedPos;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class BlockEntityScanner {
    private final WorldAdapter world;
    private final ChangeCollector collector;
    private final Map<ChunkKey, Map<Long, NbtBlob>> baselines = new HashMap<>();
    private final ArrayDeque<ChunkKey> queue = new ArrayDeque<>();
    private long nextCycleAt;

    public BlockEntityScanner(WorldAdapter world, ChangeCollector collector) {
        this.world = world;
        this.collector = collector;
    }

    public void rebase(ChunkKey key, Map<Long, NbtBlob> current, TrackingArea area) {
        baselines.put(key, filter(current, area));
    }

    public void forget(ChunkKey key) {
        baselines.remove(key);
    }

    public void clear() {
        baselines.clear();
        queue.clear();
    }

    public void scan(ChunkKey key, TrackingArea area) {
        Optional<Map<Long, NbtBlob>> read = world.readBlockEntities(key);
        if (read.isEmpty()) {
            baselines.remove(key);
            return;
        }
        Map<Long, NbtBlob> current = filter(read.get(), area);
        Map<Long, NbtBlob> previous = baselines.get(key);
        if (previous != null) {
            record(previous, current);
        }
        baselines.put(key, current);
    }

    public int scanSlice(Collection<ChunkKey> candidates, TrackingArea area, int maxChunks, long now, long cycleMinMillis) {
        if (queue.isEmpty()) {
            if (now < nextCycleAt) {
                return 0;
            }
            queue.addAll(candidates);
            nextCycleAt = now + cycleMinMillis;
        }
        int scanned = 0;
        while (scanned < maxChunks && !queue.isEmpty()) {
            ChunkKey key = queue.poll();
            if (area.containsChunk(key)) {
                scan(key, area);
                scanned++;
            }
        }
        return scanned;
    }

    private void record(Map<Long, NbtBlob> previous, Map<Long, NbtBlob> current) {
        Set<Long> positions = new HashSet<>(previous.keySet());
        positions.addAll(current.keySet());
        for (long pos : positions) {
            NbtBlob before = previous.getOrDefault(pos, NbtBlob.ABSENT);
            NbtBlob after = current.getOrDefault(pos, NbtBlob.ABSENT);
            if (!before.equals(after)) {
                collector.recordBlockEntity(pos, before, after);
            }
        }
    }

    private static Map<Long, NbtBlob> filter(Map<Long, NbtBlob> source, TrackingArea area) {
        Map<Long, NbtBlob> result = new HashMap<>();
        for (Map.Entry<Long, NbtBlob> entry : source.entrySet()) {
            long pos = entry.getKey();
            if (!entry.getValue().isAbsent()
                    && area.containsBlock(PackedPos.x(pos), PackedPos.y(pos), PackedPos.z(pos))) {
                result.put(pos, entry.getValue());
            }
        }
        return result;
    }
}
