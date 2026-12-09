package dev.worldtimeline.core.storage;

import java.io.IOException;
import java.io.InputStream;

final class BoundedInputStream extends InputStream {
    private final InputStream delegate;
    private final long limit;
    private long count;

    BoundedInputStream(InputStream delegate, long limit) {
        this.delegate = delegate;
        this.limit = limit;
    }

    long count() {
        return count;
    }

    boolean drained() throws IOException {
        return count == limit && delegate.read() == -1;
    }

    @Override
    public int read() throws IOException {
        if (count >= limit) {
            return -1;
        }
        int value = delegate.read();
        if (value >= 0) {
            count++;
        }
        return value;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        if (len == 0) {
            return 0;
        }
        if (count >= limit) {
            return -1;
        }
        int read = delegate.read(b, off, (int) Math.min(len, limit - count));
        if (read > 0) {
            count += read;
        }
        return read;
    }

    @Override
    public void close() throws IOException {
        delegate.close();
    }
}
