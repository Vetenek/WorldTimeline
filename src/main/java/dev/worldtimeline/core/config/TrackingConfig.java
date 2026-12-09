package dev.worldtimeline.core.config;

import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.schedule.ScheduleConfig;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public record TrackingConfig(Optional<TrackingArea> area, ScheduleConfig schedule, Optional<UUID> followPlayer) {
    public static final TrackingConfig EMPTY = new TrackingConfig(Optional.empty(), ScheduleConfig.DEFAULT, Optional.empty());

    public TrackingConfig {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(schedule, "schedule");
        Objects.requireNonNull(followPlayer, "followPlayer");
    }

    public TrackingConfig withArea(Optional<TrackingArea> value) {
        return new TrackingConfig(value, schedule, followPlayer);
    }

    public TrackingConfig withSchedule(ScheduleConfig value) {
        return new TrackingConfig(area, value, followPlayer);
    }

    public TrackingConfig withFollowPlayer(Optional<UUID> value) {
        return new TrackingConfig(area, schedule, value);
    }
}
