package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.NbtBlob;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public final class RestorePlanner {
    private RestorePlanner() {
    }

    public static RestorePlan plan(WorldImage target, WorldImage current, TrackingArea area) {
        WorldDiff diff = DiffCalculator.diff(current.retain(target.chunks().keySet()), target, area);
        return fromDiff(diff, target, area);
    }

    public static RestorePlan plan(WorldImage target, LiveChunkSource live, TrackingArea area) {
        return fromDiff(DiffCalculator.diff(target, live, area).reverse(), target, area);
    }

    public static RestorePlan fromDiff(WorldDiff currentToTarget, WorldImage target, TrackingArea area) {
        List<RestoreOp> ops = new ArrayList<>();
        Set<Long> blockPositions = new HashSet<>();
        for (BlockDiff diff : currentToTarget.blocks()) {
            if (!area.containsChunk(ChunkKey.ofPacked(diff.pos()))
                    || !area.containsBlock(diff.x(), diff.y(), diff.z())) {
                continue;
            }
            blockPositions.add(diff.pos());
            if (diff.after().isAir()) {
                RestorePhase phase = PlacementClass.of(diff.before()) == PlacementClass.SUPPORT || diff.before().isAir()
                        ? RestorePhase.REMOVE_SUPPORT : RestorePhase.REMOVE_DEPENDENT;
                ops.add(new RestoreOp(phase, diff.pos(), diff.after(), NbtBlob.ABSENT));
            } else {
                RestorePhase phase = switch (PlacementClass.of(diff.after())) {
                    case SUPPORT -> RestorePhase.PLACE_SUPPORT;
                    case FLUID -> RestorePhase.PLACE_FLUID;
                    case ATTACHED -> RestorePhase.PLACE_ATTACHED;
                };
                ops.add(new RestoreOp(phase, diff.pos(), diff.after(), target.blockEntityAt(diff.pos())));
            }
        }
        for (BlockEntityDiff diff : currentToTarget.blockEntities()) {
            if (blockPositions.contains(diff.pos())
                    || !area.containsChunk(ChunkKey.ofPacked(diff.pos()))
                    || !area.containsBlock(diff.x(), diff.y(), diff.z())) {
                continue;
            }
            ops.add(new RestoreOp(RestorePhase.UPDATE_BLOCK_ENTITY, diff.pos(),
                    target.blockAt(diff.x(), diff.y(), diff.z()), diff.after()));
        }
        Set<ChunkKey> skipped = new TreeSet<>();
        currentToTarget.unavailable().stream().filter(area::containsChunk).forEach(skipped::add);
        return new RestorePlan(area, ops, new TreeSet<>(skipped));
    }
}
