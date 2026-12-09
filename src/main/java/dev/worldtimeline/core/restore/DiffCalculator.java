package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.PackedPos;
import dev.worldtimeline.core.model.SectionImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

public final class DiffCalculator {
    private DiffCalculator() {
    }

    public static WorldDiff diff(WorldImage from, WorldImage to) {
        return diff(from, to, null);
    }

    public static WorldDiff diff(WorldImage from, WorldImage to, TrackingArea area) {
        SortedSet<ChunkKey> keys = new TreeSet<>(from.chunks().keySet());
        keys.addAll(to.chunks().keySet());
        SortedMap<ChunkKey, ChunkDiff> result = new TreeMap<>();
        for (ChunkKey key : keys) {
            if (area == null || area.containsChunk(key)) {
                ChunkDiff diff = diffChunk(key, from.chunks().get(key), to.chunks().get(key), area);
                if (!diff.isEmpty()) {
                    result.put(key, diff);
                }
            }
        }
        return new WorldDiff(result, new TreeSet<>());
    }

    public static WorldDiff diff(WorldImage snapshot, LiveChunkSource live, TrackingArea area) {
        SortedMap<ChunkKey, ChunkDiff> result = new TreeMap<>();
        SortedSet<ChunkKey> unavailable = new TreeSet<>();
        for (ChunkImage chunk : snapshot.chunks().values()) {
            if (!area.containsChunk(chunk.key())) {
                continue;
            }
            Optional<ChunkImage> current = live.capture(chunk.key());
            if (current.isEmpty()) {
                unavailable.add(chunk.key());
                continue;
            }
            ChunkDiff diff = diffChunk(chunk.key(), chunk, current.get(), area);
            if (!diff.isEmpty()) {
                result.put(chunk.key(), diff);
            }
        }
        return new WorldDiff(result, unavailable);
    }

    private static ChunkDiff diffChunk(ChunkKey key, ChunkImage from, ChunkImage to, TrackingArea area) {
        SortedSet<Integer> sectionYs = new TreeSet<>();
        if (from != null) {
            from.sections().forEach(section -> sectionYs.add(section.sectionY()));
        }
        if (to != null) {
            to.sections().forEach(section -> sectionYs.add(section.sectionY()));
        }
        List<BlockDiff> blocks = new ArrayList<>();
        for (int sectionY : sectionYs) {
            SectionImage a = ChunkOps.section(from, sectionY);
            SectionImage b = ChunkOps.section(to, sectionY);
            if (ChunkOps.sameSection(a, b)) {
                continue;
            }
            for (int i = 0; i < SectionImage.VOLUME; i++) {
                BlockKey before = a == null ? BlockKey.AIR : a.blockAt(i);
                BlockKey after = b == null ? BlockKey.AIR : b.blockAt(i);
                if (before.equals(after)) {
                    continue;
                }
                int x = key.minBlockX() + (i & 15);
                int z = key.minBlockZ() + ((i >> 4) & 15);
                int y = sectionY * 16 + (i >> 8);
                if (area == null || area.containsBlock(x, y, z)) {
                    blocks.add(new BlockDiff(PackedPos.pack(x, y, z), before, after));
                }
            }
        }
        SortedSet<Long> positions = new TreeSet<>();
        if (from != null) {
            positions.addAll(from.blockEntities().keySet());
        }
        if (to != null) {
            positions.addAll(to.blockEntities().keySet());
        }
        List<BlockEntityDiff> entities = new ArrayList<>();
        for (long pos : positions) {
            NbtBlob before = ChunkOps.entity(from, pos);
            NbtBlob after = ChunkOps.entity(to, pos);
            if (!before.equals(after)
                    && (area == null || area.containsBlock(PackedPos.x(pos), PackedPos.y(pos), PackedPos.z(pos)))) {
                entities.add(new BlockEntityDiff(pos, before, after));
            }
        }
        return new ChunkDiff(key, blocks, entities);
    }
}
