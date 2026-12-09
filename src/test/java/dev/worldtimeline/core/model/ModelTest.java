package dev.worldtimeline.core.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ModelTest {
    @Test
    void packedPositionRoundTripsIncludingNegatives() {
        int[][] samples = {{0, 0, 0}, {-1, -64, -1}, {29999999, 319, -29999999}, {-30000000, -2048, 30000000}, {15, 2047, -16}};
        for (int[] s : samples) {
            long packed = PackedPos.pack(s[0], s[1], s[2]);
            assertEquals(s[0], PackedPos.x(packed));
            assertEquals(s[1], PackedPos.y(packed));
            assertEquals(s[2], PackedPos.z(packed));
        }
    }

    @Test
    void chunkKeyContainsItsBlocksOnly() {
        ChunkKey key = ChunkKey.ofBlock(-1, 16);
        assertEquals(new ChunkKey(-1, 1), key);
        assertTrue(key.contains(PackedPos.pack(-16, 5, 31)));
        assertFalse(key.contains(PackedPos.pack(0, 5, 31)));
    }

    @Test
    void blockKeySortsPropertiesAndParsesThemBack() {
        BlockKey key = BlockKey.of("minecraft:oak_stairs", Map.of("waterlogged", "false", "facing", "north", "half", "top"));
        assertEquals("minecraft:oak_stairs[facing=north,half=top,waterlogged=false]", key.value());
        assertEquals("minecraft:oak_stairs", key.blockId());
        assertEquals("top", key.properties().get("half"));
        assertTrue(BlockKey.AIR.isAir());
    }

    @Test
    void blockKeyRejectsNonCanonicalForms() {
        assertThrows(IllegalArgumentException.class, () -> new BlockKey("Stone"));
        assertThrows(IllegalArgumentException.class, () -> new BlockKey("minecraft:stone[b=1,a=2]"));
        assertThrows(IllegalArgumentException.class, () -> new BlockKey("minecraft:stone[a=1,a=2]"));
        assertThrows(IllegalArgumentException.class, () -> new BlockKey("minecraft:stone[]"));
        assertThrows(IllegalArgumentException.class, () -> new BlockKey("minecraft:stone[a=]"));
        assertThrows(IllegalArgumentException.class, () -> new BlockKey("minecraft:stone[a=1"));
    }

    @Test
    void sectionImageBuildsMinimalPalette() {
        BlockKey[] blocks = new BlockKey[SectionImage.VOLUME];
        java.util.Arrays.fill(blocks, BlockKey.AIR);
        assertTrue(SectionImage.fromBlocks(0, blocks).isUniform());
        BlockKey stone = new BlockKey("minecraft:stone");
        blocks[PackedPos.localIndex(3, 4, 5)] = stone;
        SectionImage section = SectionImage.fromBlocks(2, blocks);
        assertEquals(List.of(BlockKey.AIR, stone), section.palette());
        assertEquals(stone, section.blockAt(PackedPos.localIndex(3, 4, 5)));
        assertEquals(BlockKey.AIR, section.blockAt(0));
    }

    @Test
    void sectionImageRejectsInvalidIndices() {
        char[] indices = new char[SectionImage.VOLUME];
        indices[7] = 5;
        List<BlockKey> palette = List.of(BlockKey.AIR, new BlockKey("minecraft:stone"));
        assertThrows(IllegalArgumentException.class, () -> new SectionImage(0, palette, indices));
        assertThrows(IllegalArgumentException.class, () -> new SectionImage(0, List.of(BlockKey.AIR), indices));
        assertThrows(IllegalArgumentException.class, () -> new SectionImage(0, List.of(BlockKey.AIR, BlockKey.AIR), indices));
    }

    @Test
    void journalBuilderKeepsFirstOldAndLastNewAndDropsNetZero() {
        ChunkKey key = new ChunkKey(0, 0);
        BlockKey stone = new BlockKey("minecraft:stone");
        BlockKey dirt = new BlockKey("minecraft:dirt");
        long a = PackedPos.pack(1, 64, 1);
        long b = PackedPos.pack(2, 64, 2);
        ChunkJournalBuilder builder = new ChunkJournalBuilder(key);
        builder.recordBlock(a, BlockKey.AIR, stone);
        builder.recordBlock(a, stone, dirt);
        builder.recordBlock(b, stone, dirt);
        builder.recordBlock(b, dirt, stone);
        builder.recordBlockEntity(a, NbtBlob.ABSENT, NbtBlob.of(new byte[]{1}));
        builder.recordBlockEntity(a, NbtBlob.of(new byte[]{1}), NbtBlob.of(new byte[]{2}));
        ChunkJournal journal = builder.build();
        assertEquals(1, journal.blockChanges().size());
        assertEquals(new BlockChange(a, BlockKey.AIR, dirt), journal.blockChanges().get(0));
        assertEquals(NbtBlob.ABSENT, journal.blockEntityChanges().get(0).before());
        assertEquals(NbtBlob.of(new byte[]{2}), journal.blockEntityChanges().get(0).after());
        assertThrows(IllegalArgumentException.class, () -> builder.recordBlock(PackedPos.pack(16, 0, 0), BlockKey.AIR, stone));
    }

    @Test
    void metaEnforcesChainRules() {
        SnapshotId id = SnapshotId.random();
        assertThrows(IllegalArgumentException.class, () -> meta(id, SnapshotKind.BASE, SnapshotId.random(), Optional.empty()));
        assertThrows(IllegalArgumentException.class, () -> meta(id, SnapshotKind.INCREMENTAL, SnapshotId.random(), Optional.empty()));
        assertThrows(IllegalArgumentException.class, () -> meta(id, SnapshotKind.INCREMENTAL, id, Optional.of(SnapshotId.random())));
        SnapshotId base = SnapshotId.random();
        SnapshotMeta incremental = meta(id, SnapshotKind.INCREMENTAL, base, Optional.of(base));
        assertEquals(1, incremental.requiredIds().size());
        assertTrue(meta(base, SnapshotKind.BASE, base, Optional.empty()).requiredIds().isEmpty());
    }

    static SnapshotMeta meta(SnapshotId id, SnapshotKind kind, SnapshotId base, Optional<SnapshotId> parent) {
        return new SnapshotMeta(id, 0, 1L, SnapshotType.AUTO_SNAPSHOT, kind, "minecraft:overworld", "area", base, parent, 0, 0, "");
    }
}
