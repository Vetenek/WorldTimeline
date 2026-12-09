package dev.worldtimeline.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.worldtimeline.core.area.CuboidArea;
import dev.worldtimeline.core.area.CuboidSelection;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.PackedPos;
import dev.worldtimeline.core.model.SectionImage;
import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.restore.BlockDiff;
import dev.worldtimeline.core.restore.ChunkDiff;
import dev.worldtimeline.core.restore.DiffKind;
import dev.worldtimeline.core.restore.DiffStats;
import dev.worldtimeline.core.restore.RestorePlan;
import dev.worldtimeline.core.restore.RestorePreview;
import dev.worldtimeline.core.restore.WorldDiff;
import dev.worldtimeline.core.restore.WorldImage;
import dev.worldtimeline.core.schedule.ScheduleConfig;
import dev.worldtimeline.core.storage.RetentionPolicy;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.registry.DynamicRegistryManager;
import org.junit.jupiter.api.Test;

class TimelineDtosTest {
    @Test
    void restorePreviewDtoExtractsGhostBlocksAndRoundTrips() {
        SnapshotId targetId = SnapshotId.random();
        CuboidArea area = CuboidArea.between(0, 64, 0, 15, 70, 15);
        ChunkKey chunkKey = new ChunkKey(0, 0);
        long p1 = PackedPos.pack(2, 65, 3);
        long p2 = PackedPos.pack(4, 66, 5);
        BlockDiff added = new BlockDiff(p1, BlockKey.AIR, BlockKey.of("minecraft:stone"));
        BlockDiff removed = new BlockDiff(p2, BlockKey.of("minecraft:oak_planks"), BlockKey.AIR);

        SortedMap<ChunkKey, ChunkDiff> chunks = new TreeMap<>();
        chunks.put(chunkKey, new ChunkDiff(chunkKey, List.of(added, removed), List.of()));
        WorldDiff diff = new WorldDiff(chunks, new TreeSet<>());

        WorldImage emptyWorld = new WorldImage(Map.of(chunkKey, new ChunkImage(chunkKey, List.of(), Map.of())));
        RestorePlan plan = new RestorePlan(targetId, area, List.of(), SortedSet.class.cast(new TreeSet<>()), "fp-test");
        RestorePreview preview = new RestorePreview(targetId, area, emptyWorld, diff.stats(), plan);

        TimelineDtos.RestorePreviewDto dto = TimelineDtos.RestorePreviewDto.fromPreview(preview, 7L, diff);
        assertEquals(2, dto.ghostBlocks().size());
        assertEquals(DiffKind.ADDED, dto.ghostBlocks().get(0).kind());
        assertEquals(DiffKind.REMOVED, dto.ghostBlocks().get(1).kind());
        assertFalse(dto.truncatedGhosts());

        RegistryByteBuf buf = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
        TimelineDtos.RestorePreviewDto.write(buf, dto);
        TimelineDtos.RestorePreviewDto decoded = TimelineDtos.RestorePreviewDto.read(buf);
        assertEquals(dto, decoded);
    }

    @Test
    void timelineStateDtoRoundTrips() {
        CuboidSelection selection = new CuboidSelection();
        selection.setFirst(10, 64, 10);
        selection.setSecond(20, 72, 20);

        TimelineDtos.TimelineStateDto dto = TimelineDtos.TimelineStateDto.build(
                "minecraft:overworld",
                true,
                Optional.empty(),
                ScheduleConfig.DEFAULT,
                RetentionPolicy.DEFAULT,
                selection,
                Optional.empty(),
                List.of("backup-1.zip"));

        assertTrue(dto.selection().hasPos1());
        assertTrue(dto.selection().hasPos2());
        assertEquals(List.of("backup-1.zip"), dto.exportFiles());

        RegistryByteBuf buf = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
        TimelineDtos.TimelineStateDto.write(buf, dto);
        TimelineDtos.TimelineStateDto decoded = TimelineDtos.TimelineStateDto.read(buf);
        assertEquals(dto, decoded);
    }
}
