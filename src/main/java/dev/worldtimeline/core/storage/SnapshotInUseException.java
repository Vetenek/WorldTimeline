package dev.worldtimeline.core.storage;

import dev.worldtimeline.core.model.SnapshotId;
import java.io.IOException;
import java.util.Set;

public class SnapshotInUseException extends IOException {
    private static final long serialVersionUID = 1L;

    private final transient Set<SnapshotId> dependents;

    public SnapshotInUseException(SnapshotId id, Set<SnapshotId> dependents) {
        super("Snapshot " + id + " is required by " + dependents.size() + " other snapshot(s)");
        this.dependents = Set.copyOf(dependents);
    }

    public Set<SnapshotId> dependents() {
        return dependents;
    }
}
