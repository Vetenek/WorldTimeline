package dev.worldtimeline.core.storage;

final class SnapshotFileFormat {
    static final int MAGIC = 0x57544C53;
    static final int FIXED_HEADER_BYTES = 12;
    static final int META_CRC_BYTES = 4;
    static final int TRAILER_BYTES = 12;
    static final int MAX_META_BYTES = 64 * 1024;
    static final long MAX_RAW_BODY_BYTES = 1L << 32;
    static final int IO_BUFFER = 64 * 1024;

    private SnapshotFileFormat() {
    }
}
