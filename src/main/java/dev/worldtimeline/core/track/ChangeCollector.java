package dev.worldtimeline.core.track;

import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkJournal;
import dev.worldtimeline.core.model.ChunkJournalBuilder;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.NbtBlob;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ChangeCollector {
    private final Map<ChunkKey, ChunkJournalBuilder> builders = new HashMap<>();
    private long pending;

    public void recordBlock(long pos, BlockKey before, BlockKey after) {
        ChunkJournalBuilder builder = builderFor(ChunkKey.ofPacked(pos));
        int previous = builder.pendingCount();
        builder.recordBlock(pos, before, after);
        pending += builder.pendingCount() - previous;
    }

    public void recordBlockEntity(long pos, NbtBlob before, NbtBlob after) {
        ChunkJournalBuilder builder = builderFor(ChunkKey.ofPacked(pos));
        int previous = builder.pendingCount();
        builder.recordBlockEntity(pos, before, after);
        pending += builder.pendingCount() - previous;
    }

    public long pendingCount() {
        return pending;
    }

    public boolean isEmpty() {
        return builders.isEmpty();
    }

    public void clearChunk(ChunkKey key) {
        ChunkJournalBuilder removed = builders.remove(key);
        if (removed != null) {
            pending -= removed.pendingCount();
        }
    }

    public void clear() {
        builders.clear();
        pending = 0;
    }

    public IncrementBody drain() {
        List<ChunkJournal> journals = new ArrayList<>();
        for (ChunkJournalBuilder builder : builders.values()) {
            ChunkJournal journal = builder.build();
            if (!journal.isEmpty()) {
                journals.add(journal);
            }
        }
        clear();
        return new IncrementBody(journals);
    }

    private ChunkJournalBuilder builderFor(ChunkKey key) {
        return builders.computeIfAbsent(key, ChunkJournalBuilder::new);
    }
}
