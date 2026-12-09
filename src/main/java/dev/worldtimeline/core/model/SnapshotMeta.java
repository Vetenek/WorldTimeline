package dev.worldtimeline.core.model;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public record SnapshotMeta(
        SnapshotId id,
        long sequence,
        long createdAtEpochMillis,
        SnapshotType type,
        SnapshotKind kind,
        String dimension,
        String areaSummary,
        SnapshotId baseId,
        Optional<SnapshotId> parentId,
        long changedBlocks,
        long modifiedBlockEntities,
        String description) {

    public static final int MAX_DIMENSION_LENGTH = 128;
    public static final int MAX_AREA_SUMMARY_LENGTH = 256;
    public static final int MAX_DESCRIPTION_LENGTH = 512;

    public SnapshotMeta {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(areaSummary, "areaSummary");
        Objects.requireNonNull(baseId, "baseId");
        Objects.requireNonNull(parentId, "parentId");
        Objects.requireNonNull(description, "description");
        if (sequence < 0 || changedBlocks < 0 || modifiedBlockEntities < 0) {
            throw new IllegalArgumentException("Negative counter in snapshot metadata");
        }
        if (!Identifiers.isValid(dimension) || dimension.length() > MAX_DIMENSION_LENGTH) {
            throw new IllegalArgumentException("Invalid dimension id: " + dimension);
        }
        if (areaSummary.length() > MAX_AREA_SUMMARY_LENGTH) {
            throw new IllegalArgumentException("Area summary too long");
        }
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("Description too long");
        }
        if (parentId.isPresent() && parentId.get().equals(id)) {
            throw new IllegalArgumentException("Snapshot cannot be its own parent");
        }
        if (kind == SnapshotKind.BASE && !baseId.equals(id)) {
            throw new IllegalArgumentException("Base snapshot must reference itself as base");
        }
        if (kind == SnapshotKind.INCREMENTAL) {
            if (baseId.equals(id)) {
                throw new IllegalArgumentException("Incremental snapshot cannot be its own base");
            }
            if (parentId.isEmpty()) {
                throw new IllegalArgumentException("Incremental snapshot requires a parent");
            }
        }
    }

    public Set<SnapshotId> requiredIds() {
        Set<SnapshotId> required = new LinkedHashSet<>();
        if (kind == SnapshotKind.INCREMENTAL) {
            parentId.ifPresent(required::add);
            required.add(baseId);
        }
        return required;
    }

    public SnapshotMeta withDescription(String newDescription) {
        return new SnapshotMeta(id, sequence, createdAtEpochMillis, type, kind, dimension, areaSummary, baseId,
                parentId, changedBlocks, modifiedBlockEntities, newDescription);
    }
}
