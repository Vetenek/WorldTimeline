package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.BaseBody;
import dev.worldtimeline.core.model.BlockChange;
import dev.worldtimeline.core.model.BlockEntityChange;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkJournal;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.PackedPos;
import dev.worldtimeline.core.model.SectionImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

public final class StateReconstructor {
    private StateReconstructor() {
    }

    public static WorldImage reconstruct(BaseBody base, List<IncrementBody> increments) {
        return reconstruct(base, increments, true);
    }

    public static WorldImage reconstruct(BaseBody base, List<IncrementBody> increments, boolean strict) {
        WorldImage state = WorldImage.of(base);
        for (IncrementBody increment : increments) {
            state = apply(state, increment, strict);
        }
        return state;
    }

    public static WorldImage apply(WorldImage state, IncrementBody increment, boolean strict) {
        SortedMap<ChunkKey, ChunkImage> next = new TreeMap<>(state.chunks());
        for (ChunkJournal journal : increment.journals()) {
            MutableChunk chunk = MutableChunk.of(journal.key(), next.get(journal.key()));
            chunk.apply(journal, strict);
            next.put(journal.key(), chunk.build());
        }
        return new WorldImage(next);
    }

    private static final class MutableChunk {
        private final ChunkKey key;
        private final SortedMap<Integer, BlockKey[]> sections = new TreeMap<>();
        private final SortedMap<Long, NbtBlob> entities = new TreeMap<>();

        private MutableChunk(ChunkKey key) {
            this.key = key;
        }

        static MutableChunk of(ChunkKey key, ChunkImage image) {
            MutableChunk chunk = new MutableChunk(key);
            if (image != null) {
                for (SectionImage section : image.sections()) {
                    BlockKey[] blocks = new BlockKey[SectionImage.VOLUME];
                    for (int i = 0; i < blocks.length; i++) {
                        blocks[i] = section.blockAt(i);
                    }
                    chunk.sections.put(section.sectionY(), blocks);
                }
                chunk.entities.putAll(image.blockEntities());
            }
            return chunk;
        }

        void apply(ChunkJournal journal, boolean strict) {
            for (BlockChange change : journal.blockChanges()) {
                int x = PackedPos.x(change.pos());
                int y = PackedPos.y(change.pos());
                int z = PackedPos.z(change.pos());
                BlockKey[] blocks = sections.computeIfAbsent(PackedPos.sectionIndex(y), k -> {
                    BlockKey[] created = new BlockKey[SectionImage.VOLUME];
                    Arrays.fill(created, BlockKey.AIR);
                    return created;
                });
                int index = PackedPos.localIndex(x, y, z);
                if (strict && !blocks[index].equals(change.before())) {
                    throw new RestoreException("Block mismatch at " + Positions.describe(change.pos())
                            + ": expected " + change.before().value() + " but found " + blocks[index].value());
                }
                blocks[index] = change.after();
            }
            for (BlockEntityChange change : journal.blockEntityChanges()) {
                NbtBlob current = entities.getOrDefault(change.pos(), NbtBlob.ABSENT);
                if (strict && !current.equals(change.before())) {
                    throw new RestoreException("Block entity mismatch at " + Positions.describe(change.pos()));
                }
                if (change.after().isAbsent()) {
                    entities.remove(change.pos());
                } else {
                    entities.put(change.pos(), change.after());
                }
            }
        }

        ChunkImage build() {
            List<SectionImage> built = new ArrayList<>();
            for (Map.Entry<Integer, BlockKey[]> entry : sections.entrySet()) {
                SectionImage section = SectionImage.fromBlocks(entry.getKey(), entry.getValue());
                if (!ChunkOps.sameSection(section, null)) {
                    built.add(section);
                }
            }
            return new ChunkImage(key, built, entities);
        }
    }
}
