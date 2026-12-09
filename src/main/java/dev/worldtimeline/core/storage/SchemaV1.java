package dev.worldtimeline.core.storage;

import dev.worldtimeline.core.model.SnapshotBody;
import dev.worldtimeline.core.model.SnapshotMeta;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

final class SchemaV1 implements SnapshotSchema {
    static final int VERSION = 1;

    private final MetaCodecV1 metaCodec = new MetaCodecV1();
    private final BodyCodecV1 bodyCodec = new BodyCodecV1();

    @Override
    public int version() {
        return VERSION;
    }

    @Override
    public byte[] encodeMeta(SnapshotMeta meta) throws IOException {
        return metaCodec.encode(meta);
    }

    @Override
    public SnapshotMeta decodeMeta(byte[] data) throws IOException {
        return metaCodec.decode(data);
    }

    @Override
    public void encodeBody(SnapshotBody body, DataOutput out) throws IOException {
        bodyCodec.encode(body, out);
    }

    @Override
    public SnapshotBody decodeBody(DataInput in) throws IOException {
        try {
            return bodyCodec.decode(in);
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new CorruptSnapshotException("Invalid snapshot body: " + e.getMessage(), e);
        }
    }
}
