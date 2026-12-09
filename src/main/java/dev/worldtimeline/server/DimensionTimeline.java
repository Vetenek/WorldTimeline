package dev.worldtimeline.server;

import dev.worldtimeline.core.area.EntireDimensionArea;
import dev.worldtimeline.core.area.PlayerRadiusArea;
import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.config.TrackingConfig;
import dev.worldtimeline.core.config.TrackingConfigStore;
import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotType;
import dev.worldtimeline.core.restore.RestoreApplyResult;
import dev.worldtimeline.core.restore.RestorePlan;
import dev.worldtimeline.core.restore.RestorePlanner;
import dev.worldtimeline.core.restore.RestorePreview;
import dev.worldtimeline.core.restore.SnapshotChain;
import dev.worldtimeline.core.schedule.MonotonicClock;
import dev.worldtimeline.core.schedule.ScheduleConfig;
import dev.worldtimeline.core.storage.DimensionRepository;
import dev.worldtimeline.core.storage.RetentionPolicy;
import dev.worldtimeline.core.storage.RetentionPolicyStore;
import dev.worldtimeline.core.storage.RetentionReport;
import dev.worldtimeline.core.storage.SnapshotArchive;
import dev.worldtimeline.core.storage.SnapshotRecord;
import dev.worldtimeline.core.track.LoadedChunkIndex;
import dev.worldtimeline.core.track.RequestResult;
import dev.worldtimeline.core.track.SnapshotListener;
import dev.worldtimeline.core.track.SnapshotWriteQueue;
import dev.worldtimeline.core.track.Suppression;
import dev.worldtimeline.core.track.TrackerSettings;
import dev.worldtimeline.core.track.TrackingEngine;
import dev.worldtimeline.network.TimelineNetworkServer;
import dev.worldtimeline.platform.MinecraftWorldAdapter;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

public final class DimensionTimeline implements SnapshotListener {
    private static final int FOLLOW_INTERVAL_TICKS = 10;
    private static final long PENDING_RESTORE_TTL_MILLIS = 120_000L;

    private record PendingRestore(RestorePreview preview, long expiresAtMillis) {
    }

    public record RestoreExecutionReport(
            SnapshotId targetId,
            SnapshotRecord preRestoreBackup,
            RestoreApplyResult applyResult,
            Optional<SnapshotRecord> restorationCheckpoint,
            Optional<String> checkpointWarning) {
    }

    private final ServerWorld world;
    private final TimelineService service;
    private final Path configPath;
    private final Path retentionPath;
    private final Path exportsDirectory;
    private final DimensionRepository repository;
    private final MinecraftWorldAdapter adapter;
    private final TrackingEngine engine;
    private final Map<String, PendingRestore> pendingRestores = new HashMap<>();
    private TrackingConfig config;
    private RetentionPolicy retentionPolicy;
    private boolean restoreInProgress;

    DimensionTimeline(ServerWorld world, LoadedChunkIndex index, TimelineService service, Path directory) throws IOException {
        this.world = world;
        this.service = service;
        this.configPath = directory.resolve(TrackingConfigStore.FILE_NAME);
        this.retentionPath = directory.resolve(RetentionPolicyStore.FILE_NAME);
        this.exportsDirectory = directory.resolve("exports");
        this.repository = DimensionRepository.open(directory);
        this.adapter = new MinecraftWorldAdapter(world);
        TrackerSettings settings = TrackerSettings.DEFAULT;
        String threadName = "WorldTimeline-writer-" + world.getRegistryKey().getValue().toString().replace(':', '-');
        SnapshotWriteQueue queue = new SnapshotWriteQueue(repository, settings.compression(), settings.writeQueueCapacity(), threadName);
        this.engine = new TrackingEngine(adapter, index, repository, queue, settings,
                MonotonicClock.SYSTEM, System::currentTimeMillis, world.getServer()::execute, this);
        this.config = TrackingConfigStore.load(configPath);
        this.retentionPolicy = RetentionPolicyStore.load(retentionPath);
        this.engine.configureSchedule(config.schedule());
        config.area().ifPresent(engine::activate);
        for (String note : repository.recoveryNotes()) {
            service.log(world, "Repository recovery: " + note);
        }
    }

    public ServerWorld world() {
        return world;
    }

    public TrackingEngine engine() {
        return engine;
    }

    public DimensionRepository repository() {
        return repository;
    }

    public TrackingConfig config() {
        return config;
    }

    public RetentionPolicy retentionPolicy() {
        return retentionPolicy;
    }

    public Path exportsDirectory() {
        return exportsDirectory;
    }

    public void updateRetentionPolicy(RetentionPolicy policy) throws IOException {
        RetentionPolicyStore.save(retentionPath, policy);
        this.retentionPolicy = policy;
    }

    public RetentionReport previewCleanup(boolean forceManual) {
        return repository.previewRetention(retentionPolicy, System.currentTimeMillis(), forceManual);
    }

    public RetentionReport cleanup(boolean forceManual) throws IOException {
        Set<SnapshotId> pinned = forceManual ? Set.of() : engine.pinnedSnapshots();
        RetentionReport report = repository.applyRetention(retentionPolicy, System.currentTimeMillis(), forceManual, pinned);
        if (report.deletedCount() > 0) {
            engine.resyncChain();
        }
        return report;
    }

    public CompletableFuture<SnapshotArchive.ExportResult> exportSnapshotAsync(String selector, String archiveName) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return exportSnapshot(selector, archiveName);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        });
    }

    public CompletableFuture<SnapshotArchive.ExportResult> exportAllAsync(String archiveName) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return exportAll(archiveName);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        });
    }

    public CompletableFuture<SnapshotArchive.ImportResult> importArchiveAsync(String archiveName) {
        Path archivePath;
        try {
            archivePath = resolveArchivePath(archiveName);
        } catch (IllegalArgumentException e) {
            return CompletableFuture.failedFuture(e);
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                return SnapshotArchive.importArchive(
                        repository,
                        archivePath,
                        TrackerSettings.DEFAULT.compression(),
                        Optional.of(adapter.dimensionId()));
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }).thenApplyAsync(result -> {
            if (!result.importedIds().isEmpty()) {
                engine.resyncChain();
            }
            return result;
        }, world.getServer()::execute);
    }

    public SnapshotArchive.ExportResult exportSnapshot(String selector, String archiveName) throws IOException {
        SnapshotRecord record = repository.resolve(selector)
                .orElseThrow(() -> new IllegalArgumentException("Unknown snapshot: " + selector));
        return SnapshotArchive.exportChain(repository, record.meta().id(), resolveArchivePath(archiveName));
    }

    public SnapshotArchive.ExportResult exportAll(String archiveName) throws IOException {
        return SnapshotArchive.exportAll(repository, resolveArchivePath(archiveName));
    }

    public SnapshotArchive.ImportResult importArchive(String archiveName) throws IOException {
        SnapshotArchive.ImportResult result = SnapshotArchive.importArchive(
                repository,
                resolveArchivePath(archiveName),
                TrackerSettings.DEFAULT.compression(),
                Optional.of(adapter.dimensionId()));
        if (!result.importedIds().isEmpty()) {
            engine.resyncChain();
        }
        return result;
    }

    public CompletableFuture<RestorePreview> previewRestore(String actorKey, String selector, Optional<TrackingArea> areaOverride) {
        SnapshotRecord target;
        try {
            target = repository.resolve(selector)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown snapshot: " + selector));
        } catch (IllegalArgumentException e) {
            return CompletableFuture.failedFuture(e);
        }
        TrackingArea scope = areaOverride.or(() -> config.area()).or(() -> engine.area()).orElse(EntireDimensionArea.INSTANCE);
        return CompletableFuture.supplyAsync(() -> {
            try {
                return SnapshotChain.reconstruct(repository, target.meta().id());
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }).thenApplyAsync(targetImage -> {
            RestorePreview preview = SnapshotChain.preview(targetImage, target.meta().id(), adapter, scope);
            if (preview.isNoOp()) {
                pendingRestores.remove(actorKey);
            } else {
                pendingRestores.put(actorKey, new PendingRestore(preview, System.currentTimeMillis() + PENDING_RESTORE_TTL_MILLIS));
            }
            return preview;
        }, world.getServer()::execute);
    }

    public boolean cancelRestore(String actorKey) {
        return pendingRestores.remove(actorKey) != null;
    }

    public CompletableFuture<RestoreExecutionReport> confirmRestore(String actorKey) {
        PendingRestore pending = pendingRestores.get(actorKey);
        if (pending == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("No pending restore. Run /worldtimeline restore preview <snapshot> first."));
        }
        if (System.currentTimeMillis() > pending.expiresAtMillis()) {
            pendingRestores.remove(actorKey);
            return CompletableFuture.failedFuture(new IllegalStateException("Restore preview expired. Run /worldtimeline restore preview <snapshot> again."));
        }
        if (restoreInProgress) {
            return CompletableFuture.failedFuture(new IllegalStateException("Another restore is already in progress."));
        }
        RestorePreview preview = pending.preview();
        RestorePlan initialPlan = RestorePlanner.plan(preview.targetImage(), adapter, preview.area());
        if (!initialPlan.fingerprint().equals(preview.fingerprint())) {
            pendingRestores.remove(actorKey);
            return CompletableFuture.failedFuture(new IllegalStateException("World changed since preview. Run /worldtimeline restore preview again."));
        }
        pendingRestores.remove(actorKey);
        restoreInProgress = true;
        Optional<CompletableFuture<SnapshotRecord>> backupFuture = engine.submitImmediateBase(
                SnapshotType.PRE_RESTORE_BACKUP,
                preview.area(),
                initialPlan.chunks(),
                "Pre-restore backup before " + preview.targetId());
        if (backupFuture.isEmpty()) {
            restoreInProgress = false;
            return CompletableFuture.failedFuture(new IllegalStateException("Cannot save pre-restore backup (no loaded chunks in restore area or writer busy)."));
        }
        return backupFuture.get().thenComposeAsync(backupRecord -> {
            RestorePlan verifiedPlan = RestorePlanner.plan(preview.targetImage(), adapter, preview.area());
            if (!verifiedPlan.fingerprint().equals(preview.fingerprint())) {
                throw new IllegalStateException("World changed while saving pre-restore backup; restore aborted.");
            }
            RestoreApplyResult applyResult;
            try (Suppression ignored = engine.suppress()) {
                applyResult = adapter.apply(verifiedPlan);
            }
            engine.rescanLoaded();
            Optional<CompletableFuture<SnapshotRecord>> postFuture = engine.submitImmediateBase(
                    SnapshotType.RESTORATION_CHECKPOINT,
                    preview.area(),
                    verifiedPlan.chunks(),
                    "Restored to " + preview.targetId());
            if (postFuture.isEmpty()) {
                return CompletableFuture.completedFuture(new RestoreExecutionReport(
                        preview.targetId(),
                        backupRecord,
                        applyResult,
                        Optional.empty(),
                        Optional.of("Restoration checkpoint skipped (no loaded chunks or writer busy).")));
            }
            return postFuture.get().handle((checkpointRecord, error) -> {
                if (error != null) {
                    Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                    String message = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
                    return new RestoreExecutionReport(preview.targetId(), backupRecord, applyResult, Optional.empty(),
                            Optional.of("Restoration checkpoint failed: " + message));
                }
                return new RestoreExecutionReport(preview.targetId(), backupRecord, applyResult,
                        Optional.of(checkpointRecord), Optional.empty());
            });
        }, world.getServer()::execute).whenCompleteAsync((report, error) -> restoreInProgress = false, world.getServer()::execute);
    }

    private Path resolveArchivePath(String archiveName) {
        String trimmed = archiveName.trim();
        if (trimmed.isEmpty() || trimmed.contains("/") || trimmed.contains("\\") || trimmed.contains("..")) {
            throw new IllegalArgumentException("Invalid archive file name: " + archiveName);
        }
        String fileName = trimmed.endsWith(".zip") ? trimmed : trimmed + ".zip";
        Path root = exportsDirectory.toAbsolutePath().normalize();
        Path resolved = root.resolve(fileName).normalize();
        if (!resolved.startsWith(root) || !resolved.getParent().equals(root)) {
            throw new IllegalArgumentException("Invalid archive path: " + archiveName);
        }
        return resolved;
    }

    public void setArea(TrackingArea area, Optional<UUID> followPlayer) throws IOException {
        TrackingConfig updated = config.withArea(Optional.of(area)).withFollowPlayer(followPlayer);
        TrackingConfigStore.save(configPath, updated);
        config = updated;
        engine.activate(area);
    }

    public void stopTracking() throws IOException {
        TrackingConfig updated = config.withArea(Optional.empty());
        TrackingConfigStore.save(configPath, updated);
        config = updated;
        engine.deactivate();
    }

    public void updateSchedule(ScheduleConfig schedule) throws IOException {
        TrackingConfig updated = config.withSchedule(schedule);
        TrackingConfigStore.save(configPath, updated);
        config = updated;
        engine.configureSchedule(schedule);
    }

    public RequestResult snapshotNow(String description) {
        return engine.requestSnapshot(SnapshotType.MANUAL_CHECKPOINT, description);
    }

    void tick(int tickCounter) {
        engine.tick();
        if (tickCounter % FOLLOW_INTERVAL_TICKS == 0 && engine.area().orElse(null) instanceof PlayerRadiusArea radius && radius.follow()) {
            ServerPlayerEntity target = followTarget();
            if (target != null) {
                engine.updateFollowAnchor(target.getBlockX(), target.getBlockZ());
            }
        }
    }

    void onDisconnect() {
        engine.onPlayerDisconnect();
    }

    void shutdown() {
        engine.shutdown(true);
    }

    private ServerPlayerEntity followTarget() {
        List<ServerPlayerEntity> players = world.getPlayers();
        if (config.followPlayer().isPresent()) {
            for (ServerPlayerEntity player : players) {
                if (player.getUuid().equals(config.followPlayer().get())) {
                    return player;
                }
            }
            return null;
        }
        return players.isEmpty() ? null : players.get(0);
    }

    @Override
    public void completed(SnapshotType type, SnapshotRecord record) {
        String label = switch (type) {
            case AUTO_SNAPSHOT -> "Auto snapshot saved";
            case MANUAL_CHECKPOINT -> "Manual checkpoint saved";
            case PRE_RESTORE_BACKUP -> "Pre-restore backup saved";
            case RESTORATION_CHECKPOINT -> "Restoration checkpoint saved";
        };
        service.notifyPlayers(world, label + " (" + record.meta().kind().name().toLowerCase() + ", "
                + record.meta().changedBlocks() + " block changes, " + TimelineService.formatBytes(record.sizeBytes()) + ")",
                type != SnapshotType.AUTO_SNAPSHOT);
        TimelineNetworkServer.broadcastState(world);
        if (type != SnapshotType.PRE_RESTORE_BACKUP && !retentionPolicy.isUnlimited()) {
            Set<SnapshotId> pinned = new HashSet<>(engine.pinnedSnapshots());
            pinned.add(record.meta().id());
            RetentionPolicy policy = retentionPolicy;
            CompletableFuture.runAsync(() -> {
                try {
                    RetentionReport report = repository.applyRetention(policy, System.currentTimeMillis(), false, pinned);
                    if (report.deletedCount() > 0) {
                        world.getServer().execute(() -> {
                            engine.resyncChain();
                            service.log(world, "Retention cleaned up " + report.deletedCount()
                                    + " snapshot(s), freed " + TimelineService.formatBytes(report.bytesFreed()));
                        });
                    }
                } catch (IOException e) {
                    world.getServer().execute(() -> service.log(world, "Retention cleanup failed: " + e.getMessage()));
                }
            });
        }
    }

    @Override
    public void skipped(SnapshotType type, String reason) {
        service.notifyPlayers(world, "Snapshot skipped: " + reason, type != SnapshotType.AUTO_SNAPSHOT);
    }

    @Override
    public void failed(SnapshotType type, String reason) {
        service.notifyPlayers(world, "Snapshot failed: " + reason, true);
        service.log(world, "Snapshot failed: " + reason);
    }
}
