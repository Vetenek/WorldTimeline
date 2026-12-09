package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.PackedPos;
import java.util.Comparator;

public final class Positions {
    public static final Comparator<Long> ASCENDING = Comparator.<Long>comparingInt(PackedPos::y)
            .thenComparingInt(PackedPos::z)
            .thenComparingInt(PackedPos::x);
    public static final Comparator<Long> DESCENDING = ASCENDING.reversed();

    private Positions() {
    }

    public static String describe(long pos) {
        return PackedPos.x(pos) + "," + PackedPos.y(pos) + "," + PackedPos.z(pos);
    }
}
