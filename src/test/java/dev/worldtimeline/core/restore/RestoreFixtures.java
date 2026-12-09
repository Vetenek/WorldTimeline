package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.BaseBody;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkJournal;
import dev.worldtimeline.core.model.ChunkJournalBuilder;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.PackedPos;
import dev.worldtimeline.core.model.SectionImage;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;

final class RestoreFixtures {
    static final BlockKey STONE = new BlockKey("minecraft:stone");
    static final BlockKey DIRT = new BlockKey("minecraft:dirt");
    static final BlockKey TORCH = new BlockKey("minecraft:torch");
    static final BlockKey WATER = new BlockKey("minecraft:water");
    static final BlockKey CHEST = new BlockKey("minecraft:chest[facing=north]");

    private RestoreFixtures() {
    }

    static NbtBlob nbt(int... values) {
        byte[] bytes = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            bytes[i] = (byte) values[i];
        }
        return NbtBlob.of(bytes);
    }

    static ChunkImage floorChunk(int cx, int cz) {
        BlockKey[] blocks = new BlockKey[SectionImage.VOLUME];
        Arrays.fill(blocks, BlockKey.AIR);
        for (int i = 0; i < 256; i++) {
            blocks[i] = STONE;
        }
        return new ChunkImage(new ChunkKey(cx, cz), List.of(SectionImage.fromBlocks(0, blocks)), new TreeMap<>());
    }

    static BaseBody base() {
        return new BaseBody(List.of(floorChunk(0, 0), floorChunk(1, 0), floorChunk(-1, -1)));
    }

    static IncrementBody increment(ChunkJournal... journals) {
        return new IncrementBody(List.of(journals));
    }

    static ChunkJournal journal(ChunkKey key, java.util.function.Consumer<ChunkJournalBuilder> fill) {
        ChunkJournalBuilder builder = new ChunkJournalBuilder(key);
        fill.accept(builder);
        return builder.build();
    }

    static long pos(int x, int y, int z) {
        return PackedPos.pack(x, y, z);
    }
}
