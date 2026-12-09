package dev.worldtimeline.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.worldtimeline.core.area.ChunkSetArea;
import dev.worldtimeline.core.area.CuboidArea;
import dev.worldtimeline.core.area.CuboidSelection;
import dev.worldtimeline.core.area.EntireDimensionArea;
import dev.worldtimeline.core.area.PlayerRadiusArea;
import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.SnapshotMeta;
import dev.worldtimeline.core.restore.DiffStats;
import dev.worldtimeline.core.restore.RestoreApplyResult;
import dev.worldtimeline.core.restore.RestoreFailure;
import dev.worldtimeline.core.restore.RestorePreview;
import dev.worldtimeline.core.schedule.DurationParser;
import dev.worldtimeline.core.schedule.ScheduleConfig;
import dev.worldtimeline.core.storage.RetentionPolicy;
import dev.worldtimeline.core.storage.RetentionReport;
import dev.worldtimeline.core.storage.SnapshotArchive;
import dev.worldtimeline.core.storage.SnapshotRecord;
import dev.worldtimeline.core.track.EngineStatus;
import dev.worldtimeline.core.track.RequestResult;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

public final class TimelineCommands {
    private TimelineCommands() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        LiteralArgumentBuilder<ServerCommandSource> root = CommandManager.literal("worldtimeline")
                .requires(AccessPolicy::canManage)
                .then(CommandManager.literal("status").executes(TimelineCommands::status))
                .then(CommandManager.literal("save")
                        .executes(context -> save(context, ""))
                        .then(CommandManager.argument("description", StringArgumentType.greedyString())
                                .executes(context -> save(context, StringArgumentType.getString(context, "description")))))
                .then(CommandManager.literal("stop").executes(TimelineCommands::stop))
                .then(autoCommands())
                .then(CommandManager.literal("interval")
                        .then(CommandManager.argument("duration", StringArgumentType.word()).executes(TimelineCommands::interval)))
                .then(CommandManager.literal("triggers")
                        .then(CommandManager.literal("exit")
                                .then(CommandManager.argument("enabled", BoolArgumentType.bool())
                                        .executes(context -> trigger(context, true))))
                        .then(CommandManager.literal("disconnect")
                                .then(CommandManager.argument("enabled", BoolArgumentType.bool())
                                        .executes(context -> trigger(context, false)))))
                .then(areaCommands())
                .then(CommandManager.literal("list")
                        .executes(context -> listSnapshots(context, 10))
                        .then(CommandManager.argument("limit", IntegerArgumentType.integer(1, 100))
                                .executes(context -> listSnapshots(context, IntegerArgumentType.getInteger(context, "limit")))))
                .then(restoreCommands())
                .then(cleanupCommands())
                .then(retentionCommands())
                .then(exportCommands())
                .then(CommandManager.literal("import")
                        .then(CommandManager.argument("archive", StringArgumentType.word())
                                .executes(TimelineCommands::importArchive)));
        dispatcher.register(root);
        dispatcher.register(CommandManager.literal("wt").requires(AccessPolicy::canManage).redirect(dispatcher.getRoot().getChild("worldtimeline")));
    }

    private static LiteralArgumentBuilder<ServerCommandSource> autoCommands() {
        return CommandManager.literal("auto")
                .then(CommandManager.literal("enable").executes(context -> autoToggle(context, true)))
                .then(CommandManager.literal("disable").executes(context -> autoToggle(context, false)))
                .then(CommandManager.literal("pause").executes(context -> autoPause(context, true)))
                .then(CommandManager.literal("resume").executes(context -> autoPause(context, false)));
    }

    private static LiteralArgumentBuilder<ServerCommandSource> areaCommands() {
        return CommandManager.literal("area")
                .then(CommandManager.literal("entire").executes(context -> setArea(context, source -> EntireDimensionArea.INSTANCE, false)))
                .then(CommandManager.literal("radius")
                        .then(CommandManager.argument("blocks", IntegerArgumentType.integer(PlayerRadiusArea.MIN_RADIUS, PlayerRadiusArea.MAX_RADIUS))
                                .executes(context -> radius(context, false))
                                .then(CommandManager.literal("follow").executes(context -> radius(context, true)))))
                .then(CommandManager.literal("cuboid")
                        .then(CommandManager.argument("x1", IntegerArgumentType.integer())
                                .then(CommandManager.argument("y1", IntegerArgumentType.integer())
                                        .then(CommandManager.argument("z1", IntegerArgumentType.integer())
                                                .then(CommandManager.argument("x2", IntegerArgumentType.integer())
                                                        .then(CommandManager.argument("y2", IntegerArgumentType.integer())
                                                                .then(CommandManager.argument("z2", IntegerArgumentType.integer())
                                                                        .executes(TimelineCommands::cuboid))))))))
                .then(CommandManager.literal("pos1").executes(context -> corner(context, true)))
                .then(CommandManager.literal("pos2").executes(context -> corner(context, false)))
                .then(CommandManager.literal("confirm").executes(TimelineCommands::confirmSelection))
                .then(CommandManager.literal("clear").executes(TimelineCommands::clearSelection))
                .then(CommandManager.literal("chunks")
                        .then(CommandManager.literal("here").executes(context -> chunkHere(context, true)))
                        .then(CommandManager.literal("unhere").executes(context -> chunkHere(context, false)))
                        .then(CommandManager.literal("add")
                                .then(CommandManager.argument("cx", IntegerArgumentType.integer())
                                        .then(CommandManager.argument("cz", IntegerArgumentType.integer())
                                                .executes(context -> chunkAt(context, true)))))
                        .then(CommandManager.literal("remove")
                                .then(CommandManager.argument("cx", IntegerArgumentType.integer())
                                        .then(CommandManager.argument("cz", IntegerArgumentType.integer())
                                                .executes(context -> chunkAt(context, false)))))
                        .then(CommandManager.literal("reset").executes(context -> setArea(context, source -> ChunkSetArea.EMPTY, false))));
    }

    private static LiteralArgumentBuilder<ServerCommandSource> restoreCommands() {
        return CommandManager.literal("restore")
                .then(CommandManager.literal("confirm").executes(TimelineCommands::restoreConfirm))
                .then(CommandManager.literal("cancel").executes(TimelineCommands::restoreCancel))
                .then(CommandManager.literal("preview")
                        .then(CommandManager.argument("snapshot", StringArgumentType.word())
                                .executes(context -> restorePreview(context, Optional.empty()))
                                .then(CommandManager.literal("entire")
                                        .executes(context -> restorePreview(context, Optional.of(EntireDimensionArea.INSTANCE))))
                                .then(CommandManager.literal("cuboid")
                                        .then(CommandManager.argument("x1", IntegerArgumentType.integer())
                                                .then(CommandManager.argument("y1", IntegerArgumentType.integer())
                                                        .then(CommandManager.argument("z1", IntegerArgumentType.integer())
                                                                .then(CommandManager.argument("x2", IntegerArgumentType.integer())
                                                                        .then(CommandManager.argument("y2", IntegerArgumentType.integer())
                                                                                .then(CommandManager.argument("z2", IntegerArgumentType.integer())
                                                                                        .executes(context -> restorePreview(context, Optional.of(CuboidArea.between(
                                                                                                IntegerArgumentType.getInteger(context, "x1"),
                                                                                                IntegerArgumentType.getInteger(context, "y1"),
                                                                                                IntegerArgumentType.getInteger(context, "z1"),
                                                                                                IntegerArgumentType.getInteger(context, "x2"),
                                                                                                IntegerArgumentType.getInteger(context, "y2"),
                                                                                                IntegerArgumentType.getInteger(context, "z2"))))))))))))))
                .then(CommandManager.argument("snapshot", StringArgumentType.word())
                        .executes(context -> restorePreview(context, Optional.empty())));
    }

    private static LiteralArgumentBuilder<ServerCommandSource> cleanupCommands() {
        return CommandManager.literal("cleanup")
                .executes(context -> cleanup(context, false, false))
                .then(CommandManager.literal("preview").executes(context -> cleanup(context, false, true)))
                .then(CommandManager.literal("force").executes(context -> cleanup(context, true, false)));
    }

    private static LiteralArgumentBuilder<ServerCommandSource> retentionCommands() {
        return CommandManager.literal("retention")
                .then(CommandManager.literal("status").executes(TimelineCommands::retentionStatus))
                .then(CommandManager.literal("max-size")
                        .then(CommandManager.argument("size", StringArgumentType.word())
                                .executes(TimelineCommands::retentionMaxSize)))
                .then(CommandManager.literal("max-count")
                        .then(CommandManager.argument("count", IntegerArgumentType.integer(0, 100_000))
                                .executes(TimelineCommands::retentionMaxCount)))
                .then(CommandManager.literal("max-age")
                        .then(CommandManager.argument("duration", StringArgumentType.word())
                                .executes(TimelineCommands::retentionMaxAge)));
    }

    private static LiteralArgumentBuilder<ServerCommandSource> exportCommands() {
        return CommandManager.literal("export")
                .then(CommandManager.literal("all")
                        .then(CommandManager.argument("archive", StringArgumentType.word())
                                .executes(context -> exportSnapshots(context, true))))
                .then(CommandManager.argument("snapshot", StringArgumentType.word())
                        .then(CommandManager.argument("archive", StringArgumentType.word())
                                .executes(context -> exportSnapshots(context, false))));
    }

    private static int status(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        Optional<DimensionTimeline> timeline = TimelineService.current().flatMap(service -> service.timeline(source.getWorld()));
        if (timeline.isEmpty()) {
            reply(source, "Not tracking this dimension. Use /worldtimeline area ... to start.");
            return 1;
        }
        EngineStatus status = timeline.get().engine().status();
        reply(source, "Area: " + status.area().map(TrackingArea::summary).orElse("none (tracking stopped)"));
        reply(source, "Auto-save: " + status.timerStatus().name().toLowerCase() + status.millisUntilNext()
                .stream().mapToObj(millis -> ", next in " + DurationParser.format(millis)).findFirst().orElse(""));
        reply(source, "Tracked loaded chunks: " + status.trackedLoadedChunks() + ", pending changes: " + status.pendingChanges()
                + (status.uncoveredChunks() > 0 ? ", chunks awaiting full checkpoint: " + status.uncoveredChunks() : ""));
        if (status.capturing()) {
            reply(source, "Capturing full checkpoint: " + status.captureDone() + "/" + status.captureTotal() + " chunks");
        }
        reply(source, "Stored snapshots: " + timeline.get().repository().list().size()
                + ", disk usage: " + TimelineService.formatBytes(timeline.get().repository().totalSizeBytes()));
        status.lastSnapshot().ifPresent(record -> reply(source, "Last snapshot: " + record.meta().type().name().toLowerCase()
                + " at " + java.time.Instant.ofEpochMilli(record.meta().createdAtEpochMillis())));
        return 1;
    }

    private static int listSnapshots(CommandContext<ServerCommandSource> context, int limit) {
        return withTimeline(context, timeline -> {
            List<SnapshotRecord> records = timeline.repository().list();
            if (records.isEmpty()) {
                return "No snapshots stored for this dimension.";
            }
            int from = Math.max(0, records.size() - limit);
            reply(context.getSource(), "Showing " + (records.size() - from) + " of " + records.size() + " snapshot(s):");
            for (int i = records.size() - 1; i >= from; i--) {
                SnapshotRecord record = records.get(i);
                SnapshotMeta meta = record.meta();
                String shortId = meta.id().toString().substring(0, 8);
                String desc = meta.description().isEmpty() ? "" : " - " + meta.description();
                reply(context.getSource(), "#" + meta.sequence() + " [" + shortId + "] "
                        + meta.type().name().toLowerCase(Locale.ROOT) + " (" + meta.kind().name().toLowerCase(Locale.ROOT) + ") "
                        + Instant.ofEpochMilli(meta.createdAtEpochMillis())
                        + ", " + meta.changedBlocks() + " blocks, " + TimelineService.formatBytes(record.sizeBytes()) + desc);
            }
            return "Use /worldtimeline restore preview <seq|id> to preview a restore.";
        });
    }

    private static int restorePreview(CommandContext<ServerCommandSource> context, Optional<TrackingArea> areaOverride) {
        ServerCommandSource source = context.getSource();
        Optional<TimelineService> service = TimelineService.current();
        if (service.isEmpty()) {
            return fail(source, "WorldTimeline is not running.");
        }
        String selector = StringArgumentType.getString(context, "snapshot");
        try {
            DimensionTimeline timeline = service.get().open(source.getWorld());
            String actor = actorKey(source);
            reply(source, "Computing restore preview for snapshot " + selector + "...");
            timeline.previewRestore(actor, selector, areaOverride).whenComplete((preview, error) -> {
                if (error != null) {
                    fail(source, rootMessage(error));
                    return;
                }
                sendPreview(source, preview);
            });
            return 1;
        } catch (IllegalArgumentException | IOException e) {
            return fail(source, e.getMessage());
        }
    }

    private static void sendPreview(ServerCommandSource source, RestorePreview preview) {
        if (preview.isNoOp()) {
            reply(source, "World already matches snapshot " + preview.targetId() + " within " + preview.area().summary() + ".");
            return;
        }
        DiffStats stats = preview.stats();
        reply(source, "Restore preview for " + preview.targetId() + " (" + preview.area().summary() + "):");
        reply(source, "Chunks changed: " + stats.chunksChanged()
                + ", blocks +" + stats.added() + " / -" + stats.removed() + " / ~" + stats.modified()
                + " (total " + stats.changedBlocks() + ")");
        reply(source, "Block entities +" + stats.blockEntitiesAdded() + " / -" + stats.blockEntitiesRemoved()
                + " / ~" + stats.blockEntitiesModified() + ", planned ops: " + preview.plan().ops().size());
        if (!preview.plan().skippedChunks().isEmpty()) {
            reply(source, "Warning: " + preview.plan().skippedChunks().size() + " unloaded chunk(s) will be skipped.");
        }
        reply(source, "Run /worldtimeline restore confirm within 2 minutes to apply, or /worldtimeline restore cancel.");
    }

    private static int restoreCancel(CommandContext<ServerCommandSource> context) {
        return withTimeline(context, timeline -> timeline.cancelRestore(actorKey(context.getSource()))
                ? "Pending restore cancelled."
                : "No pending restore to cancel.");
    }

    private static int restoreConfirm(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        Optional<TimelineService> service = TimelineService.current();
        if (service.isEmpty()) {
            return fail(source, "WorldTimeline is not running.");
        }
        try {
            DimensionTimeline timeline = service.get().open(source.getWorld());
            reply(source, "Saving pre-restore backup and applying restore...");
            timeline.confirmRestore(actorKey(source)).whenComplete((report, error) -> {
                if (error != null) {
                    fail(source, "Restore aborted: " + rootMessage(error));
                    return;
                }
                sendRestoreReport(source, report);
            });
            return 1;
        } catch (IOException e) {
            return fail(source, e.getMessage());
        }
    }

    private static void sendRestoreReport(ServerCommandSource source, DimensionTimeline.RestoreExecutionReport report) {
        RestoreApplyResult result = report.applyResult();
        reply(source, "Pre-restore backup saved: #" + report.preRestoreBackup().meta().sequence()
                + " (" + report.preRestoreBackup().meta().id() + ")");
        reply(source, "Restore applied " + result.appliedOps() + "/" + result.totalOps()
                + " operation(s) for snapshot " + report.targetId() + ".");
        if (result.skippedUnloaded() > 0) {
            reply(source, "Warning: skipped " + result.skippedUnloaded() + " operation(s) in unloaded chunks.");
        }
        if (!result.failures().isEmpty()) {
            reply(source, "Partial failures (" + result.failures().size() + "):");
            int shown = Math.min(5, result.failures().size());
            for (int i = 0; i < shown; i++) {
                RestoreFailure failure = result.failures().get(i);
                reply(source, " - " + failure.describe());
            }
            if (result.failures().size() > shown) {
                reply(source, " ... and " + (result.failures().size() - shown) + " more failure(s).");
            }
        }
        report.restorationCheckpoint().ifPresent(cp ->
                reply(source, "Restoration checkpoint saved: #" + cp.meta().sequence() + " (" + cp.meta().id() + ")"));
        report.checkpointWarning().ifPresent(warning -> reply(source, "Warning: " + warning));
    }

    private static int cleanup(CommandContext<ServerCommandSource> context, boolean forceManual, boolean dryRun) {
        return withTimeline(context, timeline -> {
            RetentionReport report = dryRun ? timeline.previewCleanup(forceManual) : timeline.cleanup(forceManual);
            String prefix = dryRun ? "Cleanup preview: would delete " : "Cleanup deleted ";
            StringBuilder message = new StringBuilder(prefix)
                    .append(report.deletedCount()).append(" snapshot(s), ")
                    .append(dryRun ? "freeing " : "freed ")
                    .append(TimelineService.formatBytes(report.bytesFreed())).append(". Remaining: ")
                    .append(report.remainingSnapshots()).append(" snapshot(s), ")
                    .append(TimelineService.formatBytes(report.remainingBytes())).append(".");
            if (report.skippedManual() > 0) {
                message.append(" Skipped ").append(report.skippedManual()).append(" manual checkpoint(s) (use /worldtimeline cleanup force).");
            }
            if (report.skippedInUse() > 0) {
                message.append(" Retained ").append(report.skippedInUse()).append(" base/parent snapshot(s) required by dependents.");
            }
            return message.toString();
        });
    }

    private static int retentionStatus(CommandContext<ServerCommandSource> context) {
        return withTimeline(context, timeline -> formatRetention(timeline.retentionPolicy()));
    }

    private static int retentionMaxSize(CommandContext<ServerCommandSource> context) {
        return withTimeline(context, timeline -> {
            long bytes = parseByteLimit(StringArgumentType.getString(context, "size"));
            RetentionPolicy updated = timeline.retentionPolicy().withMaxStorageBytes(bytes);
            timeline.updateRetentionPolicy(updated);
            return formatRetention(updated);
        });
    }

    private static int retentionMaxCount(CommandContext<ServerCommandSource> context) {
        return withTimeline(context, timeline -> {
            int count = IntegerArgumentType.getInteger(context, "count");
            RetentionPolicy updated = timeline.retentionPolicy().withMaxSnapshots(count);
            timeline.updateRetentionPolicy(updated);
            return formatRetention(updated);
        });
    }

    private static int retentionMaxAge(CommandContext<ServerCommandSource> context) {
        return withTimeline(context, timeline -> {
            long millis = parseAgeLimit(StringArgumentType.getString(context, "duration"));
            RetentionPolicy updated = timeline.retentionPolicy().withMaxAgeMillis(millis);
            timeline.updateRetentionPolicy(updated);
            return formatRetention(updated);
        });
    }

    private static int exportSnapshots(CommandContext<ServerCommandSource> context, boolean all) {
        ServerCommandSource source = context.getSource();
        Optional<TimelineService> service = TimelineService.current();
        if (service.isEmpty()) {
            return fail(source, "WorldTimeline is not running.");
        }
        String archiveName = StringArgumentType.getString(context, "archive");
        String selector = all ? null : StringArgumentType.getString(context, "snapshot");
        try {
            DimensionTimeline timeline = service.get().open(source.getWorld());
            reply(source, "Exporting snapshot archive...");
            CompletableFuture<SnapshotArchive.ExportResult> future = all
                    ? timeline.exportAllAsync(archiveName)
                    : timeline.exportSnapshotAsync(selector, archiveName);
            future.whenCompleteAsync((result, error) -> {
                if (error != null) {
                    fail(source, "Export failed: " + rootMessage(error));
                } else {
                    reply(source, "Exported " + result.exportedIds().size() + " snapshot(s) ("
                            + TimelineService.formatBytes(result.archiveBytes()) + ") to " + result.archiveFile().getFileName());
                }
            }, source.getServer()::execute);
            return 1;
        } catch (IOException e) {
            return fail(source, e.getMessage());
        }
    }

    private static int importArchive(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        Optional<TimelineService> service = TimelineService.current();
        if (service.isEmpty()) {
            return fail(source, "WorldTimeline is not running.");
        }
        String archiveName = StringArgumentType.getString(context, "archive");
        try {
            DimensionTimeline timeline = service.get().open(source.getWorld());
            reply(source, "Importing snapshot archive...");
            timeline.importArchiveAsync(archiveName).whenCompleteAsync((result, error) -> {
                if (error != null) {
                    fail(source, "Import failed: " + rootMessage(error));
                } else {
                    reply(source, "Imported " + result.importedIds().size() + " snapshot(s) ("
                            + result.skippedIds().size() + " already present) for " + result.dimension() + ".");
                }
            }, source.getServer()::execute);
            return 1;
        } catch (IOException e) {
            return fail(source, e.getMessage());
        }
    }

    private static String formatRetention(RetentionPolicy policy) {
        String maxSize = policy.maxStorageBytes() == 0 ? "unlimited" : TimelineService.formatBytes(policy.maxStorageBytes());
        String maxCount = policy.maxSnapshots() == 0 ? "unlimited" : Integer.toString(policy.maxSnapshots());
        String maxAge = policy.maxAgeMillis() == 0 ? "unlimited" : formatAge(policy.maxAgeMillis());
        return "Retention policy: max-size=" + maxSize + ", max-count=" + maxCount + ", max-age=" + maxAge;
    }

    private static long parseByteLimit(String text) {
        String normalized = text.trim().toUpperCase(Locale.ROOT);
        if (normalized.equals("0") || normalized.equals("OFF") || normalized.equals("UNLIMITED")) {
            return 0L;
        }
        Matcher matcher = Pattern.compile("(\\d{1,12})(B|KB|MB|GB|TB|K|M|G|T)?").matcher(normalized);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Use a size like 512MB, 2GB, or 0 for unlimited");
        }
        long value = Long.parseLong(matcher.group(1));
        String unit = matcher.group(2);
        long multiplier = switch (unit == null ? "B" : unit) {
            case "K", "KB" -> 1024L;
            case "M", "MB" -> 1024L * 1024L;
            case "G", "GB" -> 1024L * 1024L * 1024L;
            case "T", "TB" -> 1024L * 1024L * 1024L * 1024L;
            default -> 1L;
        };
        try {
            return Math.multiplyExact(value, multiplier);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Storage size limit is too large");
        }
    }

    private static long parseAgeLimit(String text) {
        String normalized = text.trim().toLowerCase(Locale.ROOT);
        if (normalized.equals("0") || normalized.equals("off") || normalized.equals("unlimited")) {
            return 0L;
        }
        Matcher matcher = Pattern.compile("(?:(\\d{1,5})d)?(?:(\\d{1,6})h)?(?:(\\d{1,6})m)?(?:(\\d{1,6})s)?").matcher(normalized);
        if (!matcher.matches() || normalized.isEmpty()) {
            throw new IllegalArgumentException("Use a duration like 30d, 12h, 30m, or 0 for unlimited");
        }
        long total = 0L;
        if (matcher.group(1) != null) {
            total += Long.parseLong(matcher.group(1)) * 86_400_000L;
        }
        if (matcher.group(2) != null) {
            total += Long.parseLong(matcher.group(2)) * 3_600_000L;
        }
        if (matcher.group(3) != null) {
            total += Long.parseLong(matcher.group(3)) * 60_000L;
        }
        if (matcher.group(4) != null) {
            total += Long.parseLong(matcher.group(4)) * 1_000L;
        }
        if (total <= 0L) {
            throw new IllegalArgumentException("Duration must be positive or 0 for unlimited");
        }
        return total;
    }

    private static String formatAge(long millis) {
        long days = millis / 86_400_000L;
        long rest = millis % 86_400_000L;
        if (days > 0 && rest == 0) {
            return days + "d";
        }
        return days > 0 ? days + "d" + DurationParser.format(rest) : DurationParser.format(rest);
    }

    private static String actorKey(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        return player != null ? player.getUuid().toString() : "CONSOLE";
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private static int save(CommandContext<ServerCommandSource> context, String description) {
        ServerCommandSource source = context.getSource();
        Optional<DimensionTimeline> timeline = timeline(source);
        if (timeline.isEmpty()) {
            return fail(source, "This dimension is not being tracked yet.");
        }
        String text = description.length() > 512 ? description.substring(0, 512) : description;
        RequestResult result = timeline.get().snapshotNow(text);
        return switch (result) {
            case ACCEPTED -> {
                reply(source, "Manual checkpoint requested.");
                yield 1;
            }
            case INACTIVE -> fail(source, "Tracking is stopped for this dimension.");
            case TOO_MANY_PENDING -> fail(source, "Too many snapshot requests are already queued.");
        };
    }

    private static int stop(CommandContext<ServerCommandSource> context) {
        return withTimeline(context, timeline -> {
            timeline.stopTracking();
            return "Tracking stopped. Existing snapshots are kept.";
        });
    }

    private static int autoToggle(CommandContext<ServerCommandSource> context, boolean enabled) {
        return withTimeline(context, timeline -> {
            timeline.updateSchedule(timeline.config().schedule().withAutoEnabled(enabled));
            return "Auto-saving " + (enabled ? "enabled" : "disabled") + ".";
        });
    }

    private static int autoPause(CommandContext<ServerCommandSource> context, boolean pause) {
        return withTimeline(context, timeline -> {
            if (pause) {
                timeline.engine().pauseAuto();
            } else {
                timeline.engine().resumeAuto();
            }
            return "Auto-saving " + (pause ? "paused" : "resumed") + ".";
        });
    }

    private static int interval(CommandContext<ServerCommandSource> context) {
        return withTimeline(context, timeline -> {
            long millis = DurationParser.parseMillis(StringArgumentType.getString(context, "duration"));
            timeline.updateSchedule(timeline.config().schedule().withInterval(millis));
            return "Auto-save interval set to " + DurationParser.format(millis) + ".";
        });
    }

    private static int trigger(CommandContext<ServerCommandSource> context, boolean onExit) {
        return withTimeline(context, timeline -> {
            boolean enabled = BoolArgumentType.getBool(context, "enabled");
            ScheduleConfig schedule = timeline.config().schedule();
            timeline.updateSchedule(onExit ? schedule.withSaveOnWorldExit(enabled) : schedule.withSaveOnDisconnect(enabled));
            return (onExit ? "Save on world exit " : "Save on disconnect ") + (enabled ? "enabled." : "disabled.");
        });
    }

    private static int radius(CommandContext<ServerCommandSource> context, boolean follow) {
        int blocks = IntegerArgumentType.getInteger(context, "blocks");
        return setArea(context, source -> {
            ServerPlayerEntity player = source.getPlayer();
            if (player == null) {
                throw new IllegalArgumentException("Only a player can anchor a radius");
            }
            return new PlayerRadiusArea(blocks, follow, player.getBlockX(), player.getBlockZ());
        }, follow);
    }

    private static int cuboid(CommandContext<ServerCommandSource> context) {
        return setArea(context, source -> CuboidArea.between(
                IntegerArgumentType.getInteger(context, "x1"), IntegerArgumentType.getInteger(context, "y1"),
                IntegerArgumentType.getInteger(context, "z1"), IntegerArgumentType.getInteger(context, "x2"),
                IntegerArgumentType.getInteger(context, "y2"), IntegerArgumentType.getInteger(context, "z2")), false);
    }

    private static int corner(CommandContext<ServerCommandSource> context, boolean first) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        Optional<TimelineService> service = TimelineService.current();
        if (player == null || service.isEmpty()) {
            return fail(source, "Only a player can set selection corners.");
        }
        CuboidSelection selection = service.get().selection(player.getUuid());
        if (first) {
            selection.setFirst(player.getBlockX(), player.getBlockY(), player.getBlockZ());
        } else {
            selection.setSecond(player.getBlockX(), player.getBlockY(), player.getBlockZ());
        }
        StringBuilder text = new StringBuilder("Position ").append(first ? 1 : 2).append(" set.");
        try {
            selection.toArea().ifPresent(area -> text.append(" Selection: ").append(area.summary()).append(", dimension ")
                    .append(source.getWorld().getRegistryKey().getValue()).append("."));
        } catch (IllegalArgumentException e) {
            text.append(" Selection is invalid: ").append(e.getMessage());
        }
        reply(source, text.toString());
        return 1;
    }

    private static int confirmSelection(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        Optional<TimelineService> service = TimelineService.current();
        if (player == null || service.isEmpty()) {
            return fail(source, "Only a player can confirm a selection.");
        }
        CuboidSelection selection = service.get().selection(player.getUuid());
        if (!selection.isComplete()) {
            return fail(source, "Set both positions first with /worldtimeline area pos1 and pos2.");
        }
        return setArea(context, ignored -> selection.toArea().orElseThrow(), false);
    }

    private static int clearSelection(CommandContext<ServerCommandSource> context) {
        ServerPlayerEntity player = context.getSource().getPlayer();
        if (player != null) {
            TimelineService.current().ifPresent(service -> service.selection(player.getUuid()).clear());
        }
        reply(context.getSource(), "Selection cleared.");
        return 1;
    }

    private static int chunkHere(CommandContext<ServerCommandSource> context, boolean add) {
        ServerPlayerEntity player = context.getSource().getPlayer();
        if (player == null) {
            return fail(context.getSource(), "Only a player can use the current chunk.");
        }
        return changeChunks(context, ChunkKey.ofBlock(player.getBlockX(), player.getBlockZ()), add);
    }

    private static int chunkAt(CommandContext<ServerCommandSource> context, boolean add) {
        return changeChunks(context, new ChunkKey(IntegerArgumentType.getInteger(context, "cx"),
                IntegerArgumentType.getInteger(context, "cz")), add);
    }

    private static int changeChunks(CommandContext<ServerCommandSource> context, ChunkKey key, boolean add) {
        Optional<DimensionTimeline> existing = timeline(context.getSource());
        ChunkSetArea current = existing.flatMap(timeline -> timeline.engine().area())
                .filter(ChunkSetArea.class::isInstance).map(ChunkSetArea.class::cast).orElse(ChunkSetArea.EMPTY);
        ChunkSetArea updated = add ? current.with(Set.of(key)) : current.without(Set.of(key));
        return setArea(context, source -> updated, false);
    }

    private static int setArea(CommandContext<ServerCommandSource> context, Function<ServerCommandSource, TrackingArea> factory,
            boolean follow) {
        ServerCommandSource source = context.getSource();
        Optional<TimelineService> service = TimelineService.current();
        if (service.isEmpty()) {
            return fail(source, "WorldTimeline is not running.");
        }
        try {
            TrackingArea area = factory.apply(source);
            DimensionTimeline timeline = service.get().open(source.getWorld());
            ServerPlayerEntity player = source.getPlayer();
            Optional<UUID> followPlayer = follow && player != null ? Optional.of(player.getUuid()) : Optional.empty();
            timeline.setArea(area, followPlayer);
            reply(source, "Tracking area set: " + area.summary());
            for (String warning : area.warnings()) {
                reply(source, "Warning: " + warning);
            }
            return 1;
        } catch (IllegalArgumentException | IOException e) {
            return fail(source, e.getMessage());
        }
    }

    private interface TimelineAction {
        String run(DimensionTimeline timeline) throws IOException;
    }

    private static int withTimeline(CommandContext<ServerCommandSource> context, TimelineAction action) {
        ServerCommandSource source = context.getSource();
        Optional<TimelineService> service = TimelineService.current();
        if (service.isEmpty()) {
            return fail(source, "WorldTimeline is not running.");
        }
        try {
            DimensionTimeline timeline = service.get().open(source.getWorld());
            reply(source, action.run(timeline));
            return 1;
        } catch (IllegalArgumentException | IOException e) {
            return fail(source, e.getMessage());
        }
    }

    private static Optional<DimensionTimeline> timeline(ServerCommandSource source) {
        return TimelineService.current().flatMap(service -> service.timeline(source.getWorld()));
    }

    private static void reply(ServerCommandSource source, String message) {
        source.sendFeedback(() -> Text.literal(message), false);
    }

    private static int fail(ServerCommandSource source, String message) {
        source.sendError(Text.literal(message));
        return 0;
    }
}
