package dev.worldtimeline.core.restore;

import static dev.worldtimeline.core.restore.RestoreFixtures.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.worldtimeline.core.area.ChunkSetArea;
import dev.worldtimeline.core.area.CuboidArea;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.NbtBlob;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DiffCalculatorTest {
    private static WorldImage changed() {
        var inc = increment(
                journal(new ChunkKey(0, 0), b -> {
                    b.recordBlock(pos(2, 1, 2), BlockKey.AIR, TORCH);
                    b.recordBlock(pos(3, 0, 3), STONE, BlockKey.AIR);
                    b.recordBlock(pos(4, 0, 4), STONE, DIRT);
                    b.recordBlockEntity(pos(4, 0, 4), NbtBlob.ABSENT, nbt(1));
                }),
                journal(new ChunkKey(1, 0), b -> b.recordBlock(pos(20, 3, 3), BlockKey.AIR, STONE)));
        return StateReconstructor.reconstruct(base(), List.of(inc));
    }

    @Test
    void identicalWorldsHaveNoDiff() {
        WorldImage world = WorldImage.of(base());
        assertTrue(DiffCalculator.diff(world, world).isEmpty());
    }

    @Test
    void classifiesAddedRemovedModified() {
        WorldDiff diff = DiffCalculator.diff(WorldImage.of(base()), changed());
        DiffStats stats = diff.stats();
        assertEquals(2, stats.added());
        assertEquals(1, stats.removed());
        assertEquals(1, stats.modified());
        assertEquals(4, stats.changedBlocks());
        assertEquals(1, stats.blockEntitiesAdded());
        assertEquals(2, stats.chunksChanged());
    }

    @Test
    void reportsCoordinates() {
        WorldDiff diff = DiffCalculator.diff(WorldImage.of(base()), changed());
        BlockDiff first = diff.blocks().get(0);
        assertEquals(0, first.y());
        assertEquals(3, first.x());
        assertEquals(3, first.z());
        assertEquals(DiffKind.REMOVED, first.kind());
        assertTrue(diff.blocks().stream().anyMatch(d -> d.x() == 20 && d.y() == 3 && d.z() == 3 && d.kind() == DiffKind.ADDED));
    }

    @Test
    void detectsBlockEntityModification() {
        var a = StateReconstructor.reconstruct(base(), List.of(increment(journal(new ChunkKey(0, 0),
                b -> b.recordBlockEntity(pos(1, 0, 1), NbtBlob.ABSENT, nbt(1))))));
        var b = StateReconstructor.reconstruct(base(), List.of(increment(journal(new ChunkKey(0, 0),
                b2 -> b2.recordBlockEntity(pos(1, 0, 1), NbtBlob.ABSENT, nbt(2))))));
        WorldDiff diff = DiffCalculator.diff(a, b);
        assertEquals(1, diff.stats().blockEntitiesModified());
        assertEquals(0, diff.stats().changedBlocks());
    }

    @Test
    void reverseSwapsDirection() {
        WorldDiff diff = DiffCalculator.diff(WorldImage.of(base()), changed());
        WorldDiff reverse = diff.reverse();
        assertEquals(diff.stats().added(), reverse.stats().removed());
        assertEquals(diff.stats().removed(), reverse.stats().added());
        assertEquals(diff.stats().modified(), reverse.stats().modified());
        assertEquals(diff, DiffCalculator.diff(changed(), WorldImage.of(base())).reverse());
    }

    @Test
    void areaFiltersBlocksAndChunks() {
        WorldImage from = WorldImage.of(base());
        WorldDiff cuboid = DiffCalculator.diff(from, changed(), CuboidArea.between(0, 0, 0, 3, 5, 3));
        assertEquals(2, cuboid.stats().changedBlocks());
        WorldDiff chunks = DiffCalculator.diff(from, changed(), new ChunkSetArea(Set.of(new ChunkKey(1, 0))));
        assertEquals(1, chunks.stats().changedBlocks());
        assertEquals(1, chunks.stats().chunksChanged());
    }

    @Test
    void missingChunkCountsAsAir() {
        WorldImage empty = WorldImage.EMPTY;
        WorldDiff diff = DiffCalculator.diff(empty, WorldImage.of(base()));
        assertEquals(3 * 256, diff.stats().added());
    }

    @Test
    void liveDiffMarksUnavailableChunks() {
        WorldImage snapshot = WorldImage.of(base());
        WorldImage live = changed();
        LiveChunkSource source = key -> key.equals(new ChunkKey(-1, -1)) ? Optional.empty() : live.chunk(key);
        WorldDiff diff = DiffCalculator.diff(snapshot, source, new ChunkSetArea(Set.of(new ChunkKey(0, 0), new ChunkKey(-1, -1))));
        assertEquals(Set.of(new ChunkKey(-1, -1)), diff.unavailable());
        assertEquals(3, diff.stats().changedBlocks());
    }
}
