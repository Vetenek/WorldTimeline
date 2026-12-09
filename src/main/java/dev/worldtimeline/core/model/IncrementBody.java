package dev.worldtimeline.core.model;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public record IncrementBody(List<ChunkJournal> journals) implements SnapshotBody {
    public IncrementBody {
        journals = List.copyOf(journals);
        if (journals.size() > BaseBody.MAX_CHUNKS) {
            throw new IllegalArgumentException("Too many journals: " + journals.size());
        }
        Set<ChunkKey> seen = new HashSet<>();
        for (ChunkJournal journal : journals) {
            if (journal.isEmpty()) {
                throw new IllegalArgumentException("Empty journal for chunk " + journal.key());
            }
            if (!seen.add(journal.key())) {
                throw new IllegalArgumentException("Duplicate journal for chunk " + journal.key());
            }
        }
    }

    @Override
    public SnapshotKind kind() {
        return SnapshotKind.INCREMENTAL;
    }

    @Override
    public int chunkCount() {
        return journals.size();
    }

    public long changedBlockCount() {
        long total = 0;
        for (ChunkJournal journal : journals) {
            total += journal.blockChanges().size();
        }
        return total;
    }

    public long modifiedBlockEntityCount() {
        long total = 0;
        for (ChunkJournal journal : journals) {
            total += journal.blockEntityChanges().size();
        }
        return total;
    }
}
