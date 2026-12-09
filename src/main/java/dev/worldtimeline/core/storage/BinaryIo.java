package dev.worldtimeline.core.storage;

import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.PackedPos;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

final class BinaryIo {
    private BinaryIo() {
    }

    static void writeVarInt(DataOutput out, int value) throws IOException {
        int remaining = value;
        while ((remaining & ~0x7F) != 0) {
            out.writeByte((remaining & 0x7F) | 0x80);
            remaining >>>= 7;
        }
        out.writeByte(remaining);
    }

    static int readVarInt(DataInput in) throws IOException {
        int result = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            int b = in.readUnsignedByte();
            result |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return result;
            }
        }
        throw new CorruptSnapshotException("Variable-length integer is too long");
    }

    static void writeZigZag(DataOutput out, int value) throws IOException {
        writeVarInt(out, (value << 1) ^ (value >> 31));
    }

    static int readZigZag(DataInput in) throws IOException {
        int raw = readVarInt(in);
        return (raw >>> 1) ^ -(raw & 1);
    }

    static int readBoundedCount(DataInput in, int max, String what) throws IOException {
        int value = readVarInt(in);
        if (value < 0 || value > max) {
            throw new CorruptSnapshotException(what + " out of range: " + value);
        }
        return value;
    }

    static void writeString(DataOutput out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, bytes.length);
        out.write(bytes);
    }

    static String readString(DataInput in, int maxBytes) throws IOException {
        int length = readBoundedCount(in, maxBytes, "String length");
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    static void writeUuid(DataOutput out, UUID value) throws IOException {
        out.writeLong(value.getMostSignificantBits());
        out.writeLong(value.getLeastSignificantBits());
    }

    static UUID readUuid(DataInput in) throws IOException {
        long most = in.readLong();
        long least = in.readLong();
        return new UUID(most, least);
    }

    static void writeNbt(DataOutput out, NbtBlob blob) throws IOException {
        writeVarInt(out, blob.length());
        out.write(blob.toByteArray());
    }

    static NbtBlob readNbt(DataInput in) throws IOException {
        int length = readBoundedCount(in, NbtBlob.MAX_BYTES, "Block entity length");
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return NbtBlob.of(bytes);
    }

    static void writeLocalPos(DataOutput out, long packed) throws IOException {
        out.writeByte(((PackedPos.x(packed) & 15) << 4) | (PackedPos.z(packed) & 15));
        writeZigZag(out, PackedPos.y(packed));
    }

    static long readLocalPos(DataInput in, ChunkKey key) throws IOException {
        int xz = in.readUnsignedByte();
        int y = readZigZag(in);
        if (y < PackedPos.MIN_Y || y > PackedPos.MAX_Y) {
            throw new CorruptSnapshotException("Block Y out of range: " + y);
        }
        return PackedPos.pack(key.minBlockX() + (xz >> 4), y, key.minBlockZ() + (xz & 15));
    }
}
