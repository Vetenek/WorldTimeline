package dev.worldtimeline.core.restore;

import static dev.worldtimeline.core.restore.RestoreFixtures.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.worldtimeline.core.area.ChunkSetArea;
import dev.worldtimeline.core.area.CuboidArea;
import dev.worldtimeline.core.area.EntireDimensionArea;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.NbtBlob;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RestorePlannerTest {
    private static WorldImage current() {
        var inc = increment(
                journal(new ChunkKey(0, 0), b -> {
                    b.recordBlock(pos(2, 1, 2), BlockKey.AIR, TORCH);
                    b.recordBlock(pos(2, 0, 2), STONE, BlockKey.AIR);
                    b.recordBlock(pos(5, 2, 5), BlockKey.AIR, STONE);
                    b.recordBlock(pos(6, 2, 6), BlockKey.AIR, WATER);
                    b.recordBlockEntity(pos(7, 0, 7), NbtBlob.ABSENT, nbt(1));
                }),
                journal(new ChunkKey(1, 0), b -> b.recordBlock(pos(20, 3, 3), BlockKey.AIR, STONE)));
        return StateReconstructor.reconstruct(base(), List.of(inc));
    }

    @Test
    void restoreRevertsToTarget() {
        WorldImage target = WorldImage.of(base());
        RestorePlan plan = RestorePlanner.plan(target, current(), EntireDimensionArea.INSTANCE);
        assertEquals(6, plan.ops().size());
        assertEquals(Set.of(new ChunkKey(0, 0), new ChunkKey(1, 0)), plan.chunks());
    }

    @Test
    void phasesAreOrderedSafely() {
        var target = StateReconstructor.reconstruct(base(), List.of(increment(journal(new ChunkKey(0, 0), b -> {
            b.recordBlock(pos(2, 0, 2), STONE, DIRT);
            b.recordBlock(pos(2, 1, 2), BlockKey.AIR, TORCH);
            b.recordBlock(pos(3, 1, 3), BlockKey.AIR, WATER);
            b.recordBlock(pos(8, 0, 8), STONE, BlockKey.AIR);
            b.recordBlockEntity(pos(9, 0, 9), NbtBlob.ABSENT, nbt(4));
        }))));
        var withDependents = StateReconstructor.reconstruct(base(), List.of(increment(journal(new ChunkKey(0, 0), b -> {
            b.recordBlock(pos(8, 1, 8), BlockKey.AIR, TORCH);
        }))));
        RestorePlan plan = RestorePlanner.plan(target, withDependents, EntireDimensionArea.INSTANCE);
        List<RestorePhase> phases = plan.ops().stream().map(RestoreOp::phase).toList();
        assertEquals(List.of(RestorePhase.REMOVE_DEPENDENT, RestorePhase.REMOVE_SUPPORT, RestorePhase.PLACE_SUPPORT,
                RestorePhase.PLACE_FLUID, RestorePhase.PLACE_ATTACHED, RestorePhase.UPDATE_BLOCK_ENTITY), phases);
    }

    @Test
    void removalIsTopDownAndPlacementBottomUp() {
        var tall = StateReconstructor.reconstruct(base(), List.of(increment(journal(new ChunkKey(0, 0), b -> {
            b.recordBlock(pos(1, 1, 1), BlockKey.AIR, STONE);
            b.recordBlock(pos(1, 2, 1), BlockKey.AIR, STONE);
            b.recordBlock(pos(1, 3, 1), BlockKey.AIR, STONE);
        }))));
        List<Integer> removal = RestorePlanner.plan(WorldImage.of(base()), tall, EntireDimensionArea.INSTANCE)
                .ops().stream().map(RestoreOp::y).toList();
        assertEquals(List.of(3, 2, 1), removal);
        List<Integer> placement = RestorePlanner.plan(tall, WorldImage.of(base()), EntireDimensionArea.INSTANCE)
                .ops().stream().map(RestoreOp::y).toList();
        assertEquals(List.of(1, 2, 3), placement);
    }

    @Test
    void placementCarriesTargetBlockEntity() {
        var target = StateReconstructor.reconstruct(base(), List.of(increment(journal(new ChunkKey(0, 0), b -> {
            b.recordBlock(pos(4, 1, 4), BlockKey.AIR, CHEST);
            b.recordBlockEntity(pos(4, 1, 4), NbtBlob.ABSENT, nbt(5, 6));
        }))));
        RestorePlan plan = RestorePlanner.plan(target, WorldImage.of(base()), EntireDimensionArea.INSTANCE);
        assertEquals(1, plan.ops().size());
        assertEquals(nbt(5, 6), plan.ops().get(0).blockEntity());
        assertEquals(CHEST, plan.ops().get(0).block());
    }

    @Test
    void planIsStrictlyFilteredByArea() {
        WorldImage target = WorldImage.of(base());
        RestorePlan cuboid = RestorePlanner.plan(target, current(), CuboidArea.between(0, 0, 0, 3, 5, 3));
        assertEquals(2, cuboid.ops().size());
        assertTrue(cuboid.ops().stream().allMatch(op -> op.x() <= 3 && op.z() <= 3));
        RestorePlan chunk = RestorePlanner.plan(target, current(), new ChunkSetArea(Set.of(new ChunkKey(1, 0))));
        assertEquals(1, chunk.ops().size());
        assertEquals(20, chunk.ops().get(0).x());
    }

    @Test
    void emptyAreaProducesEmptyPlan() {
        RestorePlan plan = RestorePlanner.plan(WorldImage.of(base()), current(), ChunkSetArea.EMPTY);
        assertTrue(plan.isEmpty());
    }

    @Test
    void identicalStateProducesEmptyPlan() {
        WorldImage world = WorldImage.of(base());
        assertTrue(RestorePlanner.plan(world, world, EntireDimensionArea.INSTANCE).isEmpty());
    }

    @Test
    void planConstructorRejectsOutsideOperations() {
        RestoreOp outside = new RestoreOp(RestorePhase.PLACE_SUPPORT, pos(100, 0, 100), STONE, NbtBlob.ABSENT);
        assertThrows(IllegalArgumentException.class,
                () -> new RestorePlan(CuboidArea.between(0, 0, 0, 3, 3, 3), List.of(outside), new java.util.TreeSet<>()));
    }

    @Test
    void planIsDeterministic() {
        WorldImage target = WorldImage.of(base());
        RestorePlan a = RestorePlanner.plan(target, current(), EntireDimensionArea.INSTANCE);
        RestorePlan b = RestorePlanner.plan(target, current(), EntireDimensionArea.INSTANCE);
        assertEquals(a.ops(), b.ops());
        assertEquals(a.fingerprint(), b.fingerprint());
        assertFalse(a.fingerprint().isEmpty());
    }

    @Test
    void livePlanSkipsUnavailableChunks() {
        WorldImage target = WorldImage.of(base());
        WorldImage live = current();
        LiveChunkSource source = key -> key.equals(new ChunkKey(1, 0)) ? Optional.empty() : live.chunk(key);
        RestorePlan plan = RestorePlanner.plan(target, source, EntireDimensionArea.INSTANCE);
        assertEquals(Set.of(new ChunkKey(1, 0)), plan.skippedChunks());
        assertEquals(Set.of(new ChunkKey(0, 0)), plan.chunks());
        assertEquals(5, plan.ops().size());
    }

    @Test
    void blockEntityOnlyChangeUsesUpdatePhase() {
        var live = StateReconstructor.reconstruct(base(), List.of(increment(journal(new ChunkKey(0, 0),
                b -> b.recordBlockEntity(pos(7, 0, 7), NbtBlob.ABSENT, nbt(1))))));
        RestorePlan plan = RestorePlanner.plan(WorldImage.of(base()), live, EntireDimensionArea.INSTANCE);
        assertEquals(1, plan.ops().size());
        assertEquals(RestorePhase.UPDATE_BLOCK_ENTITY, plan.ops().get(0).phase());
        assertTrue(plan.ops().get(0).blockEntity().isAbsent());
        assertFalse(plan.ops().get(0).changesBlock());
    }
}
