package dev.worldtimeline.core.storage;

import java.io.InputStream;
import java.io.OutputStream;

public final class StoredCodec implements CompressionCodec {
    public static final int ID = 0;

    @Override
    public int id() {
        return ID;
    }

    @Override
    public OutputStream compress(OutputStream out, int level) {
        return out;
    }

    @Override
    public InputStream decompress(InputStream in) {
        return in;
    }
}
