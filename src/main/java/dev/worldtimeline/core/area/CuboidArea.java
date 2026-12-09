package dev.worldtimeline.core.area;

import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.PackedPos;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public record CuboidArea(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) implements TrackingArea {
    private static final int BORDER = 30_000_000;

    public CuboidArea {
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("Cuboid corners must be normalized");
        }
        if (minY < PackedPos.MIN_Y || maxY > PackedPos.MAX_Y) {
            throw new IllegalArgumentException("Cuboid Y range outside supported limits");
        }
        if (Math.abs(minX) > BORDER || Math.abs(maxX) > BORDER || Math.abs(minZ) > BORDER || Math.abs(maxZ) > BORDER) {
            throw new IllegalArgumentException("Cuboid outside world bounds");
        }
        long chunks = (long) ((maxX >> 4) - (minX >> 4) + 1) * ((maxZ >> 4) - (minZ >> 4) + 1);
        if (chunks > MAX_TRACKED_CHUNKS) {
            throw new IllegalArgumentException("Cuboid spans " + chunks + " chunks; the limit is " + MAX_TRACKED_CHUNKS);
        }
    }

    public static CuboidArea between(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new CuboidArea(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
    }

    public int sizeX() {
        return maxX - minX + 1;
    }

    public int sizeY() {
        return maxY - minY + 1;
    }

    public int sizeZ() {
        return maxZ - minZ + 1;
    }

    public long volume() {
        return (long) sizeX() * sizeY() * sizeZ();
    }

    @Override
    public AreaMode mode() {
        return AreaMode.CUSTOM_SELECTION;
    }

    @Override
    public boolean containsBlock(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    @Override
    public boolean containsChunk(ChunkKey key) {
        return key.x() >= minX >> 4 && key.x() <= maxX >> 4 && key.z() >= minZ >> 4 && key.z() <= maxZ >> 4;
    }

    @Override
    public Optional<Set<ChunkKey>> boundedChunks() {
        Set<ChunkKey> chunks = new HashSet<>();
        for (int x = minX >> 4; x <= maxX >> 4; x++) {
            for (int z = minZ >> 4; z <= maxZ >> 4; z++) {
                chunks.add(new ChunkKey(x, z));
            }
        }
        return Optional.of(chunks);
    }

    @Override
    public long estimatedBlocks(int minWorldY, int maxWorldYExclusive) {
        return volume();
    }

    @Override
    public String summary() {
        return "Cuboid " + sizeX() + "x" + sizeY() + "x" + sizeZ() + " from " + minX + "," + minY + "," + minZ
                + " to " + maxX + "," + maxY + "," + maxZ;
    }

    @Override
    public List<String> warnings() {
        return List.of();
    }
}
