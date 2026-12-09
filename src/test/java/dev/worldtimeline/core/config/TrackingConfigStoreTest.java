package dev.worldtimeline.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.worldtimeline.core.area.PlayerRadiusArea;
import dev.worldtimeline.core.schedule.ScheduleConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TrackingConfigStoreTest {
    @Test
    void missingFileYieldsEmptyConfig() throws IOException {
        Path dir = Files.createTempDirectory("wt-config");
        assertEquals(TrackingConfig.EMPTY, TrackingConfigStore.load(dir.resolve(TrackingConfigStore.FILE_NAME)));
    }

    @Test
    void roundTripsAreaScheduleAndFollowPlayer() throws IOException {
        Path file = Files.createTempDirectory("wt-config").resolve(TrackingConfigStore.FILE_NAME);
        TrackingConfig config = new TrackingConfig(
                Optional.of(new PlayerRadiusArea(64, true, 10, -20)),
                new ScheduleConfig(true, 300_000, false, true),
                Optional.of(UUID.randomUUID()));
        TrackingConfigStore.save(file, config);
        assertEquals(config, TrackingConfigStore.load(file));
    }

    @Test
    void corruptValuesSurfaceAsIoException() throws IOException {
        Path file = Files.createTempDirectory("wt-config").resolve(TrackingConfigStore.FILE_NAME);
        Files.writeString(file, "tracking.enabled=true\narea.mode=radius\narea.radius=banana\n");
        assertThrows(IOException.class, () -> TrackingConfigStore.load(file));
    }
}
