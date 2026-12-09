package dev.worldtimeline.core.restore;

import static dev.worldtimeline.core.restore.RestoreFixtures.STONE;
import static dev.worldtimeline.core.restore.RestoreFixtures.TORCH;
import static dev.worldtimeline.core.restore.RestoreFixtures.base;
import static dev.worldtimeline.core.restore.RestoreFixtures.increment;
import static dev.worldtimeline.core.restore.RestoreFixtures.journal;
import static dev.worldtimeline.core.restore.RestoreFixtures.pos;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.worldtimeline.core.area.EntireDimensionArea;
import dev.worldtimeline.core.model.BaseBody;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.model.SnapshotMeta;
import dev.worldtimeline.core.model.SnapshotType;
import dev.worldtimeline.core.storage.CompressionSettings;
import dev.worldtimeline.core.storage.DimensionRepository;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SnapshotChainTest {
    @TempDir
    Path dir;

    @Test
    void reconstructsChainAndProducesRestorePreview() throws IOException {
        DimensionRepository repo = DimensionRepository.open(dir);
        SnapshotId baseId = new SnapshotId(UUID.fromString("11111111-1111-1111-1111-111111111111"));
        SnapshotId inc1Id = new SnapshotId(UUID.fromString("aaaaaaaa-2222-2222-2222-222222222222"));
        SnapshotId inc2Id = new SnapshotId(UUID.fromString("aaaaaaaa-3333-3333-3333-333333333333"));

        BaseBody base = base();
        IncrementBody inc1 = increment(journal(new ChunkKey(0, 0), b -> b.recordBlock(pos(2, 1, 2), BlockKey.AIR, TORCH)));
        IncrementBody inc2 = increment(journal(new ChunkKey(0, 0), b -> b.recordBlock(pos(2, 1, 2), TORCH, STONE)));

        repo.append(new SnapshotMeta(baseId, 0, 1000L, SnapshotType.MANUAL_CHECKPOINT, SnapshotKind.BASE,
                "minecraft:overworld", "Entire dimension", baseId, Optional.empty(), 0, 0, ""), base, CompressionSettings.DEFAULT);
        repo.append(new SnapshotMeta(inc1Id, 1, 2000L, SnapshotType.AUTO_SNAPSHOT, SnapshotKind.INCREMENTAL,
                "minecraft:overworld", "Entire dimension", baseId, Optional.of(baseId),
                inc1.changedBlockCount(), inc1.modifiedBlockEntityCount(), ""), inc1, CompressionSettings.DEFAULT);
        repo.append(new SnapshotMeta(inc2Id, 2, 3000L, SnapshotType.AUTO_SNAPSHOT, SnapshotKind.INCREMENTAL,
                "minecraft:overworld", "Entire dimension", baseId, Optional.of(inc1Id),
                inc2.changedBlockCount(), inc2.modifiedBlockEntityCount(), ""), inc2, CompressionSettings.DEFAULT);

        assertEquals(baseId, repo.resolve("0").orElseThrow().meta().id());
        assertEquals(inc2Id, repo.resolve("latest").orElseThrow().meta().id());
        assertEquals(inc1Id, repo.resolve("aaaaaaaa-2222").orElseThrow().meta().id());
        assertThrows(IllegalArgumentException.class, () -> repo.resolve("aaaaaaaa"));

        WorldImage live = SnapshotChain.reconstruct(repo, inc2Id);
        assertEquals(STONE, live.blockAt(2, 1, 2));

        RestorePreview preview = SnapshotChain.preview(repo, inc1Id, live::chunk, EntireDimensionArea.INSTANCE);
        assertFalse(preview.isNoOp());
        assertEquals(1, preview.stats().changedBlocks());
        assertEquals(1, preview.plan().ops().size());
        assertEquals(TORCH, preview.plan().ops().get(0).block());

        RestorePreview noOp = SnapshotChain.preview(repo, inc2Id, live::chunk, EntireDimensionArea.INSTANCE);
        assertTrue(noOp.isNoOp());
    }

    @Test
    void restoreApplyResultFormatsFailuresClearly() {
        RestoreFailure failure = new RestoreFailure(pos(4, 65, -3), RestorePhase.UPDATE_BLOCK_ENTITY, "Corrupt NBT");
        assertTrue(failure.describe().contains("4,65,-3"));
        assertTrue(failure.describe().contains("Corrupt NBT"));
        RestoreApplyResult result = new RestoreApplyResult(5, 3, 1, java.util.List.of(failure));
        assertTrue(result.hasFailures());
        assertEquals(1, result.failedOps());
    }
}
