package dev.worldtimeline.core.restore;

import static dev.worldtimeline.core.restore.RestoreFixtures.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.NbtBlob;
import java.util.List;
import org.junit.jupiter.api.Test;

class StateReconstructorTest {
    @Test
    void baseOnlyMatchesBase() {
        WorldImage world = StateReconstructor.reconstruct(base(), List.of());
        assertEquals(3, world.chunks().size());
        assertEquals(STONE, world.blockAt(3, 0, 3));
        assertEquals(BlockKey.AIR, world.blockAt(3, 1, 3));
    }

    @Test
    void appliesIncrementsInOrder() {
        var first = increment(journal(new ChunkKey(0, 0), b -> {
            b.recordBlock(pos(2, 1, 2), BlockKey.AIR, TORCH);
            b.recordBlock(pos(3, 0, 3), STONE, DIRT);
            b.recordBlockEntity(pos(3, 0, 3), NbtBlob.ABSENT, nbt(1, 2));
        }));
        var second = increment(journal(new ChunkKey(0, 0), b -> {
            b.recordBlock(pos(2, 1, 2), TORCH, BlockKey.AIR);
            b.recordBlockEntity(pos(3, 0, 3), nbt(1, 2), nbt(3));
        }));
        WorldImage world = StateReconstructor.reconstruct(base(), List.of(first, second));
        assertEquals(BlockKey.AIR, world.blockAt(2, 1, 2));
        assertEquals(DIRT, world.blockAt(3, 0, 3));
        assertEquals(nbt(3), world.blockEntityAt(pos(3, 0, 3)));
    }

    @Test
    void createsChunkAndSectionsOutsideBase() {
        var inc = increment(journal(new ChunkKey(5, 5), b -> b.recordBlock(pos(80, 100, 80), BlockKey.AIR, STONE)));
        WorldImage world = StateReconstructor.reconstruct(base(), List.of(inc));
        assertEquals(STONE, world.blockAt(80, 100, 80));
        assertEquals(BlockKey.AIR, world.blockAt(81, 100, 80));
        assertEquals(4, world.chunks().size());
    }

    @Test
    void removingBlockEntityClearsIt() {
        var add = increment(journal(new ChunkKey(0, 0), b -> b.recordBlockEntity(pos(1, 0, 1), NbtBlob.ABSENT, nbt(7))));
        var remove = increment(journal(new ChunkKey(0, 0), b -> b.recordBlockEntity(pos(1, 0, 1), nbt(7), NbtBlob.ABSENT)));
        WorldImage world = StateReconstructor.reconstruct(base(), List.of(add, remove));
        assertTrue(world.blockEntityAt(pos(1, 0, 1)).isAbsent());
        assertTrue(world.chunk(new ChunkKey(0, 0)).orElseThrow().blockEntities().isEmpty());
    }

    @Test
    void untouchedChunksAreShared() {
        var inc = increment(journal(new ChunkKey(0, 0), b -> b.recordBlock(pos(1, 1, 1), BlockKey.AIR, STONE)));
        WorldImage before = WorldImage.of(base());
        WorldImage after = StateReconstructor.apply(before, inc, true);
        assertSame(before.chunks().get(new ChunkKey(1, 0)), after.chunks().get(new ChunkKey(1, 0)));
    }

    @Test
    void strictModeRejectsMismatch() {
        var bad = increment(journal(new ChunkKey(0, 0), b -> b.recordBlock(pos(1, 0, 1), DIRT, STONE)));
        assertThrows(RestoreException.class, () -> StateReconstructor.reconstruct(base(), List.of(bad)));
        WorldImage lenient = StateReconstructor.reconstruct(base(), List.of(bad), false);
        assertEquals(STONE, lenient.blockAt(1, 0, 1));
    }

    @Test
    void strictModeRejectsBlockEntityMismatch() {
        var bad = increment(journal(new ChunkKey(0, 0), b -> b.recordBlockEntity(pos(1, 0, 1), nbt(1), nbt(2))));
        assertThrows(RestoreException.class, () -> StateReconstructor.reconstruct(base(), List.of(bad)));
    }

    @Test
    void reconstructionIsRepeatable() {
        var inc = increment(journal(new ChunkKey(1, 0), b -> b.recordBlock(pos(17, 5, 3), BlockKey.AIR, WATER)));
        assertEquals(StateReconstructor.reconstruct(base(), List.of(inc)), StateReconstructor.reconstruct(base(), List.of(inc)));
    }
}
