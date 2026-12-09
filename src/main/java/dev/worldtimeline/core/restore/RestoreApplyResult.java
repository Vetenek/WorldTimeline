package dev.worldtimeline.core.restore;

import java.util.List;
import java.util.Objects;

public record RestoreApplyResult(int totalOps, int appliedOps, int skippedUnloaded, List<RestoreFailure> failures) {
    public RestoreApplyResult {
        if (totalOps < 0 || appliedOps < 0 || skippedUnloaded < 0) {
            throw new IllegalArgumentException("Negative restore operation count");
        }
        Objects.requireNonNull(failures, "failures");
        failures = List.copyOf(failures);
    }

    public boolean hasFailures() {
        return !failures.isEmpty() || skippedUnloaded > 0;
    }

    public int failedOps() {
        return failures.size();
    }
}
