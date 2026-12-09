package dev.worldtimeline.core.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;

public record ChunkImage(ChunkKey key, List<SectionImage> sections, SortedMap<Long, NbtBlob> blockEntities) {
    public static final int MAX_SECTIONS = 256;

    public ChunkImage {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(sections, "sections");
        Objects.requireNonNull(blockEntities, "blockEntities");
        if (sections.size() > MAX_SECTIONS) {
            throw new IllegalArgumentException("Too many sections: " + sections.size());
        }
        List<SectionImage> sorted = new ArrayList<>(sections);
        sorted.sort(Comparator.comparingInt(SectionImage::sectionY));
        for (int i = 1; i < sorted.size(); i++) {
            if (sorted.get(i - 1).sectionY() == sorted.get(i).sectionY()) {
                throw new IllegalArgumentException("Duplicate section " + sorted.get(i).sectionY());
            }
        }
        SortedMap<Long, NbtBlob> copy = new TreeMap<>();
        for (Map.Entry<Long, NbtBlob> entry : blockEntities.entrySet()) {
            if (!key.contains(entry.getKey())) {
                throw new IllegalArgumentException("Block entity outside chunk " + key);
            }
            if (entry.getValue().isAbsent()) {
                throw new IllegalArgumentException("Block entity without data");
            }
            copy.put(entry.getKey(), entry.getValue());
        }
        sections = List.copyOf(sorted);
        blockEntities = Collections.unmodifiableSortedMap(copy);
    }

    public ChunkImage(ChunkKey key, List<SectionImage> sections) {
        this(key, sections, new TreeMap<>());
    }
}
