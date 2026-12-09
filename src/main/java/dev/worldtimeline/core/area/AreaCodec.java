package dev.worldtimeline.core.area;

import dev.worldtimeline.core.model.ChunkKey;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class AreaCodec {
    private AreaCodec() {
    }

    public static Map<String, String> encode(TrackingArea area) {
        Map<String, String> values = new TreeMap<>();
        values.put("mode", area.mode().id());
        switch (area) {
            case EntireDimensionArea entire -> {
            }
            case PlayerRadiusArea radius -> {
                values.put("radius", Integer.toString(radius.radius()));
                values.put("follow", Boolean.toString(radius.follow()));
                values.put("centerX", Integer.toString(radius.centerX()));
                values.put("centerZ", Integer.toString(radius.centerZ()));
            }
            case CuboidArea cuboid -> {
                values.put("minX", Integer.toString(cuboid.minX()));
                values.put("minY", Integer.toString(cuboid.minY()));
                values.put("minZ", Integer.toString(cuboid.minZ()));
                values.put("maxX", Integer.toString(cuboid.maxX()));
                values.put("maxY", Integer.toString(cuboid.maxY()));
                values.put("maxZ", Integer.toString(cuboid.maxZ()));
            }
            case ChunkSetArea set -> {
                StringBuilder builder = new StringBuilder();
                for (ChunkKey key : set.chunks()) {
                    if (!builder.isEmpty()) {
                        builder.append(';');
                    }
                    builder.append(key.x()).append(':').append(key.z());
                }
                values.put("chunks", builder.toString());
            }
        }
        return values;
    }

    public static TrackingArea decode(Map<String, String> values) {
        AreaMode mode = AreaMode.fromId(require(values, "mode"));
        return switch (mode) {
            case ENTIRE_DIMENSION -> EntireDimensionArea.INSTANCE;
            case PLAYER_RADIUS -> new PlayerRadiusArea(
                    integer(values, "radius"),
                    Boolean.parseBoolean(require(values, "follow")),
                    integer(values, "centerX"),
                    integer(values, "centerZ"));
            case CUSTOM_SELECTION -> new CuboidArea(
                    integer(values, "minX"), integer(values, "minY"), integer(values, "minZ"),
                    integer(values, "maxX"), integer(values, "maxY"), integer(values, "maxZ"));
            case SELECTED_CHUNKS -> new ChunkSetArea(decodeChunks(values.getOrDefault("chunks", "")));
        };
    }

    private static Set<ChunkKey> decodeChunks(String text) {
        Set<ChunkKey> chunks = new HashSet<>();
        if (text.isBlank()) {
            return chunks;
        }
        for (String token : text.split(";")) {
            int colon = token.indexOf(':');
            if (colon <= 0) {
                throw new IllegalArgumentException("Malformed chunk entry: " + token);
            }
            chunks.add(new ChunkKey(Integer.parseInt(token.substring(0, colon)), Integer.parseInt(token.substring(colon + 1))));
            if (chunks.size() > TrackingArea.MAX_TRACKED_CHUNKS) {
                throw new IllegalArgumentException("Too many chunks");
            }
        }
        return chunks;
    }

    private static String require(Map<String, String> values, String key) {
        String value = values.get(key);
        if (value == null) {
            throw new IllegalArgumentException("Missing area field: " + key);
        }
        return value;
    }

    private static int integer(Map<String, String> values, String key) {
        try {
            return Integer.parseInt(require(values, key));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number for " + key, e);
        }
    }
}
