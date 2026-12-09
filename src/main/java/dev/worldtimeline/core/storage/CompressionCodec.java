package dev.worldtimeline.core.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public interface CompressionCodec {
    int id();

    OutputStream compress(OutputStream out, int level) throws IOException;

    InputStream decompress(InputStream in) throws IOException;
}
