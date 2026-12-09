package dev.worldtimeline.core.storage;

import static dev.worldtimeline.core.storage.BinaryIo.readBoundedCount;
import static dev.worldtimeline.core.storage.BinaryIo.readLocalPos;
import static dev.worldtimeline.core.storage.BinaryIo.readNbt;
import static dev.worldtimeline.core.storage.BinaryIo.readString;
import static dev.worldtimeline.core.storage.BinaryIo.readVarInt;
import static dev.worldtimeline.core.storage.BinaryIo.readZigZag;
import static dev.worldtimeline.core.storage.BinaryIo.writeLocalPos;
import static dev.worldtimeline.core.storage.BinaryIo.writeNbt;
import static dev.worldtimeline.core.storage.BinaryIo.writeString;
import static dev.worldtimeline.core.storage.BinaryIo.writeVarInt;
import static dev.worldtimeline.core.storage.BinaryIo.writeZigZag;

import dev.worldtimeline.core.model.BaseBody;
import dev.worldtimeline.core.model.BlockChange;
import dev.worldtimeline.core.model.BlockEntityChange;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkJournal;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.SectionImage;
import dev.worldtimeline.core.model.SnapshotBody;
import dev.worldtimeline.core.model.SnapshotKind;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

final class BodyCodecV1 {
    private static final int MAX_KEYS = 1 << 20;
    private static final int MAX_POSITIONS_PER_CHUNK = 16 * 16 * 4096;
    private static final int NARROW_PALETTE_LIMIT = 256;
    private static final int PREALLOCATION_CAP = 1024;

    void encode(SnapshotBody body, DataOutput out) throws IOException {
        Map<BlockKey, Integer> table = new LinkedHashMap<>();
        collect(body, table);
        out.writeByte(body.kind().code());
        writeVarInt(out, table.size());
        for (BlockKey key : table.keySet()) {
            writeString(out, key.value());
        }
        switch (body) {
            case BaseBody base -> writeBase(base, table, out);
            case IncrementBody increment -> writeIncrement(increment, table, out);
        }
    }

    SnapshotBody decode(DataInput in) throws IOException {
        SnapshotKind kind;
        try {
            kind = SnapshotKind.fromCode(in.readUnsignedByte());
        } catch (IllegalArgumentException e) {
            throw new CorruptSnapshotException("Unknown body kind", e);
        }
        int keyCount = readBoundedCount(in, MAX_KEYS, "Block key count");
        List<BlockKey> keys = new ArrayList<>(Math.min(keyCount, PREALLOCATION_CAP));
        for (int i = 0; i < keyCount; i++) {
            keys.add(new BlockKey(readString(in, BlockKey.MAX_LENGTH * 4)));
        }
        return switch (kind) {
            case BASE -> readBase(keys, in);
            case INCREMENTAL -> readIncrement(keys, in);
        };
    }

    private static void collect(SnapshotBody body, Map<BlockKey, Integer> table) {
        switch (body) {
            case BaseBody base -> {
                for (ChunkImage chunk : base.chunks()) {
                    for (SectionImage section : chunk.sections()) {
                        section.palette().forEach(key -> register(table, key));
                    }
                }
            }
            case IncrementBody increment -> {
                for (ChunkJournal journal : increment.journals()) {
                    for (BlockChange change : journal.blockChanges()) {
                        register(table, change.before());
                        register(table, change.after());
                    }
                }
            }
        }
    }

    private static void register(Map<BlockKey, Integer> table, BlockKey key) {
        table.putIfAbsent(key, table.size());
    }

    private static void writeBase(BaseBody base, Map<BlockKey, Integer> table, DataOutput out) throws IOException {
        writeVarInt(out, base.chunks().size());
        for (ChunkImage chunk : base.chunks()) {
            writeChunkKey(out, chunk.key());
            writeVarInt(out, chunk.sections().size());
            for (SectionImage section : chunk.sections()) {
                writeSection(section, table, out);
            }
            writeVarInt(out, chunk.blockEntities().size());
            for (Map.Entry<Long, NbtBlob> entry : chunk.blockEntities().entrySet()) {
                writeLocalPos(out, entry.getKey());
                writeNbt(out, entry.getValue());
            }
        }
    }

    private static void writeSection(SectionImage section, Map<BlockKey, Integer> table, DataOutput out)
            throws IOException {
        writeZigZag(out, section.sectionY());
        List<BlockKey> palette = section.palette();
        writeVarInt(out, palette.size());
        for (BlockKey key : palette) {
            writeVarInt(out, table.get(key));
        }
        if (section.isUniform()) {
            return;
        }
        boolean narrow = palette.size() <= NARROW_PALETTE_LIMIT;
        for (int i = 0; i < SectionImage.VOLUME; i++) {
            int index = section.paletteIndexAt(i);
            if (narrow) {
                out.writeByte(index);
            } else {
                out.writeShort(index);
            }
        }
    }

    private static void writeIncrement(IncrementBody increment, Map<BlockKey, Integer> table, DataOutput out)
            throws IOException {
        writeVarInt(out, increment.journals().size());
        for (ChunkJournal journal : increment.journals()) {
            writeChunkKey(out, journal.key());
            writeVarInt(out, journal.blockChanges().size());
            for (BlockChange change : journal.blockChanges()) {
                writeLocalPos(out, change.pos());
                writeVarInt(out, table.get(change.before()));
                writeVarInt(out, table.get(change.after()));
            }
            writeVarInt(out, journal.blockEntityChanges().size());
            for (BlockEntityChange change : journal.blockEntityChanges()) {
                writeLocalPos(out, change.pos());
                writeNbt(out, change.before());
                writeNbt(out, change.after());
            }
        }
    }

    private static void writeChunkKey(DataOutput out, ChunkKey key) throws IOException {
        writeZigZag(out, key.x());
        writeZigZag(out, key.z());
    }

    private static ChunkKey readChunkKey(DataInput in) throws IOException {
        int x = readZigZag(in);
        int z = readZigZag(in);
        return new ChunkKey(x, z);
    }

    private static SnapshotBody readBase(List<BlockKey> keys, DataInput in) throws IOException {
        int chunkCount = readBoundedCount(in, BaseBody.MAX_CHUNKS, "Chunk count");
        List<ChunkImage> chunks = new ArrayList<>(Math.min(chunkCount, PREALLOCATION_CAP));
        for (int c = 0; c < chunkCount; c++) {
            ChunkKey key = readChunkKey(in);
            int sectionCount = readBoundedCount(in, ChunkImage.MAX_SECTIONS, "Section count");
            List<SectionImage> sections = new ArrayList<>(sectionCount);
            for (int s = 0; s < sectionCount; s++) {
                sections.add(readSection(keys, in));
            }
            int entityCount = readBoundedCount(in, MAX_POSITIONS_PER_CHUNK, "Block entity count");
            SortedMap<Long, NbtBlob> entities = new TreeMap<>();
            for (int e = 0; e < entityCount; e++) {
                long pos = readLocalPos(in, key);
                if (entities.put(pos, readNbt(in)) != null) {
                    throw new CorruptSnapshotException("Duplicate block entity position in chunk " + key);
                }
            }
            chunks.add(new ChunkImage(key, sections, entities));
        }
        return new BaseBody(chunks);
    }

    private static SectionImage readSection(List<BlockKey> keys, DataInput in) throws IOException {
        int sectionY = readZigZag(in);
        int paletteSize = readBoundedCount(in, SectionImage.VOLUME, "Palette size");
        List<BlockKey> palette = new ArrayList<>(paletteSize);
        for (int i = 0; i < paletteSize; i++) {
            palette.add(keyAt(keys, readVarInt(in)));
        }
        if (paletteSize <= 1) {
            return new SectionImage(sectionY, palette, null);
        }
        boolean narrow = paletteSize <= NARROW_PALETTE_LIMIT;
        char[] indices = new char[SectionImage.VOLUME];
        for (int i = 0; i < SectionImage.VOLUME; i++) {
            indices[i] = (char) (narrow ? in.readUnsignedByte() : in.readUnsignedShort());
        }
        return new SectionImage(sectionY, palette, indices);
    }

    private static SnapshotBody readIncrement(List<BlockKey> keys, DataInput in) throws IOException {
        int journalCount = readBoundedCount(in, BaseBody.MAX_CHUNKS, "Journal count");
        List<ChunkJournal> journals = new ArrayList<>(Math.min(journalCount, PREALLOCATION_CAP));
        for (int j = 0; j < journalCount; j++) {
            ChunkKey key = readChunkKey(in);
            int blockCount = readBoundedCount(in, MAX_POSITIONS_PER_CHUNK, "Block change count");
            List<BlockChange> blockChanges = new ArrayList<>(Math.min(blockCount, PREALLOCATION_CAP));
            for (int b = 0; b < blockCount; b++) {
                long pos = readLocalPos(in, key);
                BlockKey before = keyAt(keys, readVarInt(in));
                BlockKey after = keyAt(keys, readVarInt(in));
                blockChanges.add(new BlockChange(pos, before, after));
            }
            int entityCount = readBoundedCount(in, MAX_POSITIONS_PER_CHUNK, "Block entity change count");
            List<BlockEntityChange> entityChanges = new ArrayList<>(Math.min(entityCount, PREALLOCATION_CAP));
            for (int e = 0; e < entityCount; e++) {
                long pos = readLocalPos(in, key);
                NbtBlob before = readNbt(in);
                NbtBlob after = readNbt(in);
                entityChanges.add(new BlockEntityChange(pos, before, after));
            }
            journals.add(new ChunkJournal(key, blockChanges, entityChanges));
        }
        return new IncrementBody(journals);
    }

    private static BlockKey keyAt(List<BlockKey> keys, int id) throws IOException {
        if (id < 0 || id >= keys.size()) {
            throw new CorruptSnapshotException("Block key reference out of range: " + id);
        }
        return keys.get(id);
    }
}
