package dev.worldtimeline.core.area;

import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.PackedPos;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public record PlayerRadiusArea(int radius, boolean follow, int centerX, int centerZ) implements TrackingArea {
    public static final int MIN_RADIUS = 1;
    public static final int MAX_RADIUS = 512;
    public static final int[] PRESETS = {32, 64, 128, 256};
    private static final int BORDER = 30_000_000;

    public PlayerRadiusArea {
        if (radius < MIN_RADIUS || radius > MAX_RADIUS) {
            throw new IllegalArgumentException("Radius must be between " + MIN_RADIUS + " and " + MAX_RADIUS);
        }
        if (Math.abs(centerX) > BORDER || Math.abs(centerZ) > BORDER) {
            throw new IllegalArgumentException("Center outside world bounds");
        }
    }

    public PlayerRadiusArea recentered(int x, int z) {
        return new PlayerRadiusArea(radius, follow, x, z);
    }

    public boolean sameChunkCenter(int x, int z) {
        return (x >> 4) == (centerX >> 4) && (z >> 4) == (centerZ >> 4);
    }

    @Override
    public AreaMode mode() {
        return AreaMode.PLAYER_RADIUS;
    }

    @Override
    public boolean containsBlock(int x, int y, int z) {
        return Math.abs((long) x - centerX) <= radius && Math.abs((long) z - centerZ) <= radius;
    }

    @Override
    public boolean containsChunk(ChunkKey key) {
        return key.x() >= (centerX - radius) >> 4 && key.x() <= (centerX + radius) >> 4
                && key.z() >= (centerZ - radius) >> 4 && key.z() <= (centerZ + radius) >> 4;
    }

    @Override
    public Optional<Set<ChunkKey>> boundedChunks() {
        Set<ChunkKey> chunks = new HashSet<>();
        for (int x = (centerX - radius) >> 4; x <= (centerX + radius) >> 4; x++) {
            for (int z = (centerZ - radius) >> 4; z <= (centerZ + radius) >> 4; z++) {
                chunks.add(new ChunkKey(x, z));
            }
        }
        return Optional.of(chunks);
    }

    @Override
    public long estimatedBlocks(int minY, int maxYExclusive) {
        long side = 2L * radius + 1;
        return side * side * Math.max(0, maxYExclusive - minY);
    }

    @Override
    public String summary() {
        return "Radius " + radius + (follow ? " following player" : " at " + centerX + ", " + centerZ);
    }

    @Override
    public List<String> warnings() {
        List<String> warnings = new ArrayList<>();
        if (follow) {
            warnings.add("Following mode records a new full checkpoint whenever new chunks enter the radius.");
        }
        if (radius >= 256) {
            warnings.add("Large radius: expect noticeable disk usage.");
        }
        return warnings;
    }

    public static boolean isValidY(int y) {
        return y >= PackedPos.MIN_Y && y <= PackedPos.MAX_Y;
    }
}
