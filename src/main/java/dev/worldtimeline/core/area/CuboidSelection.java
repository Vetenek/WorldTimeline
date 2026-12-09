package dev.worldtimeline.core.area;

import java.util.Optional;

public final class CuboidSelection {
    public record Corner(int x, int y, int z) {
    }

    private Corner first;
    private Corner second;

    public void setFirst(int x, int y, int z) {
        first = new Corner(x, y, z);
    }

    public void setSecond(int x, int y, int z) {
        second = new Corner(x, y, z);
    }

    public Optional<Corner> first() {
        return Optional.ofNullable(first);
    }

    public Optional<Corner> second() {
        return Optional.ofNullable(second);
    }

    public boolean isComplete() {
        return first != null && second != null;
    }

    public Optional<CuboidArea> toArea() {
        if (!isComplete()) {
            return Optional.empty();
        }
        return Optional.of(CuboidArea.between(first.x(), first.y(), first.z(), second.x(), second.y(), second.z()));
    }

    public void clear() {
        first = null;
        second = null;
    }
}
