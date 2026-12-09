package dev.worldtimeline.core.storage;

import static dev.worldtimeline.core.storage.SnapshotFileFormat.IO_BUFFER;
import static dev.worldtimeline.core.storage.SnapshotFileFormat.MAGIC;

import dev.worldtimeline.core.model.SnapshotBody;
import dev.worldtimeline.core.model.SnapshotMeta;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.Objects;

public final class SnapshotFileWriter {
    private final SchemaRegistry registry;

    public SnapshotFileWriter(SchemaRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    public void write(Path target, SnapshotMeta meta, SnapshotBody body, CompressionSettings settings)
            throws IOException {
        SnapshotValidator.requireConsistent(meta, body);
        CompressionCodec codec = settings.codec();
        AtomicFileWriter.write(target, out -> writeContents(out, meta, body, codec, settings.level()));
    }

    private void writeContents(OutputStream raw, SnapshotMeta meta, SnapshotBody body, CompressionCodec codec,
                               int level) throws IOException {
        SnapshotSchema schema = registry.current();
        byte[] metaBytes = schema.encodeMeta(meta);
        if (metaBytes.length > SnapshotFileFormat.MAX_META_BYTES) {
            throw new IOException("Snapshot metadata too large: " + metaBytes.length);
        }
        CrcOutputStream checked = new CrcOutputStream(raw);
        DataOutputStream framing = new DataOutputStream(checked);
        framing.writeInt(MAGIC);
        framing.writeShort(schema.version());
        framing.writeByte(codec.id());
        framing.writeByte(0);
        framing.writeInt(metaBytes.length);
        framing.write(metaBytes);
        framing.writeInt(Checksums.crc32c(metaBytes));

        OutputStream compressed = codec.compress(new NonClosingOutputStream(checked), level);
        CountingOutputStream counting = new CountingOutputStream(compressed);
        try (DataOutputStream data = new DataOutputStream(new BufferedOutputStream(counting, IO_BUFFER))) {
            schema.encodeBody(body, data);
        }
        framing.writeLong(counting.count());
        new DataOutputStream(raw).writeInt(checked.value());
    }
}
