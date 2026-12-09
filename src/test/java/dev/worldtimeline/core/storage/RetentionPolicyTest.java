package dev.worldtimeline.core.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.model.SnapshotMeta;
import dev.worldtimeline.core.model.SnapshotType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RetentionPolicyTest {
    @TempDir
    Path dir;

    @Test
    void retentionPolicyStoreRoundTripsAndRejectsInvalid() throws IOException {
        Path file = dir.resolve(RetentionPolicyStore.FILE_NAME);
        assertEquals(RetentionPolicy.DEFAULT, RetentionPolicyStore.load(file));
        RetentionPolicy custom = new RetentionPolicy(1024L * 1024L, 25, 86_400_000L);
        RetentionPolicyStore.save(file, custom);
        assertEquals(custom, RetentionPolicyStore.load(file));
        Files.writeString(file, "retention.maxSnapshots=-5\n");
        assertThrows(IOException.class, () -> RetentionPolicyStore.load(file));
    }

    @Test
    void ageCleanupPreservesBaseRequiredByFreshIncrement() throws IOException {
        DimensionRepository repo = DimensionRepository.open(dir.resolve("age"));
        SnapshotId baseId = SnapshotId.random();
        SnapshotId oldIncId = SnapshotId.random();
        SnapshotId freshIncId = SnapshotId.random();
        IncrementBody body = TestData.incrementBody();
        repo.append(meta(baseId, repo.nextSequence(), 1_000L, SnapshotType.AUTO_SNAPSHOT, SnapshotKind.BASE, baseId, Optional.empty(), 0, 0),
                TestData.baseBody(), CompressionSettings.DEFAULT);
        repo.append(meta(oldIncId, repo.nextSequence(), 2_000L, SnapshotType.AUTO_SNAPSHOT, SnapshotKind.INCREMENTAL, baseId, Optional.of(baseId),
                body.changedBlockCount(), body.modifiedBlockEntityCount()), body, CompressionSettings.DEFAULT);
        repo.append(meta(freshIncId, repo.nextSequence(), 9_500L, SnapshotType.AUTO_SNAPSHOT, SnapshotKind.INCREMENTAL, baseId, Optional.of(oldIncId),
                body.changedBlockCount(), body.modifiedBlockEntityCount()), body, CompressionSettings.DEFAULT);

        RetentionReport blocked = repo.applyRetention(new RetentionPolicy(0, 0, 5_000L), 10_000L, false);
        assertEquals(0, blocked.deletedCount());
        assertEquals(3, repo.list().size());

        RetentionReport expiredAll = repo.applyRetention(new RetentionPolicy(0, 0, 5_000L), 20_000L, false);
        assertEquals(3, expiredAll.deletedCount());
        assertTrue(repo.list().isEmpty());
    }

    @Test
    void countAndSizeCleanupDeleteOldChainsLeafFirstAndRespectManualUnlessForced() throws IOException {
        DimensionRepository repo = DimensionRepository.open(dir.resolve("limits"));
        IncrementBody body = TestData.incrementBody();
        SnapshotId b0 = SnapshotId.random();
        SnapshotId i1 = SnapshotId.random();
        SnapshotId manualInc = SnapshotId.random();
        SnapshotId b3 = SnapshotId.random();

        repo.append(meta(b0, repo.nextSequence(), 1000L, SnapshotType.AUTO_SNAPSHOT, SnapshotKind.BASE, b0, Optional.empty(), 0, 0),
                TestData.baseBody(), CompressionSettings.DEFAULT);
        repo.append(meta(i1, repo.nextSequence(), 2000L, SnapshotType.AUTO_SNAPSHOT, SnapshotKind.INCREMENTAL, b0, Optional.of(b0),
                body.changedBlockCount(), body.modifiedBlockEntityCount()), body, CompressionSettings.DEFAULT);
        repo.append(meta(manualInc, repo.nextSequence(), 3000L, SnapshotType.MANUAL_CHECKPOINT, SnapshotKind.INCREMENTAL, b0, Optional.of(i1),
                body.changedBlockCount(), body.modifiedBlockEntityCount()), body, CompressionSettings.DEFAULT);
        repo.append(meta(b3, repo.nextSequence(), 4000L, SnapshotType.AUTO_SNAPSHOT, SnapshotKind.BASE, b3, Optional.of(manualInc), 0, 0),
                TestData.baseBody(), CompressionSettings.DEFAULT);

        RetentionPolicy countPolicy = new RetentionPolicy(0, 1, 0);
        RetentionReport preview = repo.previewRetention(countPolicy, 5000L, false);
        assertEquals(0, preview.deletedCount());
        assertEquals(1, preview.skippedManual());
        assertEquals(2, preview.skippedInUse());

        RetentionReport nonForced = repo.applyRetention(countPolicy, 5000L, false);
        assertEquals(0, nonForced.deletedCount());
        assertEquals(4, repo.list().size());

        RetentionReport forced = repo.applyRetention(countPolicy, 5000L, true);
        assertEquals(List.of(manualInc, i1, b0), forced.deleted().stream().map(r -> r.meta().id()).toList());
        assertEquals(List.of(b3), repo.list().stream().map(r -> r.meta().id()).toList());
        assertEquals(1, forced.remainingSnapshots());
    }

    @Test
    void storageSizeLimitDeletesOldestBasesAndRespectsPinned() throws IOException {
        DimensionRepository repo = DimensionRepository.open(dir.resolve("size"));
        SnapshotId b0 = SnapshotId.random();
        SnapshotId b1 = SnapshotId.random();
        SnapshotId b2 = SnapshotId.random();
        repo.append(meta(b0, repo.nextSequence(), 1000L, SnapshotType.AUTO_SNAPSHOT, SnapshotKind.BASE, b0, Optional.empty(), 0, 0),
                TestData.baseBody(), CompressionSettings.DEFAULT);
        repo.append(meta(b1, repo.nextSequence(), 2000L, SnapshotType.AUTO_SNAPSHOT, SnapshotKind.BASE, b1, Optional.of(b0), 0, 0),
                TestData.baseBody(), CompressionSettings.DEFAULT);
        repo.append(meta(b2, repo.nextSequence(), 3000L, SnapshotType.AUTO_SNAPSHOT, SnapshotKind.BASE, b2, Optional.of(b1), 0, 0),
                TestData.baseBody(), CompressionSettings.DEFAULT);

        long oneFileSize = repo.find(b2).orElseThrow().sizeBytes();
        RetentionReport report = repo.applyRetention(new RetentionPolicy(oneFileSize * 2, 0, 0), 4000L, false, Set.of(b0));
        assertEquals(List.of(b1), report.deleted().stream().map(r -> r.meta().id()).toList());
        assertEquals(List.of(b0, b2), repo.list().stream().map(r -> r.meta().id()).toList());
        assertFalse(repo.totalSizeBytes() > oneFileSize * 2);
    }

    private static SnapshotMeta meta(SnapshotId id, long seq, long created, SnapshotType type, SnapshotKind kind,
                                     SnapshotId baseId, Optional<SnapshotId> parentId, long blocks, long entities) {
        return new SnapshotMeta(id, seq, created, type, kind, "minecraft:overworld", "Entire dimension",
                baseId, parentId, blocks, entities, "");
    }
}
