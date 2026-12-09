package dev.worldtimeline.core.model;

public record ChunkKey(int x, int z) implements Comparable<ChunkKey> {
    public static final int MAX_ABS_COORDINATE = 1 << 21;

    public ChunkKey {
        if (x < -MAX_ABS_COORDINATE || x >= MAX_ABS_COORDINATE || z < -MAX_ABS_COORDINATE || z >= MAX_ABS_COORDINATE) {
            throw new IllegalArgumentException("Chunk coordinate out of range: " + x + "," + z);
        }
    }

    public static ChunkKey ofBlock(int blockX, int blockZ) {
        return new ChunkKey(blockX >> 4, blockZ >> 4);
    }

    public static ChunkKey ofPacked(long packedPos) {
        return new ChunkKey(PackedPos.x(packedPos) >> 4, PackedPos.z(packedPos) >> 4);
    }

    public boolean contains(long packedPos) {
        return (PackedPos.x(packedPos) >> 4) == x && (PackedPos.z(packedPos) >> 4) == z;
    }

    public int minBlockX() {
        return x << 4;
    }

    public int minBlockZ() {
        return z << 4;
    }

    @Override
    public int compareTo(ChunkKey other) {
        int byX = Integer.compare(x, other.x);
        return byX != 0 ? byX : Integer.compare(z, other.z);
    }
}
