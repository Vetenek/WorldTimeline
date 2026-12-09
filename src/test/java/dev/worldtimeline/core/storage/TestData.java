package dev.worldtimeline.core.storage;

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
import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.model.SnapshotMeta;
import dev.worldtimeline.core.model.SnapshotType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;

final class TestData {
    static final BlockKey STONE = new BlockKey("minecraft:stone");
    static final BlockKey DIRT = new BlockKey("minecraft:dirt");
    static final BlockKey CHEST = new BlockKey("minecraft:chest[facing=north,type=single,waterlogged=false]");

    private TestData() {
    }

    static BaseBody baseBody() {
        List<ChunkImage> chunks = new ArrayList<>();
        for (int cx = -1; cx <= 1; cx++) {
            ChunkKey key = new ChunkKey(cx, 2);
            BlockKey[] blocks = new BlockKey[SectionImage.VOLUME];
            Arrays.fill(blocks, BlockKey.AIR);
            for (int i = 0; i < 256; i++) {
                blocks[i] = i % 3 == 0 ? STONE : DIRT;
            }
            blocks[PackedPos.localIndex(1, 5, 1)] = CHEST;
            List<SectionImage> sections = List.of(
                    SectionImage.fromBlocks(-4, blocks),
                    SectionImage.uniform(0, BlockKey.AIR),
                    SectionImage.fromBlocks(5, blocks));
            SortedMap<Long, NbtBlob> entities = new TreeMap<>();
            entities.put(PackedPos.pack(key.minBlockX() + 1, -59, key.minBlockZ() + 1), NbtBlob.of(new byte[]{10, 0, 0, 1, 2, 3}));
            chunks.add(new ChunkImage(key, sections, entities));
        }
        return new BaseBody(chunks);
    }

    static IncrementBody incrementBody() {
        ChunkJournalBuilder first = new ChunkJournalBuilder(new ChunkKey(0, 0));
        first.recordBlock(PackedPos.pack(3, 70, 4), BlockKey.AIR, STONE);
        first.recordBlock(PackedPos.pack(4, -64, 4), STONE, DIRT);
        first.recordBlockEntity(PackedPos.pack(3, 70, 4), NbtBlob.ABSENT, NbtBlob.of(new byte[]{1, 2, 3}));
        ChunkJournalBuilder second = new ChunkJournalBuilder(new ChunkKey(-5, 7));
        second.recordBlockEntity(PackedPos.pack(-70, 12, 120), NbtBlob.of(new byte[]{9}), NbtBlob.of(new byte[]{9, 9}));
        List<ChunkJournal> journals = List.of(first.build(), second.build());
        return new IncrementBody(journals);
    }

    static SnapshotMeta baseMeta(SnapshotId id, long sequence, Optional<SnapshotId> parent) {
        return new SnapshotMeta(id, sequence, 1_700_000_000_000L + sequence, SnapshotType.MANUAL_CHECKPOINT,
                SnapshotKind.BASE, "minecraft:overworld", "Player radius 64", id, parent, 0, 0, "first checkpoint");
    }

    static SnapshotMeta incrementMeta(SnapshotId id, long sequence, SnapshotId base, SnapshotId parent, IncrementBody body) {
        return new SnapshotMeta(id, sequence, 1_700_000_000_000L + sequence, SnapshotType.AUTO_SNAPSHOT,
                SnapshotKind.INCREMENTAL, "minecraft:overworld", "Player radius 64", base, Optional.of(parent),
                body.changedBlockCount(), body.modifiedBlockEntityCount(), "");
    }
}
