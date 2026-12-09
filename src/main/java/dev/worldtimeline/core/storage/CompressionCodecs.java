package dev.worldtimeline.core.storage;

public final class CompressionCodecs {
    private static final StoredCodec STORED = new StoredCodec();
    private static final DeflateCodec DEFLATE = new DeflateCodec();

    private CompressionCodecs() {
    }

    public static CompressionCodec byId(int id) throws UnsupportedFormatException {
        return switch (id) {
            case StoredCodec.ID -> STORED;
            case DeflateCodec.ID -> DEFLATE;
            default -> throw new UnsupportedFormatException("Unsupported compression codec id " + id);
        };
    }
}
