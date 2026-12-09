package dev.worldtimeline.core.storage;

import java.io.IOException;
import java.io.OutputStream;

final class CountingOutputStream extends OutputStream {
    private final OutputStream delegate;
    private long count;

    CountingOutputStream(OutputStream delegate) {
        this.delegate = delegate;
    }

    long count() {
        return count;
    }

    @Override
    public void write(int b) throws IOException {
        delegate.write(b);
        count++;
    }

    @Override
    public void write(byte[] b, int off, int len) throws IOException {
        delegate.write(b, off, len);
        count += len;
    }

    @Override
    public void flush() throws IOException {
        delegate.flush();
    }

    @Override
    public void close() throws IOException {
        delegate.close();
    }
}
