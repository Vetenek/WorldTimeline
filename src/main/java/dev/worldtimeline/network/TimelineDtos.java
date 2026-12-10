package dev.worldtimeline.network;

import dev.worldtimeline.core.area.AreaMode;
import dev.worldtimeline.core.area.ChunkSetArea;
import dev.worldtimeline.core.area.CuboidArea;
import dev.worldtimeline.core.area.CuboidSelection;
import dev.worldtimeline.core.area.EntireDimensionArea;
import dev.worldtimeline.core.area.PlayerRadiusArea;
import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.model.SnapshotMeta;
import dev.worldtimeline.core.model.SnapshotType;
import dev.worldtimeline.core.restore.BlockDiff;
import dev.worldtimeline.core.restore.ChunkDiff;
import dev.worldtimeline.core.restore.DiffKind;
import dev.worldtimeline.core.restore.DiffStats;
import dev.worldtimeline.core.restore.RestorePreview;
import dev.worldtimeline.core.restore.WorldDiff;
import dev.worldtimeline.core.schedule.ScheduleConfig;
import dev.worldtimeline.core.schedule.TimerStatus;
import dev.worldtimeline.core.storage.DimensionRepository;
import dev.worldtimeline.core.storage.RetentionPolicy;
import dev.worldtimeline.core.storage.SnapshotRecord;
import dev.worldtimeline.core.track.EngineStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;

public final class TimelineDtos {
    public static final int MAX_GHOST_BLOCKS = 4096;

    private TimelineDtos() {
    }

    public record SnapshotEntryDto(
            String id,
            long sequence,
            long createdAtEpochMillis,
            SnapshotType type,
            SnapshotKind kind,
            String areaSummary,
            long changedBlocks,
            long modifiedBlockEntities,
            long sizeBytes,
            String description) {

        public static SnapshotEntryDto fromRecord(SnapshotRecord record) {
            SnapshotMeta m = record.meta();
            return new SnapshotEntryDto(
                    m.id().toString(),
                    m.sequence(),
                    m.createdAtEpochMillis(),
                    m.type(),
                    m.kind(),
                    m.areaSummary(),
                    m.changedBlocks(),
                    m.modifiedBlockEntities(),
                    record.sizeBytes(),
                    m.description());
        }

        public static void write(RegistryByteBuf buf, SnapshotEntryDto dto) {
            buf.writeString(dto.id, 64);
            buf.writeVarLong(dto.sequence);
            buf.writeLong(dto.createdAtEpochMillis);
            buf.writeEnumConstant(dto.type);
            buf.writeEnumConstant(dto.kind);
            buf.writeString(dto.areaSummary, 256);
            buf.writeVarLong(dto.changedBlocks);
            buf.writeVarLong(dto.modifiedBlockEntities);
            buf.writeVarLong(dto.sizeBytes);
            buf.writeString(dto.description, 512);
        }

        public static SnapshotEntryDto read(RegistryByteBuf buf) {
            return new SnapshotEntryDto(
                    buf.readString(64),
                    buf.readVarLong(),
                    buf.readLong(),
                    buf.readEnumConstant(SnapshotType.class),
                    buf.readEnumConstant(SnapshotKind.class),
                    buf.readString(256),
                    buf.readVarLong(),
                    buf.readVarLong(),
                    buf.readVarLong(),
                    buf.readString(512));
        }
    }

    public record AreaDto(
            boolean active,
            AreaMode mode,
            String summary,
            int radius,
            boolean follow,
            int centerX,
            int centerZ,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ,
            int chunkCount,
            List<String> warnings) {

        public static AreaDto fromArea(Optional<TrackingArea> areaOpt) {
            if (areaOpt.isEmpty()) {
                return new AreaDto(false, AreaMode.ENTIRE_DIMENSION, "None (tracking stopped)",
                        64, false, 0, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
            }
            TrackingArea area = areaOpt.get();
            if (area instanceof PlayerRadiusArea r) {
                return new AreaDto(true, AreaMode.PLAYER_RADIUS, r.summary(),
                        r.radius(), r.follow(), r.centerX(), r.centerZ(),
                        0, 0, 0, 0, 0, 0, 0, r.warnings());
            }
            if (area instanceof CuboidArea c) {
                return new AreaDto(true, AreaMode.CUSTOM_SELECTION, c.summary(),
                        64, false, 0, 0,
                        c.minX(), c.minY(), c.minZ(), c.maxX(), c.maxY(), c.maxZ(),
                        0, c.warnings());
            }
            if (area instanceof ChunkSetArea cs) {
                return new AreaDto(true, AreaMode.SELECTED_CHUNKS, cs.summary(),
                        64, false, 0, 0,
                        0, 0, 0, 0, 0, 0, cs.chunks().size(), cs.warnings());
            }
            return new AreaDto(true, AreaMode.ENTIRE_DIMENSION, area.summary(),
                    64, false, 0, 0,
                    0, 0, 0, 0, 0, 0, 0, area.warnings());
        }

        public static void write(RegistryByteBuf buf, AreaDto dto) {
            buf.writeBoolean(dto.active);
            buf.writeEnumConstant(dto.mode);
            buf.writeString(dto.summary, 256);
            buf.writeVarInt(dto.radius);
            buf.writeBoolean(dto.follow);
            buf.writeInt(dto.centerX);
            buf.writeInt(dto.centerZ);
            buf.writeInt(dto.minX);
            buf.writeInt(dto.minY);
            buf.writeInt(dto.minZ);
            buf.writeInt(dto.maxX);
            buf.writeInt(dto.maxY);
            buf.writeInt(dto.maxZ);
            buf.writeVarInt(dto.chunkCount);
            buf.writeVarInt(dto.warnings.size());
            for (String w : dto.warnings) {
                buf.writeString(w, 256);
            }
        }

        public static AreaDto read(RegistryByteBuf buf) {
            boolean active = buf.readBoolean();
            AreaMode mode = buf.readEnumConstant(AreaMode.class);
            String summary = buf.readString(256);
            int radius = buf.readVarInt();
            boolean follow = buf.readBoolean();
            int centerX = buf.readInt();
            int centerZ = buf.readInt();
            int minX = buf.readInt();
            int minY = buf.readInt();
            int minZ = buf.readInt();
            int maxX = buf.readInt();
            int maxY = buf.readInt();
            int maxZ = buf.readInt();
            int chunkCount = buf.readVarInt();
            int warnCount = Math.min(16, buf.readVarInt());
            List<String> warnings = new ArrayList<>(warnCount);
            for (int i = 0; i < warnCount; i++) {
                warnings.add(buf.readString(256));
            }
            return new AreaDto(active, mode, summary, radius, follow, centerX, centerZ,
                    minX, minY, minZ, maxX, maxY, maxZ, chunkCount, List.copyOf(warnings));
        }
    }

    public record SelectionDto(
            boolean hasPos1, int x1, int y1, int z1,
            boolean hasPos2, int x2, int y2, int z2) {

        public static SelectionDto fromSelection(CuboidSelection sel) {
            CuboidSelection.Corner c1 = sel.first().orElse(null);
            CuboidSelection.Corner c2 = sel.second().orElse(null);
            return new SelectionDto(
                    c1 != null, c1 != null ? c1.x() : 0, c1 != null ? c1.y() : 0, c1 != null ? c1.z() : 0,
                    c2 != null, c2 != null ? c2.x() : 0, c2 != null ? c2.y() : 0, c2 != null ? c2.z() : 0);
        }

        public static void write(RegistryByteBuf buf, SelectionDto dto) {
            buf.writeBoolean(dto.hasPos1);
            buf.writeInt(dto.x1);
            buf.writeInt(dto.y1);
            buf.writeInt(dto.z1);
            buf.writeBoolean(dto.hasPos2);
            buf.writeInt(dto.x2);
            buf.writeInt(dto.y2);
            buf.writeInt(dto.z2);
        }

        public static SelectionDto read(RegistryByteBuf buf) {
            return new SelectionDto(
                    buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readInt(),
                    buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readInt());
        }
    }

    public record GhostBlockDto(int x, int y, int z, DiffKind kind, String targetBlockId) {
        public static void write(RegistryByteBuf buf, GhostBlockDto dto) {
            buf.writeInt(dto.x);
            buf.writeInt(dto.y);
            buf.writeInt(dto.z);
            buf.writeEnumConstant(dto.kind);
            buf.writeString(dto.targetBlockId, 128);
        }

        public static GhostBlockDto read(RegistryByteBuf buf) {
            return new GhostBlockDto(
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readEnumConstant(DiffKind.class),
                    buf.readString(128));
        }
    }

    public record RestorePreviewDto(
            String targetId,
            long targetSequence,
            String areaSummary,
            boolean noOp,
            long added,
            long removed,
            long modified,
            long beAdded,
            long beRemoved,
            long beModified,
            int chunksChanged,
            int plannedOps,
            int skippedUnloadedChunks,
            boolean truncatedGhosts,
            List<GhostBlockDto> ghostBlocks) {

        public static RestorePreviewDto fromPreview(RestorePreview preview, long targetSequence, WorldDiff diff) {
            DiffStats stats = preview.stats();
            List<GhostBlockDto> ghosts = new ArrayList<>();
            boolean truncated = false;
            outer:
            for (ChunkDiff chunk : diff.chunks().values()) {
                for (BlockDiff bd : chunk.blocks()) {
                    if (ghosts.size() >= MAX_GHOST_BLOCKS) {
                        truncated = true;
                        break outer;
                    }
                    BlockKey targetKey = bd.after();
                    ghosts.add(new GhostBlockDto(bd.x(), bd.y(), bd.z(), bd.kind(), targetKey.blockId()));
                }
            }
            return new RestorePreviewDto(
                    preview.targetId().toString(),
                    targetSequence,
                    preview.area().summary(),
                    preview.isNoOp(),
                    stats.added(),
                    stats.removed(),
                    stats.modified(),
                    stats.blockEntitiesAdded(),
                    stats.blockEntitiesRemoved(),
                    stats.blockEntitiesModified(),
                    stats.chunksChanged(),
                    preview.plan().ops().size(),
                    preview.plan().skippedChunks().size(),
                    truncated,
                    List.copyOf(ghosts));
        }

        public static void write(RegistryByteBuf buf, RestorePreviewDto dto) {
            buf.writeString(dto.targetId, 64);
            buf.writeVarLong(dto.targetSequence);
            buf.writeString(dto.areaSummary, 256);
            buf.writeBoolean(dto.noOp);
            buf.writeVarLong(dto.added);
            buf.writeVarLong(dto.removed);
            buf.writeVarLong(dto.modified);
            buf.writeVarLong(dto.beAdded);
            buf.writeVarLong(dto.beRemoved);
            buf.writeVarLong(dto.beModified);
            buf.writeVarInt(dto.chunksChanged);
            buf.writeVarInt(dto.plannedOps);
            buf.writeVarInt(dto.skippedUnloadedChunks);
            buf.writeBoolean(dto.truncatedGhosts);
            buf.writeVarInt(dto.ghostBlocks.size());
            for (GhostBlockDto g : dto.ghostBlocks) {
                GhostBlockDto.write(buf, g);
            }
        }

        public static RestorePreviewDto read(RegistryByteBuf buf) {
            String targetId = buf.readString(64);
            long targetSequence = buf.readVarLong();
            String areaSummary = buf.readString(256);
            boolean noOp = buf.readBoolean();
            long added = buf.readVarLong();
            long removed = buf.readVarLong();
            long modified = buf.readVarLong();
            long beAdded = buf.readVarLong();
            long beRemoved = buf.readVarLong();
            long beModified = buf.readVarLong();
            int chunksChanged = buf.readVarInt();
            int plannedOps = buf.readVarInt();
            int skippedUnloadedChunks = buf.readVarInt();
            boolean truncatedGhosts = buf.readBoolean();
            int count = Math.min(MAX_GHOST_BLOCKS, buf.readVarInt());
            List<GhostBlockDto> ghosts = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                ghosts.add(GhostBlockDto.read(buf));
            }
            return new RestorePreviewDto(targetId, targetSequence, areaSummary, noOp,
                    added, removed, modified, beAdded, beRemoved, beModified,
                    chunksChanged, plannedOps, skippedUnloadedChunks, truncatedGhosts, List.copyOf(ghosts));
        }
    }

    public record TimelineStateDto(
            String dimensionId,
            boolean canManage,
            boolean trackingActive,
            AreaDto area,
            SelectionDto selection,
            TimerStatus timerStatus,
            long millisUntilNext,
            boolean autoEnabled,
            long intervalMillis,
            boolean saveOnWorldExit,
            boolean saveOnDisconnect,
            int trackedLoadedChunks,
            int uncoveredChunks,
            long pendingChanges,
            boolean capturing,
            int captureDone,
            int captureTotal,
            long totalDiskBytes,
            long maxStorageBytes,
            int maxSnapshots,
            long maxAgeMillis,
            List<SnapshotEntryDto> snapshots,
            List<String> exportFiles) {

        public static TimelineStateDto build(
                String dimensionId,
                boolean canManage,
                Optional<EngineStatus> statusOpt,
                ScheduleConfig schedule,
                RetentionPolicy retention,
                CuboidSelection selection,
                Optional<DimensionRepository> repoOpt,
                List<String> exportFiles) {
            boolean active = statusOpt.map(EngineStatus::active).orElse(false);
            AreaDto areaDto = AreaDto.fromArea(statusOpt.flatMap(EngineStatus::area));
            SelectionDto selDto = SelectionDto.fromSelection(selection);
            TimerStatus timer = statusOpt.map(EngineStatus::timerStatus).orElse(TimerStatus.DISABLED);
            long nextMillis = statusOpt.flatMap(s -> s.millisUntilNext().isPresent()
                    ? Optional.of(s.millisUntilNext().getAsLong()) : Optional.empty()).orElse(-1L);
            int trackedChunks = statusOpt.map(EngineStatus::trackedLoadedChunks).orElse(0);
            int uncovered = statusOpt.map(EngineStatus::uncoveredChunks).orElse(0);
            long pending = statusOpt.map(EngineStatus::pendingChanges).orElse(0L);
            boolean capturing = statusOpt.map(EngineStatus::capturing).orElse(false);
            int capDone = statusOpt.map(EngineStatus::captureDone).orElse(0);
            int capTotal = statusOpt.map(EngineStatus::captureTotal).orElse(0);
            long diskBytes = repoOpt.map(DimensionRepository::totalSizeBytes).orElse(0L);
            List<SnapshotEntryDto> entries = new ArrayList<>();
            if (repoOpt.isPresent()) {
                List<SnapshotRecord> list = repoOpt.get().list();
                int start = Math.max(0, list.size() - 250);
                for (int i = list.size() - 1; i >= start; i--) {
                    entries.add(SnapshotEntryDto.fromRecord(list.get(i)));
                }
            }
            return new TimelineStateDto(
                    dimensionId,
                    canManage,
                    active,
                    areaDto,
                    selDto,
                    timer,
                    nextMillis,
                    schedule.autoEnabled(),
                    schedule.intervalMillis(),
                    schedule.saveOnWorldExit(),
                    schedule.saveOnDisconnect(),
                    trackedChunks,
                    uncovered,
                    pending,
                    capturing,
                    capDone,
                    capTotal,
                    diskBytes,
                    retention.maxStorageBytes(),
                    retention.maxSnapshots(),
                    retention.maxAgeMillis(),
                    List.copyOf(entries),
                    List.copyOf(exportFiles));
        }

        public static void write(RegistryByteBuf buf, TimelineStateDto dto) {
            buf.writeString(dto.dimensionId, 128);
            buf.writeBoolean(dto.canManage);
            buf.writeBoolean(dto.trackingActive);
            AreaDto.write(buf, dto.area);
            SelectionDto.write(buf, dto.selection);
            buf.writeEnumConstant(dto.timerStatus);
            buf.writeLong(dto.millisUntilNext);
            buf.writeBoolean(dto.autoEnabled);
            buf.writeLong(dto.intervalMillis);
            buf.writeBoolean(dto.saveOnWorldExit);
            buf.writeBoolean(dto.saveOnDisconnect);
            buf.writeVarInt(dto.trackedLoadedChunks);
            buf.writeVarInt(dto.uncoveredChunks);
            buf.writeVarLong(dto.pendingChanges);
            buf.writeBoolean(dto.capturing);
            buf.writeVarInt(dto.captureDone);
            buf.writeVarInt(dto.captureTotal);
            buf.writeLong(dto.totalDiskBytes);
            buf.writeLong(dto.maxStorageBytes);
            buf.writeVarInt(dto.maxSnapshots);
            buf.writeLong(dto.maxAgeMillis);
            buf.writeVarInt(dto.snapshots.size());
            for (SnapshotEntryDto entry : dto.snapshots) {
                SnapshotEntryDto.write(buf, entry);
            }
            buf.writeVarInt(dto.exportFiles.size());
            for (String file : dto.exportFiles) {
                buf.writeString(file, 128);
            }
        }

        public static TimelineStateDto read(RegistryByteBuf buf) {
            String dim = buf.readString(128);
            boolean canManage = buf.readBoolean();
            boolean active = buf.readBoolean();
            AreaDto area = AreaDto.read(buf);
            SelectionDto sel = SelectionDto.read(buf);
            TimerStatus timer = buf.readEnumConstant(TimerStatus.class);
            long nextMillis = buf.readLong();
            boolean autoEnabled = buf.readBoolean();
            long intervalMillis = buf.readLong();
            boolean saveOnExit = buf.readBoolean();
            boolean saveOnDisconnect = buf.readBoolean();
            int trackedChunks = buf.readVarInt();
            int uncovered = buf.readVarInt();
            long pending = buf.readVarLong();
            boolean capturing = buf.readBoolean();
            int capDone = buf.readVarInt();
            int capTotal = buf.readVarInt();
            long diskBytes = buf.readLong();
            long maxBytes = buf.readLong();
            int maxSnaps = buf.readVarInt();
            long maxAge = buf.readLong();
            int snapCount = Math.min(500, buf.readVarInt());
            List<SnapshotEntryDto> snaps = new ArrayList<>(snapCount);
            for (int i = 0; i < snapCount; i++) {
                snaps.add(SnapshotEntryDto.read(buf));
            }
            int fileCount = Math.min(200, buf.readVarInt());
            List<String> files = new ArrayList<>(fileCount);
            for (int i = 0; i < fileCount; i++) {
                files.add(buf.readString(128));
            }
            return new TimelineStateDto(dim, canManage, active, area, sel, timer, nextMillis,
                    autoEnabled, intervalMillis, saveOnExit, saveOnDisconnect, trackedChunks, uncovered,
                    pending, capturing, capDone, capTotal, diskBytes, maxBytes, maxSnaps, maxAge,
                    List.copyOf(snaps), List.copyOf(files));
        }
    }

    public static <T> PacketCodec<RegistryByteBuf, T> codec(
            net.minecraft.network.codec.PacketEncoder<RegistryByteBuf, T> encoder,
            net.minecraft.network.codec.PacketDecoder<RegistryByteBuf, T> decoder) {
        return PacketCodec.of((value, buf) -> encoder.encode(buf, value), decoder);
    }
}
