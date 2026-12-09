package dev.worldtimeline.core.track;

import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.model.SnapshotMeta;
import dev.worldtimeline.core.model.SnapshotType;
import dev.worldtimeline.core.storage.DimensionRepository;
import dev.worldtimeline.core.storage.SnapshotRecord;
import java.util.List;
import java.util.Optional;

final class ChainCursor {
    private final DimensionRepository repository;
    private Optional<SnapshotId> last = Optional.empty();
    private Optional<SnapshotId> base = Optional.empty();
    private int increments;
    private long nextSequence;
    private boolean baseRequired = true;

    ChainCursor(DimensionRepository repository) {
        this.repository = repository;
        resync();
    }

    boolean baseRequired() {
        return baseRequired || base.isEmpty();
    }

    void requireBase() {
        baseRequired = true;
    }

    int incrementsSinceBase() {
        return increments;
    }

    void invalidate() {
        resync();
        baseRequired = true;
    }

    SnapshotMeta nextBase(SnapshotType type, String dimension, String areaSummary, long createdAt, String description) {
        if (last.isPresent() && repository.find(last.get()).isEmpty()) {
            resync();
        }
        SnapshotId id = SnapshotId.random();
        SnapshotMeta meta = new SnapshotMeta(id, nextSequence++, createdAt, type, SnapshotKind.BASE, dimension,
                areaSummary, id, last, 0, 0, description);
        last = Optional.of(id);
        base = Optional.of(id);
        increments = 0;
        baseRequired = false;
        return meta;
    }

    Optional<SnapshotId> activeBase() {
        return base;
    }

    Optional<SnapshotId> activeHead() {
        return last;
    }

    SnapshotMeta nextIncrement(SnapshotType type, String dimension, String areaSummary, long createdAt,
            String description, long changedBlocks, long modifiedBlockEntities) {
        if (baseRequired() || last.isEmpty()) {
            throw new IllegalStateException("No base snapshot available for an incremental snapshot");
        }
        SnapshotId id = SnapshotId.random();
        SnapshotMeta meta = new SnapshotMeta(id, nextSequence++, createdAt, type, SnapshotKind.INCREMENTAL, dimension,
                areaSummary, base.orElseThrow(), last, changedBlocks, modifiedBlockEntities, description);
        last = Optional.of(id);
        increments++;
        return meta;
    }

    void resync() {
        List<SnapshotRecord> records = repository.list();
        nextSequence = Math.max(nextSequence, repository.nextSequence());
        if (records.isEmpty()) {
            last = Optional.empty();
            base = Optional.empty();
            increments = 0;
            return;
        }
        SnapshotMeta newest = records.get(records.size() - 1).meta();
        last = Optional.of(newest.id());
        base = Optional.of(newest.kind() == SnapshotKind.BASE ? newest.id() : newest.baseId());
        int count = 0;
        for (SnapshotRecord record : records) {
            SnapshotMeta meta = record.meta();
            if (meta.kind() == SnapshotKind.INCREMENTAL && meta.baseId().equals(base.get())) {
                count++;
            }
        }
        increments = count;
    }
}
