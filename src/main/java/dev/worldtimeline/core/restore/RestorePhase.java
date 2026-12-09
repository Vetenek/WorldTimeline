package dev.worldtimeline.core.restore;

public enum RestorePhase {
    REMOVE_DEPENDENT(true),
    REMOVE_SUPPORT(true),
    PLACE_SUPPORT(false),
    PLACE_FLUID(false),
    PLACE_ATTACHED(false),
    UPDATE_BLOCK_ENTITY(false);

    private final boolean descending;

    RestorePhase(boolean descending) {
        this.descending = descending;
    }

    public boolean descending() {
        return descending;
    }
}
