package dev.worldtimeline.core.storage;

public record RetentionPolicy(long maxStorageBytes, int maxSnapshots, long maxAgeMillis) {
    public static final RetentionPolicy UNLIMITED = new RetentionPolicy(0L, 0, 0L);
    public static final RetentionPolicy DEFAULT = new RetentionPolicy(2L * 1024 * 1024 * 1024, 200, 30L * 24 * 60 * 60 * 1000L);

    public RetentionPolicy {
        if (maxStorageBytes < 0 || maxSnapshots < 0 || maxAgeMillis < 0) {
            throw new IllegalArgumentException("Retention limits must be non-negative");
        }
    }

    public boolean isUnlimited() {
        return maxStorageBytes == 0 && maxSnapshots == 0 && maxAgeMillis == 0;
    }

    public RetentionPolicy withMaxStorageBytes(long value) {
        return new RetentionPolicy(value, maxSnapshots, maxAgeMillis);
    }

    public RetentionPolicy withMaxSnapshots(int value) {
        return new RetentionPolicy(maxStorageBytes, value, maxAgeMillis);
    }

    public RetentionPolicy withMaxAgeMillis(long value) {
        return new RetentionPolicy(maxStorageBytes, maxSnapshots, value);
    }
}
