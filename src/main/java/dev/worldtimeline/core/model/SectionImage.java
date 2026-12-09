package dev.worldtimeline.core.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class SectionImage {
    public static final int VOLUME = 4096;
    public static final int MIN_SECTION_Y = -128;
    public static final int MAX_SECTION_Y = 127;

    private final int sectionY;
    private final List<BlockKey> palette;
    private final char[] indices;

    public SectionImage(int sectionY, List<BlockKey> palette, char[] indices) {
        if (sectionY < MIN_SECTION_Y || sectionY > MAX_SECTION_Y) {
            throw new IllegalArgumentException("Section Y out of range: " + sectionY);
        }
        Objects.requireNonNull(palette, "palette");
        if (palette.isEmpty() || palette.size() > VOLUME) {
            throw new IllegalArgumentException("Invalid palette size: " + palette.size());
        }
        Set<BlockKey> distinct = new HashSet<>(palette);
        if (distinct.size() != palette.size()) {
            throw new IllegalArgumentException("Palette entries must be distinct");
        }
        if (palette.size() == 1) {
            if (indices != null) {
                throw new IllegalArgumentException("Uniform section must not carry indices");
            }
        } else {
            if (indices == null || indices.length != VOLUME) {
                throw new IllegalArgumentException("Section requires " + VOLUME + " indices");
            }
            for (char index : indices) {
                if (index >= palette.size()) {
                    throw new IllegalArgumentException("Palette index out of range: " + (int) index);
                }
            }
        }
        this.sectionY = sectionY;
        this.palette = List.copyOf(palette);
        this.indices = indices == null ? null : indices.clone();
    }

    public static SectionImage uniform(int sectionY, BlockKey block) {
        return new SectionImage(sectionY, List.of(block), null);
    }

    public static SectionImage fromBlocks(int sectionY, BlockKey[] blocks) {
        if (blocks.length != VOLUME) {
            throw new IllegalArgumentException("Section requires " + VOLUME + " blocks");
        }
        Map<BlockKey, Integer> ids = new LinkedHashMap<>();
        char[] indices = new char[VOLUME];
        for (int i = 0; i < VOLUME; i++) {
            Integer id = ids.get(blocks[i]);
            if (id == null) {
                id = ids.size();
                ids.put(blocks[i], id);
            }
            indices[i] = (char) id.intValue();
        }
        List<BlockKey> palette = new ArrayList<>(ids.keySet());
        return new SectionImage(sectionY, palette, palette.size() == 1 ? null : indices);
    }

    public int sectionY() {
        return sectionY;
    }

    public List<BlockKey> palette() {
        return palette;
    }

    public boolean isUniform() {
        return indices == null;
    }

    public int paletteIndexAt(int localIndex) {
        return indices == null ? 0 : indices[localIndex];
    }

    public BlockKey blockAt(int localIndex) {
        return palette.get(paletteIndexAt(localIndex));
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof SectionImage section
                && sectionY == section.sectionY
                && palette.equals(section.palette)
                && Arrays.equals(indices, section.indices);
    }

    @Override
    public int hashCode() {
        return Objects.hash(sectionY, palette, Arrays.hashCode(indices));
    }
}
