package dev.worldtimeline.core.storage;

import dev.worldtimeline.core.model.SnapshotBody;
import dev.worldtimeline.core.model.SnapshotMeta;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

public interface SnapshotSchema {
    int version();

    byte[] encodeMeta(SnapshotMeta meta) throws IOException;

    SnapshotMeta decodeMeta(byte[] data) throws IOException;

    void encodeBody(SnapshotBody body, DataOutput out) throws IOException;

    SnapshotBody decodeBody(DataInput in) throws IOException;
}
