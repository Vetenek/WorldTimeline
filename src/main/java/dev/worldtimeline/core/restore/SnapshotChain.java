package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.model.BaseBody;
import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.SnapshotBody;
import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.storage.CorruptSnapshotException;
import dev.worldtimeline.core.storage.DimensionRepository;
import dev.worldtimeline.core.storage.LoadedSnapshot;
import dev.worldtimeline.core.storage.SnapshotRecord;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;

public final class SnapshotChain {
    private SnapshotChain() {
    }

    public static List<SnapshotRecord> resolve(DimensionRepository repository, SnapshotId targetId) throws IOException {
        SnapshotRecord current = repository.find(targetId)
                .orElseThrow(() -> new NoSuchElementException("Unknown snapshot " + targetId));
        List<SnapshotRecord> reversed = new ArrayList<>();
        Set<SnapshotId> visited = new HashSet<>();
        while (true) {
            if (!visited.add(current.meta().id())) {
                throw new CorruptSnapshotException("Cycle in snapshot chain at " + current.meta().id());
            }
            reversed.add(current);
            if (current.meta().kind() == SnapshotKind.BASE) {
                break;
            }
            SnapshotId parentId = current.meta().parentId()
                    .orElseThrow(() -> new CorruptSnapshotException("Incremental snapshot missing parent"));
            SnapshotRecord parent = repository.find(parentId)
                    .orElseThrow(() -> new CorruptSnapshotException("Missing parent snapshot " + parentId));
            current = parent;
        }
        SnapshotRecord base = reversed.get(reversed.size() - 1);
        SnapshotId expectedBase = reversed.get(0).meta().baseId();
        if (!base.meta().id().equals(expectedBase)) {
            throw new CorruptSnapshotException("Chain base " + base.meta().id() + " does not match expected " + expectedBase);
        }
        Collections.reverse(reversed);
        return List.copyOf(reversed);
    }

    public static WorldImage reconstruct(DimensionRepository repository, SnapshotId targetId) throws IOException {
        List<SnapshotRecord> chain = resolve(repository, targetId);
        LoadedSnapshot loadedBase = repository.load(chain.get(0).meta().id());
        SnapshotBody baseBody = loadedBase.body();
        if (!(baseBody instanceof BaseBody base)) {
            throw new CorruptSnapshotException("Expected base snapshot body for " + chain.get(0).meta().id());
        }
        List<IncrementBody> increments = new ArrayList<>(chain.size() - 1);
        for (int i = 1; i < chain.size(); i++) {
            SnapshotId incId = chain.get(i).meta().id();
            SnapshotBody body = repository.load(incId).body();
            if (!(body instanceof IncrementBody increment)) {
                throw new CorruptSnapshotException("Expected incremental snapshot body for " + incId);
            }
            increments.add(increment);
        }
        return StateReconstructor.reconstruct(base, increments);
    }

    public static RestorePreview preview(WorldImage targetImage, SnapshotId targetId, LiveChunkSource live,
                                         TrackingArea area) {
        WorldDiff diff = DiffCalculator.diff(targetImage, live, area).reverse();
        RestorePlan plan = RestorePlanner.fromDiff(diff, targetImage, area);
        return new RestorePreview(targetId, area, targetImage, diff.stats(), plan);
    }

    public static RestorePreview preview(DimensionRepository repository, SnapshotId targetId, LiveChunkSource live,
                                         TrackingArea area) throws IOException {
        return preview(reconstruct(repository, targetId), targetId, live, area);
    }
}
