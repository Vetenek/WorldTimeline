package dev.worldtimeline.core.model;

public enum SnapshotType {
    AUTO_SNAPSHOT(0),
    MANUAL_CHECKPOINT(1),
    PRE_RESTORE_BACKUP(2),
    RESTORATION_CHECKPOINT(3);

    private final int code;

    SnapshotType(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    public static SnapshotType fromCode(int code) {
        for (SnapshotType type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown snapshot type code: " + code);
    }
}
