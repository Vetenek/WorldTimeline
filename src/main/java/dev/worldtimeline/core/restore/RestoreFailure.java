package dev.worldtimeline.core.restore;

import java.util.Objects;

public record RestoreFailure(long pos, RestorePhase phase, String reason) {
    public RestoreFailure {
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(reason, "reason");
    }

    public String describe() {
        return Positions.describe(pos) + " [" + phase.name().toLowerCase() + "]: " + reason;
    }
}
