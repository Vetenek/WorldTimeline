package dev.worldtimeline.core.model;

import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;

public record BlockKey(String value) {
    public static final int MAX_LENGTH = 1024;
    public static final BlockKey AIR = new BlockKey("minecraft:air");

    private static final Pattern PROPERTY_TOKEN = Pattern.compile("[a-z0-9_]+");

    public BlockKey {
        Objects.requireNonNull(value, "value");
        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Block key too long");
        }
        int bracket = value.indexOf('[');
        String id = bracket < 0 ? value : value.substring(0, bracket);
        if (!Identifiers.isValid(id)) {
            throw new IllegalArgumentException("Invalid block id: " + id);
        }
        if (bracket >= 0) {
            validateProperties(value, bracket);
        }
    }

    public static BlockKey of(String id, Map<String, String> properties) {
        if (properties.isEmpty()) {
            return new BlockKey(id);
        }
        StringBuilder builder = new StringBuilder(id).append('[');
        boolean first = true;
        for (Map.Entry<String, String> entry : new TreeMap<>(properties).entrySet()) {
            if (!first) {
                builder.append(',');
            }
            builder.append(entry.getKey()).append('=').append(entry.getValue());
            first = false;
        }
        return new BlockKey(builder.append(']').toString());
    }

    public String blockId() {
        int bracket = value.indexOf('[');
        return bracket < 0 ? value : value.substring(0, bracket);
    }

    public SortedMap<String, String> properties() {
        SortedMap<String, String> result = new TreeMap<>();
        int bracket = value.indexOf('[');
        if (bracket < 0) {
            return result;
        }
        for (String pair : value.substring(bracket + 1, value.length() - 1).split(",")) {
            int equals = pair.indexOf('=');
            result.put(pair.substring(0, equals), pair.substring(equals + 1));
        }
        return result;
    }

    public boolean isAir() {
        String id = blockId();
        return id.equals("minecraft:air") || id.equals("minecraft:cave_air") || id.equals("minecraft:void_air");
    }

    private static void validateProperties(String value, int bracket) {
        if (!value.endsWith("]") || value.length() - bracket < 5) {
            throw new IllegalArgumentException("Malformed block properties: " + value);
        }
        String previous = null;
        for (String pair : value.substring(bracket + 1, value.length() - 1).split(",", -1)) {
            int equals = pair.indexOf('=');
            if (equals <= 0 || equals == pair.length() - 1) {
                throw new IllegalArgumentException("Malformed block property: " + pair);
            }
            String name = pair.substring(0, equals);
            String propertyValue = pair.substring(equals + 1);
            if (!PROPERTY_TOKEN.matcher(name).matches() || !PROPERTY_TOKEN.matcher(propertyValue).matches()) {
                throw new IllegalArgumentException("Invalid block property: " + pair);
            }
            if (previous != null && previous.compareTo(name) >= 0) {
                throw new IllegalArgumentException("Block properties must be unique and sorted: " + value);
            }
            previous = name;
        }
    }
}
