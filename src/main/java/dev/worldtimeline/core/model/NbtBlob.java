package dev.worldtimeline.core.model;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

public final class NbtBlob {
    public static final int MAX_BYTES = 16 * 1024 * 1024;
    public static final NbtBlob ABSENT = new NbtBlob(new byte[0]);

    private final byte[] bytes;

    private NbtBlob(byte[] bytes) {
        this.bytes = bytes;
    }

    public static NbtBlob of(byte[] source) {
        if (source.length == 0) {
            return ABSENT;
        }
        if (source.length > MAX_BYTES) {
            throw new IllegalArgumentException("Block entity data too large: " + source.length);
        }
        return new NbtBlob(source.clone());
    }

    public boolean isAbsent() {
        return bytes.length == 0;
    }

    public int length() {
        return bytes.length;
    }

    public byte[] toByteArray() {
        return bytes.clone();
    }

    public void writeTo(OutputStream out) throws IOException {
        out.write(bytes);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof NbtBlob blob && Arrays.equals(bytes, blob.bytes);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(bytes);
    }

    @Override
    public String toString() {
        return isAbsent() ? "NbtBlob[absent]" : "NbtBlob[" + bytes.length + " bytes]";
    }
}
