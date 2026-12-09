package dev.worldtimeline.core.area;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.worldtimeline.core.model.ChunkKey;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AreaTest {
    @Test
    void radiusContainsBlocksOnBoundaryOnly() {
        PlayerRadiusArea area = new PlayerRadiusArea(32, false, 100, -50);
        assertTrue(area.containsBlock(132, 0, -82));
        assertFalse(area.containsBlock(133, 0, -50));
        assertFalse(area.containsBlock(100, 0, -83));
    }

    @Test
    void radiusChunksCoverEveryContainedBlock() {
        PlayerRadiusArea area = new PlayerRadiusArea(40, true, -7, 21);
        Set<ChunkKey> chunks = area.boundedChunks().orElseThrow();
        for (int x = -60; x <= 60; x++) {
            for (int z = -30; z <= 80; z++) {
                if (area.containsBlock(x, 64, z)) {
                    assertTrue(chunks.contains(ChunkKey.ofBlock(x, z)), x + "," + z);
                }
            }
        }
        for (ChunkKey key : chunks) {
            assertTrue(area.containsChunk(key));
        }
    }

    @Test
    void radiusRejectsOutOfRangeValues() {
        assertThrows(IllegalArgumentException.class, () -> new PlayerRadiusArea(0, false, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new PlayerRadiusArea(PlayerRadiusArea.MAX_RADIUS + 1, false, 0, 0));
    }

    @Test
    void followTransitionReportsEnteredAndLeftChunks() {
        PlayerRadiusArea before = new PlayerRadiusArea(32, true, 0, 0);
        PlayerRadiusArea after = before.recentered(16, 0);
        AreaTransition transition = AreaTransition.between(before.boundedChunks().orElseThrow(), after.boundedChunks().orElseThrow());
        assertFalse(transition.isEmpty());
        for (ChunkKey key : transition.entered()) {
            assertTrue(after.containsChunk(key));
            assertFalse(before.containsChunk(key));
        }
        for (ChunkKey key : transition.left()) {
            assertTrue(before.containsChunk(key));
            assertFalse(after.containsChunk(key));
        }
        assertEquals(transition.entered().size(), transition.left().size());
    }

    @Test
    void cuboidNormalizesCornersAndReportsSize() {
        CuboidArea area = CuboidArea.between(10, 70, -5, -3, 60, 4);
        assertEquals(-3, area.minX());
        assertEquals(60, area.minY());
        assertEquals(14, area.sizeX());
        assertEquals(11, area.sizeY());
        assertEquals(10, area.sizeZ());
        assertEquals(14L * 11 * 10, area.estimatedBlocks(-64, 320));
        assertTrue(area.containsBlock(10, 70, 4));
        assertFalse(area.containsBlock(11, 70, 4));
    }

    @Test
    void cuboidRejectsHugeFootprints() {
        assertThrows(IllegalArgumentException.class, () -> CuboidArea.between(0, 0, 0, 5000, 10, 5000));
    }

    @Test
    void chunkSetSupportsAddRemoveAndBlockLookup() {
        ChunkSetArea area = ChunkSetArea.EMPTY.with(Set.of(new ChunkKey(1, 1), new ChunkKey(-1, 0)));
        assertTrue(area.containsBlock(16, 5, 16));
        assertTrue(area.containsBlock(-1, 5, 0));
        assertFalse(area.containsBlock(0, 5, 0));
        ChunkSetArea smaller = area.without(Set.of(new ChunkKey(1, 1)));
        assertEquals(1, smaller.chunks().size());
        assertTrue(ChunkSetArea.EMPTY.isEmpty());
    }

    @Test
    void entireDimensionIsUnboundedAndWarns() {
        assertFalse(EntireDimensionArea.INSTANCE.isBounded());
        assertFalse(EntireDimensionArea.INSTANCE.warnings().isEmpty());
    }

    @Test
    void codecRoundTripsEveryMode() {
        TrackingArea[] areas = {
            EntireDimensionArea.INSTANCE,
            new PlayerRadiusArea(128, true, -300, 450),
            CuboidArea.between(-10, -64, 5, 40, 100, 99),
            new ChunkSetArea(Set.of(new ChunkKey(-3, 4), new ChunkKey(9, -9)))
        };
        for (TrackingArea area : areas) {
            assertEquals(area, AreaCodec.decode(AreaCodec.encode(area)));
        }
    }

    @Test
    void codecRejectsMalformedInput() {
        assertThrows(IllegalArgumentException.class, () -> AreaCodec.decode(java.util.Map.of("mode", "radius")));
        assertThrows(IllegalArgumentException.class, () -> AreaCodec.decode(java.util.Map.of("mode", "nonsense")));
    }

    @Test
    void selectionBuildsCuboidOnlyWhenComplete() {
        CuboidSelection selection = new CuboidSelection();
        selection.setFirst(1, 2, 3);
        assertTrue(selection.toArea().isEmpty());
        selection.setSecond(-1, 5, 3);
        assertEquals(CuboidArea.between(1, 2, 3, -1, 5, 3), selection.toArea().orElseThrow());
        selection.clear();
        assertFalse(selection.isComplete());
    }
}
