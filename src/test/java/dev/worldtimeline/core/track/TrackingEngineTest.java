package dev.worldtimeline.core.track;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.worldtimeline.core.area.ChunkSetArea;
import dev.worldtimeline.core.area.CuboidArea;
import dev.worldtimeline.core.area.EntireDimensionArea;
import dev.worldtimeline.core.area.PlayerRadiusArea;
import dev.worldtimeline.core.model.BaseBody;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.PackedPos;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.model.SnapshotType;
import dev.worldtimeline.core.schedule.MonotonicClock;
import dev.worldtimeline.core.schedule.ScheduleConfig;
import dev.worldtimeline.core.storage.DimensionRepository;
import dev.worldtimeline.core.storage.SnapshotRecord;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class TrackingEngineTest {
    private static final BlockKey STONE = new BlockKey("minecraft:stone");
    private static final BlockKey DIRT = new BlockKey("minecraft:dirt");
    private static final BlockKey AIR = BlockKey.AIR;

    private static final class Harness {
        final FakeWorld world = new FakeWorld();
        final AtomicLong now = new AtomicLong(1_000);
        final ArrayDeque<Runnable> mainThread = new ArrayDeque<>();
        final List<String> events = new ArrayList<>();
        final DimensionRepository repository;
        final TrackingEngine engine;

        Harness(TrackerSettings settings) throws IOException {
            repository = DimensionRepository.open(Files.createTempDirectory("wt-engine"));
            SnapshotWriteQueue queue = new SnapshotWriteQueue(repository, settings.compression(), settings.writeQueueCapacity(), "wt-test-writer");
            MonotonicClock clock = now::get;
            SnapshotListener listener = new SnapshotListener() {
                @Override
                public void completed(SnapshotType type, SnapshotRecord record) {
                    events.add("completed:" + type + ":" + record.meta().kind());
                }

                @Override
                public void skipped(SnapshotType type, String reason) {
                    events.add("skipped:" + type);
                }

                @Override
                public void failed(SnapshotType type, String reason) {
                    events.add("failed:" + type + ":" + reason);
                }
            };
            engine = new TrackingEngine(world, world.index, repository, queue, settings, clock, now::get,
                    mainThread::add, listener);
        }

        void load(int x, int z) {
            ChunkKey key = new ChunkKey(x, z);
            world.load(key);
            engine.onChunkLoaded(key);
        }

        void await(int snapshots) throws InterruptedException {
            long deadline = System.currentTimeMillis() + 10_000;
            while (repository.list().size() < snapshots && System.currentTimeMillis() < deadline) {
                engine.tick();
                Thread.sleep(5);
            }
            Thread.sleep(20);
            drain();
            assertEquals(snapshots, repository.list().size());
        }

        void drain() {
            Runnable task;
            while ((task = mainThread.poll()) != null) {
                task.run();
            }
        }

        SnapshotRecord last() {
            List<SnapshotRecord> all = repository.list();
            return all.get(all.size() - 1);
        }
    }

    private static TrackerSettings fastSettings() {
        return new TrackerSettings(48, 500_000, 4096, 4, 0, 512, 1_000_000_000L, 2, 8, TrackerSettings.DEFAULT.compression());
    }

    @Test
    void activationWritesBaseThenManualSnapshotWritesIncrement() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.load(1, 0);
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        assertEquals(SnapshotKind.BASE, h.last().meta().kind());
        BaseBody base = (BaseBody) h.repository.load(h.last().meta().id()).body();
        assertEquals(2, base.chunkCount());

        h.engine.recordBlock(3, 70, 4, AIR, STONE);
        h.engine.recordBlock(3, 70, 4, STONE, DIRT);
        h.engine.recordBlock(20, 10, 2, STONE, AIR);
        assertEquals(RequestResult.ACCEPTED, h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, "my save"));
        h.await(2);
        SnapshotRecord record = h.last();
        assertEquals(SnapshotKind.INCREMENTAL, record.meta().kind());
        assertEquals(SnapshotType.MANUAL_CHECKPOINT, record.meta().type());
        assertEquals("my save", record.meta().description());
        assertEquals(2, record.meta().changedBlocks());
        assertEquals(h.repository.list().get(0).meta().id(), record.meta().baseId());
        IncrementBody body = (IncrementBody) h.repository.load(record.meta().id()).body();
        assertEquals(2, body.chunkCount());
        assertTrue(h.events.contains("completed:MANUAL_CHECKPOINT:INCREMENTAL"));
        h.engine.shutdown(false);
    }

    @Test
    void netZeroChangesAreNotJournaled() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        h.engine.recordBlock(1, 1, 1, AIR, STONE);
        h.engine.recordBlock(1, 1, 1, STONE, AIR);
        h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, "");
        h.await(2);
        assertEquals(0, h.last().meta().changedBlocks());
        h.engine.shutdown(false);
    }

    @Test
    void autoSnapshotWithoutChangesIsSkippedButManualIsKept() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.engine.configureSchedule(ScheduleConfig.DEFAULT.withAutoEnabled(true).withInterval(10_000));
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        h.now.addAndGet(10_500);
        h.engine.tick();
        h.drain();
        assertEquals(1, h.repository.list().size());
        assertTrue(h.events.contains("skipped:AUTO_SNAPSHOT"));
        h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, "");
        h.await(2);
        h.engine.shutdown(false);
    }

    @Test
    void manualSnapshotDoesNotTouchAutoCountdown() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.engine.configureSchedule(ScheduleConfig.DEFAULT.withAutoEnabled(true).withInterval(60_000));
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        h.now.addAndGet(20_000);
        long before = h.engine.status().millisUntilNext().orElseThrow();
        h.engine.recordBlock(1, 1, 1, AIR, STONE);
        h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, "");
        h.await(2);
        assertEquals(before, h.engine.status().millisUntilNext().orElseThrow());
        h.engine.shutdown(false);
    }

    @Test
    void autoSnapshotFiresWithChangesAndCountdownRearms() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.engine.configureSchedule(ScheduleConfig.DEFAULT.withAutoEnabled(true).withInterval(10_000));
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        h.engine.recordBlock(2, 2, 2, AIR, STONE);
        h.now.addAndGet(10_000);
        h.await(2);
        assertEquals(SnapshotType.AUTO_SNAPSHOT, h.last().meta().type());
        assertEquals(10_000, h.engine.status().millisUntilNext().orElseThrow());
        h.engine.shutdown(false);
    }

    @Test
    void pausedAutoSavingProducesNothing() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.engine.configureSchedule(ScheduleConfig.DEFAULT.withAutoEnabled(true).withInterval(10_000));
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        h.engine.recordBlock(2, 2, 2, AIR, STONE);
        h.engine.pauseAuto();
        h.now.addAndGet(100_000);
        h.engine.tick();
        h.drain();
        assertEquals(1, h.repository.list().size());
        h.engine.resumeAuto();
        h.now.addAndGet(10_000);
        h.await(2);
        h.engine.shutdown(false);
    }

    @Test
    void blockEntityMutationWithoutBlockChangeIsJournaled() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        long pos = PackedPos.pack(5, 64, 5);
        h.world.blockEntities.get(new ChunkKey(0, 0)).put(pos, NbtBlob.of(new byte[]{1}));
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        h.world.blockEntities.get(new ChunkKey(0, 0)).put(pos, NbtBlob.of(new byte[]{1, 2}));
        h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, "");
        h.await(2);
        assertEquals(0, h.last().meta().changedBlocks());
        assertEquals(1, h.last().meta().modifiedBlockEntities());
        h.engine.shutdown(false);
    }

    @Test
    void rollingScanPicksUpBlockEntityChangesWithoutExplicitRequest() throws Exception {
        TrackerSettings settings = new TrackerSettings(48, 500_000, 4096, 4, 0, 0, 1_000_000_000L, 2, 8,
                TrackerSettings.DEFAULT.compression());
        Harness h = new Harness(settings);
        h.load(0, 0);
        long pos = PackedPos.pack(5, 64, 5);
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        h.world.blockEntities.get(new ChunkKey(0, 0)).put(pos, NbtBlob.of(new byte[]{7}));
        h.engine.tick();
        assertEquals(1, h.engine.status().pendingChanges());
        h.engine.shutdown(false);
    }

    @Test
    void changesOutsideCuboidAreIgnored() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.engine.activate(CuboidArea.between(0, 0, 0, 7, 10, 7));
        h.await(1);
        h.engine.recordBlock(3, 5, 3, AIR, STONE);
        h.engine.recordBlock(8, 5, 3, AIR, STONE);
        h.engine.recordBlock(3, 11, 3, AIR, STONE);
        h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, "");
        h.await(2);
        assertEquals(1, h.last().meta().changedBlocks());
        h.engine.shutdown(false);
    }

    @Test
    void chunkSelectionOnlyCapturesSelectedLoadedChunks() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.load(1, 1);
        h.load(5, 5);
        h.engine.activate(new ChunkSetArea(Set.of(new ChunkKey(1, 1), new ChunkKey(9, 9))));
        h.await(1);
        BaseBody base = (BaseBody) h.repository.load(h.last().meta().id()).body();
        assertEquals(1, base.chunkCount());
        assertEquals(new ChunkKey(1, 1), base.chunks().get(0).key());
        h.engine.shutdown(false);
    }

    @Test
    void newlyLoadedTrackedChunkForcesNewBase() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        h.load(3, 3);
        h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, "");
        h.await(2);
        assertEquals(SnapshotKind.BASE, h.last().meta().kind());
        BaseBody base = (BaseBody) h.repository.load(h.last().meta().id()).body();
        assertEquals(2, base.chunkCount());
        h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, "");
        h.await(3);
        assertEquals(SnapshotKind.INCREMENTAL, h.last().meta().kind());
        h.engine.shutdown(false);
    }

    @Test
    void unloadedAndReloadedChunkStaysCovered() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.load(1, 0);
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        ChunkKey key = new ChunkKey(1, 0);
        h.engine.onChunkUnloading(key);
        h.world.unload(key);
        h.load(1, 0);
        h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, "");
        h.await(2);
        assertEquals(SnapshotKind.INCREMENTAL, h.last().meta().kind());
        h.engine.shutdown(false);
    }

    @Test
    void fullCheckpointIsForcedAfterConfiguredIncrementCount() throws Exception {
        TrackerSettings settings = fastSettings().withCheckpointEvery(2);
        Harness h = new Harness(settings);
        h.load(0, 0);
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        for (int i = 2; i <= 4; i++) {
            h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, "");
            h.await(i);
        }
        List<SnapshotKind> kinds = h.repository.list().stream().map(r -> r.meta().kind()).toList();
        assertEquals(List.of(SnapshotKind.BASE, SnapshotKind.INCREMENTAL, SnapshotKind.INCREMENTAL, SnapshotKind.BASE), kinds);
        h.engine.shutdown(false);
    }

    @Test
    void suppressedChangesAreNotRecorded() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        try (Suppression ignored = h.engine.suppress()) {
            h.engine.recordBlock(1, 1, 1, AIR, STONE);
        }
        h.engine.recordBlock(2, 2, 2, AIR, STONE);
        assertEquals(1, h.engine.status().pendingChanges());
        h.engine.shutdown(false);
    }

    @Test
    void followingRadiusDropsLeftChunksAndRebasesForEnteredOnes() throws Exception {
        Harness h = new Harness(fastSettings());
        for (int x = -3; x <= 6; x++) {
            h.load(x, 0);
        }
        h.engine.activate(new PlayerRadiusArea(16, true, 0, 0));
        h.await(1);
        BaseBody first = (BaseBody) h.repository.load(h.last().meta().id()).body();
        assertEquals(3, first.chunkCount());
        h.engine.updateFollowAnchor(64, 0);
        assertTrue(h.engine.status().uncoveredChunks() > 0);
        assertTrue(h.engine.area().orElseThrow() instanceof PlayerRadiusArea);
        h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, "");
        h.await(2);
        assertEquals(SnapshotKind.BASE, h.last().meta().kind());
        h.engine.shutdown(false);
    }

    @Test
    void shutdownFlushesPendingChangesWhenEnabled() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.engine.configureSchedule(ScheduleConfig.DEFAULT.withSaveOnWorldExit(true));
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        h.engine.recordBlock(1, 1, 1, AIR, STONE);
        h.engine.shutdown(true);
        DimensionRepository reopened = DimensionRepository.open(h.repository.pathOf(h.last()).getParent().getParent());
        assertEquals(2, reopened.list().size());
        assertEquals("Saved on world exit", reopened.list().get(1).meta().description());
    }

    @Test
    void shutdownWithoutFlagLeavesRepositoryUntouched() throws Exception {
        Harness h = new Harness(fastSettings());
        h.load(0, 0);
        h.engine.configureSchedule(ScheduleConfig.DEFAULT.withSaveOnWorldExit(false));
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.await(1);
        h.engine.recordBlock(1, 1, 1, AIR, STONE);
        h.engine.shutdown(true);
        assertEquals(1, h.repository.list().size());
    }

    @Test
    void restartedSessionBeginsWithFreshBase() throws Exception {
        Harness first = new Harness(fastSettings());
        first.load(0, 0);
        first.engine.activate(EntireDimensionArea.INSTANCE);
        first.await(1);
        first.engine.shutdown(false);
        FakeWorld world = new FakeWorld();
        DimensionRepository repository = DimensionRepository.open(first.repository.pathOf(first.last()).getParent().getParent());
        SnapshotWriteQueue queue = new SnapshotWriteQueue(repository, TrackerSettings.DEFAULT.compression(), 2, "wt-test-writer-2");
        TrackingEngine engine = new TrackingEngine(world, world.index, repository, queue, fastSettings(),
                () -> 0L, () -> 5L, Runnable::run, SnapshotListener.NONE);
        world.load(new ChunkKey(0, 0));
        engine.activate(EntireDimensionArea.INSTANCE);
        engine.tick();
        engine.shutdown(false);
        assertEquals(2, repository.list().size());
        assertEquals(SnapshotKind.BASE, repository.list().get(1).meta().kind());
        assertEquals(1, repository.list().get(1).meta().sequence());
        assertFalse(repository.list().get(1).meta().parentId().isEmpty());
    }

    @Test
    void inactiveEngineRejectsRequests() throws Exception {
        Harness h = new Harness(fastSettings());
        assertEquals(RequestResult.INACTIVE, h.engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, ""));
        h.engine.shutdown(false);
    }

    @Test
    void oversizedAreaIsRejectedWithoutCapturing() throws Exception {
        TrackerSettings settings = new TrackerSettings(48, 500_000, 2, 4, 0, 512, 1_000_000_000L, 2, 8,
                TrackerSettings.DEFAULT.compression());
        Harness h = new Harness(settings);
        h.load(0, 0);
        h.load(1, 0);
        h.load(2, 0);
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.engine.tick();
        assertEquals(0, h.world.captures);
        assertTrue(h.events.stream().anyMatch(event -> event.startsWith("failed:")));
        h.engine.shutdown(false);
    }

    @Test
    void timeSlicedCaptureSpansSeveralTicks() throws Exception {
        TrackerSettings settings = new TrackerSettings(48, 500_000, 4096, 4, 0, 512, 0L, 2, 8,
                TrackerSettings.DEFAULT.compression());
        Harness h = new Harness(settings);
        for (int x = 0; x < 5; x++) {
            h.load(x, 0);
        }
        h.engine.activate(EntireDimensionArea.INSTANCE);
        h.engine.tick();
        assertTrue(h.engine.status().capturing());
        assertTrue(h.engine.status().captureDone() < 5);
        h.await(1);
        assertEquals(5, h.world.captures);
        assertFalse(h.engine.status().capturing());
        h.engine.shutdown(false);
    }
}
