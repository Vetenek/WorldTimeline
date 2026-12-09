package dev.worldtimeline.core.restore;

public record DiffStats(long added, long removed, long modified, long blockEntitiesAdded,
                        long blockEntitiesRemoved, long blockEntitiesModified, int chunksChanged) {
    public long changedBlocks() {
        return added + removed + modified;
    }

    public long changedBlockEntities() {
        return blockEntitiesAdded + blockEntitiesRemoved + blockEntitiesModified;
    }
}
