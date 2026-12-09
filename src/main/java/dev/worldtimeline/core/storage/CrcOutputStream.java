package dev.worldtimeline.core.storage;

import java.io.IOException;
import java.io.OutputStream;
import java.util.zip.CRC32C;

final class CrcOutputStream extends OutputStream {
    private final OutputStream delegate;
    private final CRC32C crc = new CRC32C();

    CrcOutputStream(OutputStream delegate) {
        this.delegate = delegate;
    }

    int value() {
        return (int) crc.getValue();
    }

    @Override
    public void write(int b) throws IOException {
        delegate.write(b);
        crc.update(b);
    }

    @Override
    public void write(byte[] b, int off, int len) throws IOException {
        delegate.write(b, off, len);
        crc.update(b, off, len);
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
