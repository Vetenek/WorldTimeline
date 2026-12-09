package dev.worldtimeline.core.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.worldtimeline.core.model.BaseBody;
import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotMeta;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SnapshotFileTest {
    private final SchemaRegistry registry = SchemaRegistry.standard();
    private final SnapshotFileWriter writer = new SnapshotFileWriter(registry);
    private final SnapshotFileReader reader = new SnapshotFileReader(registry);

    @TempDir
    Path dir;

    @Test
    void baseSnapshotRoundTripsWithEveryCodec() throws IOException {
        BaseBody body = TestData.baseBody();
        SnapshotMeta meta = TestData.baseMeta(SnapshotId.random(), 0, Optional.empty());
        for (CompressionSettings settings : List.of(CompressionSettings.DEFAULT, CompressionSettings.NONE,
                new CompressionSettings(DeflateCodec.ID, 1), new CompressionSettings(DeflateCodec.ID, 9))) {
            Path file = dir.resolve("base-" + settings.codecId() + "-" + settings.level() + ".wts");
            writer.write(file, meta, body, settings);
            LoadedSnapshot loaded = reader.read(file);
            assertEquals(meta, loaded.meta());
            assertEquals(body, loaded.body());
            assertEquals(Files.size(file), loaded.sizeBytes());
            assertEquals(meta, reader.readMeta(file));
            reader.verifyChecksum(file);
        }
    }

    @Test
    void incrementSnapshotRoundTrips() throws IOException {
        IncrementBody body = TestData.incrementBody();
        SnapshotId base = SnapshotId.random();
        SnapshotMeta meta = TestData.incrementMeta(SnapshotId.random(), 1, base, base, body);
        Path file = dir.resolve("inc.wts");
        writer.write(file, meta, body, CompressionSettings.DEFAULT);
        LoadedSnapshot loaded = reader.read(file);
        assertEquals(body, loaded.body());
        assertEquals(2, loaded.meta().changedBlocks());
        assertEquals(2, loaded.meta().modifiedBlockEntities());
    }

    @Test
    void compressionShrinksRepetitiveData() throws IOException {
        BaseBody body = TestData.baseBody();
        SnapshotMeta meta = TestData.baseMeta(SnapshotId.random(), 0, Optional.empty());
        Path stored = dir.resolve("stored.wts");
        Path deflated = dir.resolve("deflated.wts");
        writer.write(stored, meta, body, CompressionSettings.NONE);
        writer.write(deflated, meta, body, CompressionSettings.DEFAULT);
        assertTrue(Files.size(deflated) < Files.size(stored) / 2);
    }

    @Test
    void anyFlippedByteIsDetected() throws IOException {
        Path file = dir.resolve("base.wts");
        writer.write(file, TestData.baseMeta(SnapshotId.random(), 0, Optional.empty()), TestData.baseBody(), CompressionSettings.DEFAULT);
        byte[] original = Files.readAllBytes(file);
        int[] offsets = {0, 5, 13, 40, original.length / 2, original.length - 13, original.length - 1};
        for (int offset : offsets) {
            byte[] damaged = original.clone();
            damaged[offset] ^= 0x40;
            Path copy = dir.resolve("damaged-" + offset + ".wts");
            Files.write(copy, damaged);
            assertThrows(IOException.class, () -> reader.read(copy), "offset " + offset);
        }
    }

    @Test
    void checksumFailureIsReportedAsCorruption() throws IOException {
        Path file = dir.resolve("base.wts");
        writer.write(file, TestData.baseMeta(SnapshotId.random(), 0, Optional.empty()), TestData.baseBody(), CompressionSettings.DEFAULT);
        byte[] bytes = Files.readAllBytes(file);
        bytes[bytes.length / 2] ^= 0x01;
        Files.write(file, bytes);
        assertThrows(CorruptSnapshotException.class, () -> reader.read(file));
        assertThrows(CorruptSnapshotException.class, () -> reader.verifyChecksum(file));
    }

    @Test
    void truncatedFilesAreRejected() throws IOException {
        Path file = dir.resolve("base.wts");
        writer.write(file, TestData.baseMeta(SnapshotId.random(), 0, Optional.empty()), TestData.baseBody(), CompressionSettings.DEFAULT);
        byte[] bytes = Files.readAllBytes(file);
        for (int length : new int[]{0, 8, 30, bytes.length / 2, bytes.length - 1}) {
            Path cut = dir.resolve("cut-" + length + ".wts");
            Files.write(cut, java.util.Arrays.copyOf(bytes, length));
            assertThrows(CorruptSnapshotException.class, () -> reader.read(cut), "length " + length);
        }
    }

    @Test
    void newerSchemaVersionIsReportedAsUnsupported() throws IOException {
        Path file = dir.resolve("base.wts");
        writer.write(file, TestData.baseMeta(SnapshotId.random(), 0, Optional.empty()), TestData.baseBody(), CompressionSettings.DEFAULT);
        byte[] bytes = Files.readAllBytes(file);
        bytes[4] = 0;
        bytes[5] = 99;
        Files.write(file, bytes);
        assertThrows(UnsupportedFormatException.class, () -> reader.read(file));
        assertThrows(UnsupportedFormatException.class, () -> reader.readMeta(file));
    }

    @Test
    void foreignFilesAreRejected() throws IOException {
        Path file = dir.resolve("foreign.wts");
        Files.write(file, new byte[64]);
        assertThrows(CorruptSnapshotException.class, () -> reader.readMeta(file));
    }

    @Test
    void writerRejectsInconsistentMetadata() {
        IncrementBody body = TestData.incrementBody();
        SnapshotId base = SnapshotId.random();
        SnapshotMeta wrongCount = new SnapshotMeta(SnapshotId.random(), 1, 1L,
                dev.worldtimeline.core.model.SnapshotType.AUTO_SNAPSHOT, dev.worldtimeline.core.model.SnapshotKind.INCREMENTAL,
                "minecraft:overworld", "", base, Optional.of(base), 99, 0, "");
        assertThrows(IllegalArgumentException.class,
                () -> writer.write(dir.resolve("x.wts"), wrongCount, body, CompressionSettings.DEFAULT));
        SnapshotMeta baseMeta = TestData.baseMeta(SnapshotId.random(), 0, Optional.empty());
        assertThrows(IllegalArgumentException.class,
                () -> writer.write(dir.resolve("y.wts"), baseMeta, body, CompressionSettings.DEFAULT));
        assertTrue(dir.toFile().list().length == 0);
    }

    @Test
    void varIntsAndZigZagRoundTrip() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        int[] values = {0, 1, -1, 127, 128, -128, 65535, Integer.MAX_VALUE, Integer.MIN_VALUE};
        for (int value : values) {
            BinaryIo.writeVarInt(out, value);
            BinaryIo.writeZigZag(out, value);
        }
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        for (int value : values) {
            assertEquals(value, BinaryIo.readVarInt(in));
            assertEquals(value, BinaryIo.readZigZag(in));
        }
    }

    @Test
    void atomicWriterReplacesTargetAndCleansUpOnFailure() throws IOException {
        Path target = dir.resolve("data.bin");
        AtomicFileWriter.write(target, new byte[]{1, 2, 3});
        assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(target));
        AtomicFileWriter.write(target, new byte[]{4});
        assertArrayEquals(new byte[]{4}, Files.readAllBytes(target));
        assertThrows(IOException.class, () -> AtomicFileWriter.write(target, out -> {
            out.write(new byte[]{9, 9, 9});
            throw new IOException("simulated crash");
        }));
        assertArrayEquals(new byte[]{4}, Files.readAllBytes(target));
        try (var files = Files.list(dir)) {
            assertEquals(1, files.count());
        }
    }
}
