package dev.worldtimeline.core.storage;

import static dev.worldtimeline.core.storage.BinaryIo.readString;
import static dev.worldtimeline.core.storage.BinaryIo.readUuid;
import static dev.worldtimeline.core.storage.BinaryIo.writeString;
import static dev.worldtimeline.core.storage.BinaryIo.writeUuid;

import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.model.SnapshotMeta;
import dev.worldtimeline.core.model.SnapshotType;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Optional;

final class MetaCodecV1 {
    private static final int UTF8_FACTOR = 4;

    byte[] encode(SnapshotMeta meta) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(256);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            writeUuid(out, meta.id().value());
            out.writeLong(meta.sequence());
            out.writeLong(meta.createdAtEpochMillis());
            out.writeByte(meta.type().code());
            out.writeByte(meta.kind().code());
            writeString(out, meta.dimension());
            writeString(out, meta.areaSummary());
            writeUuid(out, meta.baseId().value());
            out.writeByte(meta.parentId().isPresent() ? 1 : 0);
            if (meta.parentId().isPresent()) {
                writeUuid(out, meta.parentId().get().value());
            }
            out.writeLong(meta.changedBlocks());
            out.writeLong(meta.modifiedBlockEntities());
            writeString(out, meta.description());
        }
        return bytes.toByteArray();
    }

    SnapshotMeta decode(byte[] data) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            SnapshotId id = new SnapshotId(readUuid(in));
            long sequence = in.readLong();
            long createdAt = in.readLong();
            SnapshotType type = SnapshotType.fromCode(in.readUnsignedByte());
            SnapshotKind kind = SnapshotKind.fromCode(in.readUnsignedByte());
            String dimension = readString(in, SnapshotMeta.MAX_DIMENSION_LENGTH * UTF8_FACTOR);
            String area = readString(in, SnapshotMeta.MAX_AREA_SUMMARY_LENGTH * UTF8_FACTOR);
            SnapshotId base = new SnapshotId(readUuid(in));
            int parentFlag = in.readUnsignedByte();
            if (parentFlag > 1) {
                throw new CorruptSnapshotException("Invalid parent flag " + parentFlag);
            }
            Optional<SnapshotId> parent = parentFlag == 1 ? Optional.of(new SnapshotId(readUuid(in))) : Optional.empty();
            long changedBlocks = in.readLong();
            long modifiedBlockEntities = in.readLong();
            String description = readString(in, SnapshotMeta.MAX_DESCRIPTION_LENGTH * UTF8_FACTOR);
            if (in.available() != 0) {
                throw new CorruptSnapshotException("Trailing bytes in snapshot metadata");
            }
            return new SnapshotMeta(id, sequence, createdAt, type, kind, dimension, area, base, parent,
                    changedBlocks, modifiedBlockEntities, description);
        } catch (IllegalArgumentException e) {
            throw new CorruptSnapshotException("Invalid snapshot metadata: " + e.getMessage(), e);
        }
    }
}
