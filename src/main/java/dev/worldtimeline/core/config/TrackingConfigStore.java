package dev.worldtimeline.core.config;

import dev.worldtimeline.core.area.AreaCodec;
import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.schedule.ScheduleConfig;
import dev.worldtimeline.core.storage.AtomicFileWriter;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

public final class TrackingConfigStore {
    public static final String FILE_NAME = "tracking.properties";
    private static final String AREA_PREFIX = "area.";

    private TrackingConfigStore() {
    }

    public static TrackingConfig load(Path file) throws IOException {
        if (!Files.exists(file)) {
            return TrackingConfig.EMPTY;
        }
        Properties properties = new Properties();
        try (InputStream in = new ByteArrayInputStream(Files.readAllBytes(file))) {
            properties.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        }
        try {
            Optional<TrackingArea> area = Optional.empty();
            if (Boolean.parseBoolean(properties.getProperty("tracking.enabled", "false"))) {
                Map<String, String> values = new HashMap<>();
                for (String name : properties.stringPropertyNames()) {
                    if (name.startsWith(AREA_PREFIX)) {
                        values.put(name.substring(AREA_PREFIX.length()), properties.getProperty(name));
                    }
                }
                area = Optional.of(AreaCodec.decode(values));
            }
            ScheduleConfig defaults = ScheduleConfig.DEFAULT;
            ScheduleConfig schedule = new ScheduleConfig(
                    Boolean.parseBoolean(properties.getProperty("schedule.auto", Boolean.toString(defaults.autoEnabled()))),
                    Long.parseLong(properties.getProperty("schedule.intervalMillis", Long.toString(defaults.intervalMillis()))),
                    Boolean.parseBoolean(properties.getProperty("schedule.onWorldExit", Boolean.toString(defaults.saveOnWorldExit()))),
                    Boolean.parseBoolean(properties.getProperty("schedule.onDisconnect", Boolean.toString(defaults.saveOnDisconnect()))));
            Optional<UUID> follow = Optional.ofNullable(properties.getProperty("follow.player")).map(UUID::fromString);
            return new TrackingConfig(area, schedule, follow);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid tracking configuration: " + e.getMessage(), e);
        }
    }

    public static void save(Path file, TrackingConfig config) throws IOException {
        Properties properties = new Properties();
        properties.setProperty("tracking.enabled", Boolean.toString(config.area().isPresent()));
        config.area().ifPresent(area -> AreaCodec.encode(area).forEach((key, value) -> properties.setProperty(AREA_PREFIX + key, value)));
        properties.setProperty("schedule.auto", Boolean.toString(config.schedule().autoEnabled()));
        properties.setProperty("schedule.intervalMillis", Long.toString(config.schedule().intervalMillis()));
        properties.setProperty("schedule.onWorldExit", Boolean.toString(config.schedule().saveOnWorldExit()));
        properties.setProperty("schedule.onDisconnect", Boolean.toString(config.schedule().saveOnDisconnect()));
        config.followPlayer().ifPresent(id -> properties.setProperty("follow.player", id.toString()));
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (OutputStream out = buffer) {
            properties.store(new java.io.OutputStreamWriter(out, StandardCharsets.UTF_8), "WorldTimeline tracking configuration");
        }
        AtomicFileWriter.write(file, buffer.toByteArray());
    }
}
