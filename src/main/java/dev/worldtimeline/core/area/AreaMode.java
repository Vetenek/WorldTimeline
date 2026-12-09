package dev.worldtimeline.core.area;

public enum AreaMode {
    ENTIRE_DIMENSION("entire"),
    PLAYER_RADIUS("radius"),
    CUSTOM_SELECTION("cuboid"),
    SELECTED_CHUNKS("chunks");

    private final String id;

    AreaMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static AreaMode fromId(String id) {
        for (AreaMode mode : values()) {
            if (mode.id.equals(id)) {
                return mode;
            }
        }
        throw new IllegalArgumentException("Unknown area mode: " + id);
    }
}
