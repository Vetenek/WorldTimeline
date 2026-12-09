package dev.worldtimeline.core.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.model.SnapshotMeta;
import dev.worldtimeline.core.model.SnapshotType;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SnapshotArchiveTest {
    @TempDir
    Path dir;

    @Test
    void exportChainAndImportIntoFreshAndPopulatedRepos() throws IOException {
        DimensionRepository source = DimensionRepository.open(dir.resolve("source"));
        SnapshotId baseId = SnapshotId.random();
        SnapshotId inc1Id = SnapshotId.random();
        SnapshotId base2Id = SnapshotId.random();
        IncrementBody body = TestData.incrementBody();

        source.append(TestData.baseMeta(baseId, source.nextSequence(), Optional.empty()),
                TestData.baseBody(), CompressionSettings.DEFAULT);
        source.append(TestData.incrementMeta(inc1Id, source.nextSequence(), baseId, baseId, body),
                body, CompressionSettings.DEFAULT);
        source.append(TestData.baseMeta(base2Id, source.nextSequence(), Optional.of(inc1Id)),
                TestData.baseBody(), CompressionSettings.DEFAULT);

        Path chainArchive = dir.resolve("chain.zip");
        SnapshotArchive.ExportResult chainExport = SnapshotArchive.exportChain(source, inc1Id, chainArchive);
        assertEquals(List.of(baseId, inc1Id), chainExport.exportedIds());
        assertTrue(Files.isRegularFile(chainArchive));

        DimensionRepository fresh = DimensionRepository.open(dir.resolve("fresh"));
        SnapshotArchive.ImportResult imported = SnapshotArchive.importArchive(
                fresh, chainArchive, CompressionSettings.DEFAULT, Optional.of("minecraft:overworld"));
        assertEquals(List.of(baseId, inc1Id), imported.importedIds());
        assertTrue(imported.skippedIds().isEmpty());
        assertEquals(TestData.incrementBody(), fresh.load(inc1Id).body());

        SnapshotArchive.ImportResult reimport = SnapshotArchive.importArchive(
                fresh, chainArchive, CompressionSettings.DEFAULT, Optional.of("minecraft:overworld"));
        assertTrue(reimport.importedIds().isEmpty());
        assertEquals(List.of(baseId, inc1Id), reimport.skippedIds());

        Path standaloneBaseArchive = dir.resolve("base2.zip");
        SnapshotArchive.exportChain(source, base2Id, standaloneBaseArchive);
        DimensionRepository populated = DimensionRepository.open(dir.resolve("populated"));
        SnapshotId existing = SnapshotId.random();
        populated.append(TestData.baseMeta(existing, 10, Optional.empty()), TestData.baseBody(), CompressionSettings.DEFAULT);
        SnapshotArchive.ImportResult base2Import = SnapshotArchive.importArchive(
                populated, standaloneBaseArchive, CompressionSettings.DEFAULT, Optional.of("minecraft:overworld"));
        assertEquals(List.of(base2Id), base2Import.importedIds());
        SnapshotMeta importedMeta = populated.find(base2Id).orElseThrow().meta();
        assertEquals(11L, importedMeta.sequence());
        assertEquals(SnapshotKind.BASE, importedMeta.kind());
        assertTrue(importedMeta.parentId().isEmpty());
    }

    @Test
    void rejectsWrongDimensionAndUnsafeOrCorruptArchives() throws IOException {
        DimensionRepository source = DimensionRepository.open(dir.resolve("source"));
        SnapshotId baseId = SnapshotId.random();
        source.append(new SnapshotMeta(baseId, 0, 1000L, SnapshotType.MANUAL_CHECKPOINT, SnapshotKind.BASE,
                        "minecraft:overworld", "Entire dimension", baseId, Optional.empty(), 0, 0, ""),
                TestData.baseBody(), CompressionSettings.DEFAULT);
        Path archive = dir.resolve("overworld.zip");
        SnapshotArchive.exportAll(source, archive);

        DimensionRepository nether = DimensionRepository.open(dir.resolve("nether"));
        assertThrows(IllegalArgumentException.class, () -> SnapshotArchive.importArchive(
                nether, archive, CompressionSettings.DEFAULT, Optional.of("minecraft:the_nether")));

        Path traversalZip = dir.resolve("evil.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(traversalZip), StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("../evil.txt"));
            zip.write("bad".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertThrows(CorruptSnapshotException.class, () -> SnapshotArchive.importArchive(
                nether, traversalZip, CompressionSettings.DEFAULT, Optional.empty()));
    }
}
