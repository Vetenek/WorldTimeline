package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.model.ChunkKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;

public record RestorePlan(TrackingArea area, List<RestoreOp> ops, SortedSet<ChunkKey> skippedChunks) {
    public RestorePlan {
        Objects.requireNonNull(area, "area");
        ops = ops.stream().sorted(RestoreOp.ORDER).toList();
        skippedChunks = Collections.unmodifiableSortedSet(new TreeSet<>(skippedChunks));
        for (RestoreOp op : ops) {
            if (!area.containsBlock(op.x(), op.y(), op.z())) {
                throw new IllegalArgumentException("Operation outside tracking area at " + Positions.describe(op.pos()));
            }
        }
    }

    public boolean isEmpty() {
        return ops.isEmpty();
    }

    public SortedSet<ChunkKey> chunks() {
        SortedSet<ChunkKey> keys = new TreeSet<>();
        ops.forEach(op -> keys.add(ChunkKey.ofPacked(op.pos())));
        return keys;
    }

    public Map<RestorePhase, Integer> countByPhase() {
        Map<RestorePhase, Integer> counts = new EnumMap<>(RestorePhase.class);
        ops.forEach(op -> counts.merge(op.phase(), 1, Integer::sum));
        return counts;
    }

    public String fingerprint() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (RestoreOp op : ops) {
                digest.update((op.phase().ordinal() + ":" + op.pos() + ":" + op.block().value() + ";")
                        .getBytes(StandardCharsets.UTF_8));
                digest.update(op.blockEntity().toByteArray());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
