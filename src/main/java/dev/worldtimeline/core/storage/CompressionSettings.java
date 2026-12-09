package dev.worldtimeline.core.storage;

public record CompressionSettings(int codecId, int level) {
    public static final CompressionSettings DEFAULT = new CompressionSettings(DeflateCodec.ID, 6);
    public static final CompressionSettings NONE = new CompressionSettings(StoredCodec.ID, DeflateCodec.MIN_LEVEL);

    public CompressionSettings {
        if (level < DeflateCodec.MIN_LEVEL || level > DeflateCodec.MAX_LEVEL) {
            throw new IllegalArgumentException("Compression level out of range: " + level);
        }
    }

    public CompressionCodec codec() throws UnsupportedFormatException {
        return CompressionCodecs.byId(codecId);
    }
}
