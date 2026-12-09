package dev.worldtimeline.core.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

public final class DeflateCodec implements CompressionCodec {
    public static final int ID = 1;
    public static final int MIN_LEVEL = 1;
    public static final int MAX_LEVEL = 9;

    private static final int BUFFER_SIZE = 64 * 1024;

    @Override
    public int id() {
        return ID;
    }

    @Override
    public OutputStream compress(OutputStream out, int level) {
        if (level < MIN_LEVEL || level > MAX_LEVEL) {
            throw new IllegalArgumentException("Compression level out of range: " + level);
        }
        Deflater deflater = new Deflater(level);
        return new DeflaterOutputStream(out, deflater, BUFFER_SIZE) {
            @Override
            public void close() throws IOException {
                try {
                    super.close();
                } finally {
                    deflater.end();
                }
            }
        };
    }

    @Override
    public InputStream decompress(InputStream in) {
        Inflater inflater = new Inflater();
        return new InflaterInputStream(in, inflater, BUFFER_SIZE) {
            @Override
            public void close() throws IOException {
                try {
                    super.close();
                } finally {
                    inflater.end();
                }
            }
        };
    }
}
