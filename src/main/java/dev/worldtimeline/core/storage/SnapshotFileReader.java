package dev.worldtimeline.core.storage;

import static dev.worldtimeline.core.storage.SnapshotFileFormat.FIXED_HEADER_BYTES;
import static dev.worldtimeline.core.storage.SnapshotFileFormat.IO_BUFFER;
import static dev.worldtimeline.core.storage.SnapshotFileFormat.MAGIC;
import static dev.worldtimeline.core.storage.SnapshotFileFormat.MAX_META_BYTES;
import static dev.worldtimeline.core.storage.SnapshotFileFormat.MAX_RAW_BODY_BYTES;
import static dev.worldtimeline.core.storage.SnapshotFileFormat.META_CRC_BYTES;
import static dev.worldtimeline.core.storage.SnapshotFileFormat.TRAILER_BYTES;

import dev.worldtimeline.core.model.SnapshotBody;
import dev.worldtimeline.core.model.SnapshotMeta;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.zip.CRC32C;
import java.util.zip.ZipException;

public final class SnapshotFileReader {
    private static final long MINIMUM_FILE_SIZE = FIXED_HEADER_BYTES + META_CRC_BYTES + TRAILER_BYTES;

    private final SchemaRegistry registry;

    public SnapshotFileReader(SchemaRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    public SnapshotMeta readMeta(Path file) throws IOException {
        long size = Files.size(file);
        RawHeader header = readHeader(file, size);
        return decodeMeta(registry.forVersion(header.schemaVersion()), header);
    }

    public void verifyChecksum(Path file) throws IOException {
        long size = Files.size(file);
        RawHeader header = readHeader(file, size);
        registry.forVersion(header.schemaVersion());
        checkFileCrc(file, size);
    }

    public LoadedSnapshot read(Path file) throws IOException {
        long size = Files.size(file);
        RawHeader header = readHeader(file, size);
        SnapshotSchema schema = registry.forVersion(header.schemaVersion());
        CompressionCodec codec = CompressionCodecs.byId(header.codecId());
        checkFileCrc(file, size);
        SnapshotMeta meta = decodeMeta(schema, header);
        long rawLength = readRawLength(file, size);
        long bodyLength = size - header.bodyOffset() - TRAILER_BYTES;
        if (bodyLength < 0) {
            throw new CorruptSnapshotException("Snapshot body length is negative");
        }
        SnapshotBody body = decodeBody(file, schema, codec, header.bodyOffset(), bodyLength, rawLength);
        try {
            SnapshotValidator.requireConsistent(meta, body);
        } catch (IllegalArgumentException e) {
            throw new CorruptSnapshotException(e.getMessage(), e);
        }
        return new LoadedSnapshot(meta, body, size);
    }

    private static SnapshotBody decodeBody(Path file, SnapshotSchema schema, CompressionCodec codec, long bodyOffset,
                                           long bodyLength, long rawLength) throws IOException {
        try (InputStream fileIn = Files.newInputStream(file)) {
            fileIn.skipNBytes(bodyOffset);
            InputStream compressed = new BoundedInputStream(new BufferedInputStream(fileIn, IO_BUFFER), bodyLength);
            BoundedInputStream plain = new BoundedInputStream(codec.decompress(compressed), rawLength);
            try (DataInputStream data = new DataInputStream(new BufferedInputStream(plain, IO_BUFFER))) {
                SnapshotBody body = schema.decodeBody(data);
                if (data.read() != -1 || !plain.drained()) {
                    throw new CorruptSnapshotException("Snapshot body length does not match its declared size");
                }
                return body;
            }
        } catch (EOFException | ZipException e) {
            throw new CorruptSnapshotException("Snapshot body is truncated or damaged", e);
        }
    }

    private static SnapshotMeta decodeMeta(SnapshotSchema schema, RawHeader header) throws IOException {
        return schema.decodeMeta(header.metaBytes());
    }

    private static RawHeader readHeader(Path file, long size) throws IOException {
        if (size < MINIMUM_FILE_SIZE) {
            throw new CorruptSnapshotException("Snapshot file is too small: " + size + " bytes");
        }
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 8192))) {
            if (in.readInt() != MAGIC) {
                throw new CorruptSnapshotException("Not a WorldTimeline snapshot file");
            }
            int version = in.readUnsignedShort();
            int codecId = in.readUnsignedByte();
            int flags = in.readUnsignedByte();
            if (flags != 0) {
                throw new UnsupportedFormatException("Unsupported snapshot flags " + flags);
            }
            long metaLength = in.readInt() & 0xFFFFFFFFL;
            long bodyOffset = FIXED_HEADER_BYTES + metaLength + META_CRC_BYTES;
            if (metaLength > MAX_META_BYTES || bodyOffset + TRAILER_BYTES > size) {
                throw new CorruptSnapshotException("Invalid metadata length " + metaLength);
            }
            byte[] metaBytes = new byte[(int) metaLength];
            in.readFully(metaBytes);
            if (in.readInt() != Checksums.crc32c(metaBytes)) {
                throw new CorruptSnapshotException("Snapshot metadata checksum mismatch");
            }
            return new RawHeader(version, codecId, metaBytes, bodyOffset);
        } catch (EOFException e) {
            throw new CorruptSnapshotException("Snapshot header is truncated", e);
        }
    }

    private static void checkFileCrc(Path file, long size) throws IOException {
        CRC32C crc = new CRC32C();
        byte[] buffer = new byte[IO_BUFFER];
        long remaining = size - 4;
        try (InputStream in = Files.newInputStream(file)) {
            while (remaining > 0) {
                int read = in.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (read < 0) {
                    throw new CorruptSnapshotException("Snapshot file is truncated");
                }
                crc.update(buffer, 0, read);
                remaining -= read;
            }
            int stored = new DataInputStream(in).readInt();
            if ((int) crc.getValue() != stored) {
                throw new CorruptSnapshotException("Snapshot checksum mismatch");
            }
        } catch (EOFException e) {
            throw new CorruptSnapshotException("Snapshot file is truncated", e);
        }
    }

    private static long readRawLength(Path file, long size) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(TRAILER_BYTES);
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            long position = size - TRAILER_BYTES;
            while (buffer.hasRemaining()) {
                int read = channel.read(buffer, position);
                if (read < 0) {
                    throw new CorruptSnapshotException("Snapshot trailer is truncated");
                }
                position += read;
            }
        }
        buffer.flip();
        long rawLength = buffer.getLong();
        if (rawLength < 0 || rawLength > MAX_RAW_BODY_BYTES) {
            throw new CorruptSnapshotException("Invalid body length " + rawLength);
        }
        return rawLength;
    }

    private record RawHeader(int schemaVersion, int codecId, byte[] metaBytes, long bodyOffset) {
    }
}
