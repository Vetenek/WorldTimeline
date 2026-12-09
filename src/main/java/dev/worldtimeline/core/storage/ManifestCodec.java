package dev.worldtimeline.core.storage;

import static dev.worldtimeline.core.storage.BinaryIo.readBoundedCount;
import static dev.worldtimeline.core.storage.BinaryIo.readString;
import static dev.worldtimeline.core.storage.BinaryIo.writeString;
import static dev.worldtimeline.core.storage.BinaryIo.writeVarInt;

import dev.worldtimeline.core.model.SnapshotMeta;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.zip.CRC32C;

final class ManifestCodec {
    static final int MAGIC = 0x57544C4D;
    static final int FORMAT_VERSION = 1;

    private static final int MAX_RECORDS = 1 << 22;
    private static final int MAX_FILE_NAME_BYTES = 512;

    private ManifestCodec() {
    }

    static byte[] encode(Collection<SnapshotRecord> records, SchemaRegistry registry) throws IOException {
        SnapshotSchema schema = registry.current();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(1024);
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(MAGIC);
        out.writeShort(FORMAT_VERSION);
        writeVarInt(out, records.size());
        for (SnapshotRecord record : records) {
            byte[] metaBytes = schema.encodeMeta(record.meta());
            out.writeShort(schema.version());
            writeString(out, record.fileName());
            out.writeLong(record.sizeBytes());
            out.writeInt(metaBytes.length);
            out.write(metaBytes);
        }
        out.flush();
        byte[] body = bytes.toByteArray();
        CRC32C crc = new CRC32C();
        crc.update(body, 0, body.length);
        out.writeInt((int) crc.getValue());
        out.flush();
        return bytes.toByteArray();
    }

    static List<SnapshotRecord> decode(byte[] data, SchemaRegistry registry) throws IOException {
        if (data.length < 10) {
            throw new CorruptSnapshotException("Manifest is too small");
        }
        CRC32C crc = new CRC32C();
        crc.update(data, 0, data.length - 4);
        int stored = new DataInputStream(new ByteArrayInputStream(data, data.length - 4, 4)).readInt();
        if ((int) crc.getValue() != stored) {
            throw new CorruptSnapshotException("Manifest checksum mismatch");
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data, 0, data.length - 4))) {
            if (in.readInt() != MAGIC) {
                throw new CorruptSnapshotException("Not a WorldTimeline manifest");
            }
            int version = in.readUnsignedShort();
            if (version != FORMAT_VERSION) {
                throw new UnsupportedFormatException("Unsupported manifest version " + version);
            }
            int count = readBoundedCount(in, MAX_RECORDS, "Manifest record count");
            List<SnapshotRecord> records = new ArrayList<>(Math.min(count, 1024));
            for (int i = 0; i < count; i++) {
                int schemaVersion = in.readUnsignedShort();
                String fileName = readString(in, MAX_FILE_NAME_BYTES);
                long size = in.readLong();
                int metaLength = in.readInt();
                if (metaLength < 0 || metaLength > SnapshotFileFormat.MAX_META_BYTES) {
                    throw new CorruptSnapshotException("Invalid manifest metadata length " + metaLength);
                }
                byte[] metaBytes = new byte[metaLength];
                in.readFully(metaBytes);
                SnapshotMeta meta = registry.forVersion(schemaVersion).decodeMeta(metaBytes);
                records.add(new SnapshotRecord(meta, size, fileName));
            }
            if (in.available() != 0) {
                throw new CorruptSnapshotException("Trailing bytes in manifest");
            }
            return records;
        } catch (EOFException | IllegalArgumentException e) {
            throw new CorruptSnapshotException("Manifest is damaged: " + e.getMessage(), e);
        }
    }
}
