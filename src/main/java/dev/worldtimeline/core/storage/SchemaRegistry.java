package dev.worldtimeline.core.storage;

import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;

public final class SchemaRegistry {
    public static final int CURRENT_VERSION = SchemaV1.VERSION;
    public static final int MINIMUM_READABLE_VERSION = SchemaV1.VERSION;

    private final TreeMap<Integer, SnapshotSchema> schemas = new TreeMap<>();

    public SchemaRegistry(Collection<? extends SnapshotSchema> schemas) {
        if (schemas.isEmpty()) {
            throw new IllegalArgumentException("At least one schema is required");
        }
        for (SnapshotSchema schema : schemas) {
            if (this.schemas.put(schema.version(), schema) != null) {
                throw new IllegalArgumentException("Duplicate schema version " + schema.version());
            }
        }
    }

    public static SchemaRegistry standard() {
        return new SchemaRegistry(java.util.List.of(new SchemaV1()));
    }

    public SnapshotSchema current() {
        Map.Entry<Integer, SnapshotSchema> latest = schemas.lastEntry();
        return latest.getValue();
    }

    public SnapshotSchema forVersion(int version) throws UnsupportedFormatException {
        SnapshotSchema schema = schemas.get(version);
        if (schema == null) {
            throw new UnsupportedFormatException("Unsupported snapshot schema version " + version
                    + " (supported: " + schemas.firstKey() + " to " + schemas.lastKey() + ")");
        }
        return schema;
    }
}
