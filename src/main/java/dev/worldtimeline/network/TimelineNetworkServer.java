package dev.worldtimeline.network;

import dev.worldtimeline.core.area.ChunkSetArea;
import dev.worldtimeline.core.area.CuboidArea;
import dev.worldtimeline.core.area.CuboidSelection;
import dev.worldtimeline.core.area.EntireDimensionArea;
import dev.worldtimeline.core.area.PlayerRadiusArea;
import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.restore.DiffCalculator;
import dev.worldtimeline.core.restore.RestoreApplyResult;
import dev.worldtimeline.core.restore.WorldDiff;
import dev.worldtimeline.core.schedule.ScheduleConfig;
import dev.worldtimeline.core.storage.DimensionRepository;
import dev.worldtimeline.core.storage.RetentionPolicy;
import dev.worldtimeline.core.storage.RetentionReport;
import dev.worldtimeline.core.storage.SnapshotRecord;
import dev.worldtimeline.core.track.EngineStatus;
import dev.worldtimeline.core.track.RequestResult;
import dev.worldtimeline.platform.MinecraftWorldAdapter;
import dev.worldtimeline.server.AccessPolicy;
import dev.worldtimeline.server.DimensionTimeline;
import dev.worldtimeline.server.TimelineService;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

public final class TimelineNetworkServer {
    private static boolean registered;

    private TimelineNetworkServer() {
    }

    public static synchronized void register() {
        TimelinePackets.registerPayloads();
        if (registered) {
            return;
        }
        registered = true;
        ServerPlayNetworking.registerGlobalReceiver(TimelinePackets.RequestSyncC2SPayload.ID,
                (payload, context) -> context.server().execute(() -> sendStateTo(context.player())));
        ServerPlayNetworking.registerGlobalReceiver(TimelinePackets.ActionC2SPayload.ID,
                (payload, context) -> context.server().execute(() -> handleAction(context.player(), payload)));
    }

    public static void broadcastState(ServerWorld world) {
        for (ServerPlayerEntity player : world.getPlayers()) {
            sendStateTo(player);
        }
    }

    public static void sendStateTo(ServerPlayerEntity player) {
        Optional<TimelineService> serviceOpt = TimelineService.current();
        if (serviceOpt.isEmpty()) {
            return;
        }
        TimelineService service = serviceOpt.get();
        ServerWorld world = player.getServerWorld();
        boolean canManage = AccessPolicy.canManage(player.getCommandSource());
        Optional<DimensionTimeline> timelineOpt = service.timeline(world);
        CuboidSelection selection = service.selection(player.getUuid());
        String dimId = world.getRegistryKey().getValue().toString();

        Optional<EngineStatus> statusOpt = timelineOpt.map(t -> t.engine().status());
        ScheduleConfig schedule = timelineOpt.map(t -> t.config().schedule()).orElse(ScheduleConfig.DEFAULT);
        RetentionPolicy retention = timelineOpt.map(DimensionTimeline::retentionPolicy).orElse(RetentionPolicy.DEFAULT);
        Optional<DimensionRepository> repoOpt = timelineOpt.map(DimensionTimeline::repository);
        List<String> exports = timelineOpt.map(TimelineNetworkServer::listExports).orElse(List.of());

        TimelineDtos.TimelineStateDto dto = TimelineDtos.TimelineStateDto.build(
                dimId, canManage, statusOpt, schedule, retention, selection, repoOpt, exports);
        ServerPlayNetworking.send(player, new TimelinePackets.SyncStateS2CPayload(dto));
    }

    private static List<String> listExports(DimensionTimeline timeline) {
        Path dir = timeline.exportsDirectory();
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.zip")) {
            for (Path entry : stream) {
                names.add(entry.getFileName().toString());
            }
        } catch (IOException ignored) {
        }
        Collections.sort(names);
        return names;
    }

    private static void handleAction(ServerPlayerEntity player, TimelinePackets.ActionC2SPayload payload) {
        if (!AccessPolicy.canManage(player.getCommandSource())) {
            sendFeedback(player, false, "Permission denied (requires operator or host).", false);
            return;
        }
        Optional<TimelineService> serviceOpt = TimelineService.current();
        if (serviceOpt.isEmpty()) {
            sendFeedback(player, false, "WorldTimeline service is unavailable.", false);
            return;
        }
        TimelineService service = serviceOpt.get();
        ServerWorld world = player.getServerWorld();
        try {
            DimensionTimeline timeline = service.open(world);
            switch (payload.action()) {
                case SAVE_NOW -> {
                    String desc = payload.textArg();
                    if (desc.length() > 512) {
                        desc = desc.substring(0, 512);
                    }
                    RequestResult res = timeline.snapshotNow(desc);
                    switch (res) {
                        case ACCEPTED -> sendFeedback(player, true, "Manual checkpoint requested.", false);
                        case INACTIVE -> sendFeedback(player, false, "Tracking is inactive. Select an area first.", false);
                        case TOO_MANY_PENDING -> sendFeedback(player, false, "Snapshot queue is full; try again shortly.", false);
                    }
                }
                case STOP_TRACKING -> {
                    timeline.stopTracking();
                    sendFeedback(player, true, "Tracking stopped. Existing snapshots kept.", false);
                }
                case SET_AREA_ENTIRE -> {
                    timeline.setArea(EntireDimensionArea.INSTANCE, Optional.empty());
                    sendFeedback(player, true, "Area set: Entire dimension.", false);
                }
                case SET_AREA_RADIUS -> {
                    int radius = payload.intArg1();
                    boolean follow = payload.boolArg1();
                    PlayerRadiusArea area = new PlayerRadiusArea(radius, follow, player.getBlockX(), player.getBlockZ());
                    Optional<UUID> followUuid = follow ? Optional.of(player.getUuid()) : Optional.empty();
                    timeline.setArea(area, followUuid);
                    sendFeedback(player, true, "Area set: " + area.summary(), false);
                }
                case SET_AREA_CUBOID -> {
                    CuboidArea area = CuboidArea.between(
                            payload.intArg1(), payload.intArg2(), payload.intArg3(),
                            payload.intArg4(), payload.intArg5(), payload.intArg6());
                    timeline.setArea(area, Optional.empty());
                    sendFeedback(player, true, "Area set: " + area.summary(), false);
                }
                case SET_SELECTION_POS1 -> {
                    CuboidSelection sel = service.selection(player.getUuid());
                    sel.setFirst(player.getBlockX(), player.getBlockY(), player.getBlockZ());
                    sendFeedback(player, true, "Pos 1 set to " + player.getBlockX() + ", " + player.getBlockY() + ", " + player.getBlockZ(), false);
                }
                case SET_SELECTION_POS2 -> {
                    CuboidSelection sel = service.selection(player.getUuid());
                    sel.setSecond(player.getBlockX(), player.getBlockY(), player.getBlockZ());
                    sendFeedback(player, true, "Pos 2 set to " + player.getBlockX() + ", " + player.getBlockY() + ", " + player.getBlockZ(), false);
                }
                case CONFIRM_SELECTION -> {
                    CuboidSelection sel = service.selection(player.getUuid());
                    CuboidArea area = sel.toArea().orElseThrow(() -> new IllegalArgumentException("Set both Pos 1 and Pos 2 first."));
                    timeline.setArea(area, Optional.empty());
                    sendFeedback(player, true, "Cuboid area confirmed: " + area.summary(), false);
                }
                case CLEAR_SELECTION -> {
                    service.selection(player.getUuid()).clear();
                    sendFeedback(player, true, "Selection corners cleared.", false);
                }
                case CHUNKS_ADD_HERE, CHUNKS_REMOVE_HERE -> {
                    ChunkKey key = ChunkKey.ofBlock(player.getBlockX(), player.getBlockZ());
                    ChunkSetArea current = timeline.engine().area()
                            .filter(ChunkSetArea.class::isInstance)
                            .map(ChunkSetArea.class::cast)
                            .orElse(ChunkSetArea.EMPTY);
                    ChunkSetArea updated = payload.action() == TimelinePackets.ActionType.CHUNKS_ADD_HERE
                            ? current.with(Set.of(key))
                            : current.without(Set.of(key));
                    timeline.setArea(updated, Optional.empty());
                    sendFeedback(player, true, "Chunk set updated (" + updated.chunks().size() + " chunks).", false);
                }
                case CHUNKS_RESET -> {
                    timeline.setArea(ChunkSetArea.EMPTY, Optional.empty());
                    sendFeedback(player, true, "Chunk set reset to 0 chunks.", false);
                }
                case AUTO_ENABLE -> {
                    timeline.updateSchedule(timeline.config().schedule().withAutoEnabled(true));
                    sendFeedback(player, true, "Auto-saving enabled.", false);
                }
                case AUTO_DISABLE -> {
                    timeline.updateSchedule(timeline.config().schedule().withAutoEnabled(false));
                    sendFeedback(player, true, "Auto-saving disabled.", false);
                }
                case AUTO_PAUSE -> {
                    timeline.engine().pauseAuto();
                    sendFeedback(player, true, "Auto-saving paused.", false);
                }
                case AUTO_RESUME -> {
                    timeline.engine().resumeAuto();
                    sendFeedback(player, true, "Auto-saving resumed.", false);
                }
                case SET_INTERVAL -> {
                    timeline.updateSchedule(timeline.config().schedule().withInterval(payload.longArg1()));
                    sendFeedback(player, true, "Auto-save interval updated.", false);
                }
                case SET_TRIGGERS -> {
                    ScheduleConfig next = timeline.config().schedule()
                            .withSaveOnWorldExit(payload.boolArg1())
                            .withSaveOnDisconnect(payload.boolArg2());
                    timeline.updateSchedule(next);
                    sendFeedback(player, true, "Lifecycle triggers updated.", false);
                }
                case SET_RETENTION -> {
                    RetentionPolicy next = new RetentionPolicy(payload.longArg1(), payload.intArg1(), payload.longArg2());
                    timeline.updateRetentionPolicy(next);
                    sendFeedback(player, true, "Retention policy saved.", false);
                }
                case CLEANUP_PREVIEW, CLEANUP_RUN, CLEANUP_FORCE -> {
                    boolean previewOnly = payload.action() == TimelinePackets.ActionType.CLEANUP_PREVIEW;
                    boolean force = payload.action() == TimelinePackets.ActionType.CLEANUP_FORCE;
                    RetentionReport report = previewOnly ? timeline.previewCleanup(force) : timeline.cleanup(force);
                    String verb = previewOnly ? "Preview: would delete " : "Deleted ";
                    sendFeedback(player, true, verb + report.deletedCount() + " snapshot(s), freeing "
                            + TimelineService.formatBytes(report.bytesFreed()) + ".", false);
                }
                case RESTORE_PREVIEW -> {
                    String selector = payload.textArg();
                    Optional<TrackingArea> override = payload.boolArg1()
                            ? Optional.of(EntireDimensionArea.INSTANCE)
                            : Optional.empty();
                    long seq = timeline.repository().resolve(selector).map(r -> r.meta().sequence()).orElse(-1L);
                    MinecraftWorldAdapter liveAdapter = new MinecraftWorldAdapter(world);
                    timeline.previewRestore(player.getUuid().toString(), selector, override)
                            .whenCompleteAsync((preview, error) -> {
                                if (error != null) {
                                    sendFeedback(player, false, rootMessage(error), false);
                                    return;
                                }
                                WorldDiff diff = DiffCalculator.diff(preview.targetImage(), liveAdapter, preview.area()).reverse();
                                TimelineDtos.RestorePreviewDto previewDto =
                                        TimelineDtos.RestorePreviewDto.fromPreview(preview, seq, diff);
                                ServerPlayNetworking.send(player, new TimelinePackets.RestorePreviewS2CPayload(previewDto));
                            }, world.getServer()::execute);
                }
                case RESTORE_CONFIRM -> {
                    timeline.confirmRestore(player.getUuid().toString()).whenCompleteAsync((report, error) -> {
                        if (error != null) {
                            sendFeedback(player, false, "Restore failed: " + rootMessage(error), true);
                            return;
                        }
                        RestoreApplyResult res = report.applyResult();
                        sendFeedback(player, true, "Restored " + res.appliedOps() + "/" + res.totalOps()
                                + " ops (backup #" + report.preRestoreBackup().meta().sequence() + ").", true);
                        sendStateTo(player);
                    }, world.getServer()::execute);
                }
                case RESTORE_CANCEL -> {
                    timeline.cancelRestore(player.getUuid().toString());
                    sendFeedback(player, true, "Pending restore cancelled.", true);
                }
                case EXPORT_SNAPSHOT -> {
                    timeline.exportSnapshotAsync(payload.textArg(), payload.secondaryTextArg())
                            .whenCompleteAsync((res, error) -> {
                                if (error != null) {
                                    sendFeedback(player, false, "Export failed: " + rootMessage(error), false);
                                } else {
                                    sendFeedback(player, true, "Exported " + res.exportedIds().size()
                                            + " snapshot(s) to " + res.archiveFile().getFileName(), false);
                                    sendStateTo(player);
                                }
                            }, world.getServer()::execute);
                }
                case EXPORT_ALL -> {
                    timeline.exportAllAsync(payload.secondaryTextArg())
                            .whenCompleteAsync((res, error) -> {
                                if (error != null) {
                                    sendFeedback(player, false, "Export failed: " + rootMessage(error), false);
                                } else {
                                    sendFeedback(player, true, "Exported all (" + res.exportedIds().size()
                                            + ") snapshots to " + res.archiveFile().getFileName(), false);
                                    sendStateTo(player);
                                }
                            }, world.getServer()::execute);
                }
                case IMPORT_ARCHIVE -> {
                    timeline.importArchiveAsync(payload.secondaryTextArg())
                            .whenCompleteAsync((res, error) -> {
                                if (error != null) {
                                    sendFeedback(player, false, "Import failed: " + rootMessage(error), false);
                                } else {
                                    sendFeedback(player, true, "Imported " + res.importedIds().size()
                                            + " snapshot(s) (" + res.skippedIds().size() + " skipped).", false);
                                    sendStateTo(player);
                                }
                            }, world.getServer()::execute);
                }
            }
            sendStateTo(player);
        } catch (IllegalArgumentException | IllegalStateException | IOException e) {
            sendFeedback(player, false, e.getMessage(), false);
        }
    }

    private static void sendFeedback(ServerPlayerEntity player, boolean success, String message, boolean clearPreview) {
        ServerPlayNetworking.send(player, new TimelinePackets.ActionFeedbackS2CPayload(success, message, clearPreview));
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }
}
