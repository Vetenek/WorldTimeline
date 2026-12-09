package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.PackedPos;
import dev.worldtimeline.core.model.SectionImage;

final class ChunkOps {
    private ChunkOps() {
    }

    static SectionImage section(ChunkImage chunk, int sectionY) {
        if (chunk == null) {
            return null;
        }
        for (SectionImage section : chunk.sections()) {
            if (section.sectionY() == sectionY) {
                return section;
            }
        }
        return null;
    }

    static BlockKey block(ChunkImage chunk, int x, int y, int z) {
        SectionImage section = section(chunk, PackedPos.sectionIndex(y));
        return section == null ? BlockKey.AIR : section.blockAt(PackedPos.localIndex(x, y, z));
    }

    static NbtBlob entity(ChunkImage chunk, long pos) {
        NbtBlob blob = chunk == null ? null : chunk.blockEntities().get(pos);
        return blob == null ? NbtBlob.ABSENT : blob;
    }

    static boolean sameSection(SectionImage a, SectionImage b) {
        if (a == null || b == null) {
            SectionImage other = a == null ? b : a;
            return other == null || other.isUniform() && other.palette().get(0).equals(BlockKey.AIR);
        }
        return a.equals(b);
    }
}
