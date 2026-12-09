package dev.worldtimeline.core.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotMeta;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DimensionRepositoryTest {
    @TempDir
    Path dir;

    private SnapshotId baseId;
    private SnapshotId firstId;
    private SnapshotId secondId;
    private DimensionRepository repository;

    @BeforeEach
    void populate() throws IOException {
        repository = DimensionRepository.open(dir);
        baseId = SnapshotId.random();
        firstId = SnapshotId.random();
        secondId = SnapshotId.random();
        IncrementBody body = TestData.incrementBody();
        repository.append(TestData.baseMeta(baseId, repository.nextSequence(), Optional.empty()), TestData.baseBody(), CompressionSettings.DEFAULT);
        repository.append(TestData.incrementMeta(firstId, repository.nextSequence(), baseId, baseId, body), body, CompressionSettings.DEFAULT);
        repository.append(TestData.incrementMeta(secondId, repository.nextSequence(), baseId, firstId, body), body, CompressionSettings.DEFAULT);
    }

    @Test
    void listsSnapshotsInTimelineOrderAndLoadsThem() throws IOException {
        List<SnapshotRecord> records = repository.list();
        assertEquals(List.of(baseId, firstId, secondId), records.stream().map(r -> r.meta().id()).toList());
        assertEquals(3, repository.nextSequence());
        assertTrue(repository.totalSizeBytes() > 0);
        assertEquals(TestData.baseBody(), repository.load(baseId).body());
        assertEquals(TestData.incrementBody(), repository.load(secondId).body());
        assertThrows(NoSuchElementException.class, () -> repository.load(SnapshotId.random()));
    }

    @Test
    void stateSurvivesReopen() throws IOException {
        DimensionRepository reopened = DimensionRepository.open(dir);
        assertEquals(repository.list(), reopened.list());
        assertEquals(3, reopened.nextSequence());
        assertTrue(reopened.recoveryNotes().isEmpty());
    }

    @Test
    void missingManifestIsRebuiltFromSnapshotFiles() throws IOException {
        Files.delete(dir.resolve(DimensionRepository.MANIFEST_FILE));
        DimensionRepository reopened = DimensionRepository.open(dir);
        assertEquals(repository.list(), reopened.list());
        assertTrue(Files.exists(dir.resolve(DimensionRepository.MANIFEST_FILE)));
    }

    @Test
    void corruptManifestIsRebuiltFromSnapshotFiles() throws IOException {
        Path manifest = dir.resolve(DimensionRepository.MANIFEST_FILE);
        byte[] bytes = Files.readAllBytes(manifest);
        bytes[bytes.length / 2] ^= 0x10;
        Files.write(manifest, bytes);
        DimensionRepository reopened = DimensionRepository.open(dir);
        assertEquals(repository.list(), reopened.list());
        assertTrue(reopened.recoveryNotes().stream().anyMatch(note -> note.startsWith("Manifest rebuilt")));
    }

    @Test
    void damagedSnapshotFileIsSkippedNotFatal() throws IOException {
        Path manifest = dir.resolve(DimensionRepository.MANIFEST_FILE);
        Files.delete(manifest);
        Path victim = repository.pathOf(repository.find(secondId).orElseThrow());
        Files.write(victim, new byte[40]);
        DimensionRepository reopened = DimensionRepository.open(dir);
        assertEquals(2, reopened.list().size());
        assertTrue(reopened.find(secondId).isEmpty());
        assertTrue(reopened.recoveryNotes().stream().anyMatch(note -> note.startsWith("Skipped")));
    }

    @Test
    void deletedFilesAreDroppedAndTemporaryFilesRemoved() throws IOException {
        Files.delete(repository.pathOf(repository.find(secondId).orElseThrow()));
        Path leftover = dir.resolve(DimensionRepository.SNAPSHOT_DIRECTORY).resolve("x.wts.abc.tmp");
        Files.write(leftover, new byte[]{1});
        DimensionRepository reopened = DimensionRepository.open(dir);
        assertEquals(2, reopened.list().size());
        assertFalse(Files.exists(leftover));
    }

    @Test
    void deleteRefusesSnapshotsThatOthersDependOn() throws IOException {
        SnapshotInUseException base = assertThrows(SnapshotInUseException.class, () -> repository.delete(baseId));
        assertEquals(2, base.dependents().size());
        assertThrows(SnapshotInUseException.class, () -> repository.delete(firstId));
        repository.delete(secondId);
        repository.delete(firstId);
        repository.delete(baseId);
        assertTrue(repository.list().isEmpty());
        assertEquals(0, DimensionRepository.open(dir).list().size());
    }

    @Test
    void baseCheckpointDoesNotDependOnItsTimelineParent() throws IOException {
        SnapshotId newBase = SnapshotId.random();
        repository.append(TestData.baseMeta(newBase, repository.nextSequence(), Optional.of(secondId)), TestData.baseBody(), CompressionSettings.DEFAULT);
        assertTrue(repository.dependentsOf(secondId).isEmpty());
        repository.delete(secondId);
        assertEquals(3, repository.list().size());
    }

    @Test
    void appendValidatesChainAndSequence() throws IOException {
        IncrementBody body = TestData.incrementBody();
        SnapshotMeta unknownParent = TestData.incrementMeta(SnapshotId.random(), repository.nextSequence(), baseId, SnapshotId.random(), body);
        assertThrows(IllegalArgumentException.class, () -> repository.append(unknownParent, body, CompressionSettings.DEFAULT));
        SnapshotMeta stale = TestData.incrementMeta(SnapshotId.random(), 1, baseId, firstId, body);
        assertThrows(IllegalArgumentException.class, () -> repository.append(stale, body, CompressionSettings.DEFAULT));
        SnapshotMeta incrementAsBase = TestData.incrementMeta(SnapshotId.random(), repository.nextSequence(), firstId, secondId, body);
        assertThrows(IllegalArgumentException.class, () -> repository.append(incrementAsBase, body, CompressionSettings.DEFAULT));
        SnapshotId otherBase = SnapshotId.random();
        repository.append(TestData.baseMeta(otherBase, repository.nextSequence(), Optional.of(secondId)), TestData.baseBody(), CompressionSettings.DEFAULT);
        SnapshotMeta crossChain = TestData.incrementMeta(SnapshotId.random(), repository.nextSequence(), otherBase, secondId, body);
        assertThrows(IllegalArgumentException.class, () -> repository.append(crossChain, body, CompressionSettings.DEFAULT));
        SnapshotMeta duplicate = TestData.baseMeta(baseId, repository.nextSequence(), Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> repository.append(duplicate, TestData.baseBody(), CompressionSettings.DEFAULT));
        assertEquals(4, repository.list().size());
        try (var files = Files.list(dir.resolve(DimensionRepository.SNAPSHOT_DIRECTORY))) {
            assertEquals(4, files.count());
        }
    }
}
