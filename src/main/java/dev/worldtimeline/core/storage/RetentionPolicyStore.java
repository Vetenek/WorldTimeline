package dev.worldtimeline.core.storage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class RetentionPolicyStore {
    public static final String FILE_NAME = "retention.properties";

    private RetentionPolicyStore() {
    }

    public static RetentionPolicy load(Path file) throws IOException {
        if (!Files.exists(file)) {
            return RetentionPolicy.DEFAULT;
        }
        Properties properties = new Properties();
        try (InputStreamReader reader = new InputStreamReader(new ByteArrayInputStream(Files.readAllBytes(file)), StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        try {
            RetentionPolicy defaults = RetentionPolicy.DEFAULT;
            long maxBytes = Long.parseLong(properties.getProperty("retention.maxStorageBytes", Long.toString(defaults.maxStorageBytes())));
            int maxSnapshots = Integer.parseInt(properties.getProperty("retention.maxSnapshots", Integer.toString(defaults.maxSnapshots())));
            long maxAge = Long.parseLong(properties.getProperty("retention.maxAgeMillis", Long.toString(defaults.maxAgeMillis())));
            return new RetentionPolicy(maxBytes, maxSnapshots, maxAge);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid retention configuration: " + e.getMessage(), e);
        }
    }

    public static void save(Path file, RetentionPolicy policy) throws IOException {
        Properties properties = new Properties();
        properties.setProperty("retention.maxStorageBytes", Long.toString(policy.maxStorageBytes()));
        properties.setProperty("retention.maxSnapshots", Integer.toString(policy.maxSnapshots()));
        properties.setProperty("retention.maxAgeMillis", Long.toString(policy.maxAgeMillis()));
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (OutputStreamWriter writer = new OutputStreamWriter(buffer, StandardCharsets.UTF_8)) {
            properties.store(writer, "WorldTimeline retention configuration");
        }
        AtomicFileWriter.write(file, buffer.toByteArray());
    }
}
