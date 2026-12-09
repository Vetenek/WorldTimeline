package dev.worldtimeline.core.model;

public enum SnapshotKind {
    BASE(0),
    INCREMENTAL(1);

    private final int code;

    SnapshotKind(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    public static SnapshotKind fromCode(int code) {
        for (SnapshotKind kind : values()) {
            if (kind.code == code) {
                return kind;
            }
        }
        throw new IllegalArgumentException("Unknown snapshot kind code: " + code);
    }
}
