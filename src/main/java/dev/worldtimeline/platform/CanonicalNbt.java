package dev.worldtimeline.platform;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.AbstractNbtNumber;
import net.minecraft.nbt.NbtByteArray;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIntArray;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtLongArray;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.nbt.NbtString;

public final class CanonicalNbt {
    private CanonicalNbt() {
    }

    public static byte[] encode(NbtCompound compound) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(256);
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeByte(NbtElement.COMPOUND_TYPE);
            out.writeUTF("");
            writePayload(out, compound);
        }
        return buffer.toByteArray();
    }

    public static NbtCompound decode(byte[] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            return NbtIo.readCompound(in, NbtSizeTracker.of(64L * 1024 * 1024));
        }
    }

    private static void writePayload(DataOutput out, NbtElement element) throws IOException {
        switch (element.getType()) {
            case NbtElement.BYTE_TYPE -> out.writeByte(((AbstractNbtNumber) element).byteValue());
            case NbtElement.SHORT_TYPE -> out.writeShort(((AbstractNbtNumber) element).shortValue());
            case NbtElement.INT_TYPE -> out.writeInt(((AbstractNbtNumber) element).intValue());
            case NbtElement.LONG_TYPE -> out.writeLong(((AbstractNbtNumber) element).longValue());
            case NbtElement.FLOAT_TYPE -> out.writeFloat(((AbstractNbtNumber) element).floatValue());
            case NbtElement.DOUBLE_TYPE -> out.writeDouble(((AbstractNbtNumber) element).doubleValue());
            case NbtElement.STRING_TYPE -> out.writeUTF(((NbtString) element).asString());
            case NbtElement.BYTE_ARRAY_TYPE -> {
                byte[] values = ((NbtByteArray) element).getByteArray();
                out.writeInt(values.length);
                out.write(values);
            }
            case NbtElement.INT_ARRAY_TYPE -> {
                int[] values = ((NbtIntArray) element).getIntArray();
                out.writeInt(values.length);
                for (int value : values) {
                    out.writeInt(value);
                }
            }
            case NbtElement.LONG_ARRAY_TYPE -> {
                long[] values = ((NbtLongArray) element).getLongArray();
                out.writeInt(values.length);
                for (long value : values) {
                    out.writeLong(value);
                }
            }
            case NbtElement.LIST_TYPE -> writeList(out, (NbtList) element);
            case NbtElement.COMPOUND_TYPE -> writeCompound(out, (NbtCompound) element);
            default -> throw new IOException("Unsupported NBT tag type " + element.getType());
        }
    }

    private static void writeList(DataOutput out, NbtList list) throws IOException {
        byte elementType = list.isEmpty() ? 0 : list.get(0).getType();
        out.writeByte(elementType);
        out.writeInt(list.size());
        for (int i = 0; i < list.size(); i++) {
            writePayload(out, list.get(i));
        }
    }

    private static void writeCompound(DataOutput out, NbtCompound compound) throws IOException {
        List<String> keys = new ArrayList<>(compound.getKeys());
        Collections.sort(keys);
        for (String key : keys) {
            NbtElement child = compound.get(key);
            out.writeByte(child.getType());
            out.writeUTF(key);
            writePayload(out, child);
        }
        out.writeByte(NbtElement.END_TYPE);
    }
}
