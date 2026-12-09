package dev.worldtimeline.core.track;

import dev.worldtimeline.core.area.AreaTransition;
import dev.worldtimeline.core.area.PlayerRadiusArea;
import dev.worldtimeline.core.area.TrackingArea;
import dev.worldtimeline.core.model.BaseBody;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.IncrementBody;
import dev.worldtimeline.core.model.PackedPos;
import dev.worldtimeline.core.model.SnapshotBody;
import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.model.SnapshotMeta;
import dev.worldtimeline.core.model.SnapshotType;
import dev.worldtimeline.core.schedule.MonotonicClock;
import dev.worldtimeline.core.schedule.ScheduleConfig;
import dev.worldtimeline.core.schedule.SnapshotTimer;
import dev.worldtimeline.core.storage.DimensionRepository;
import dev.worldtimeline.core.storage.SnapshotRecord;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;

public final class TrackingEngine {
    private record Request(SnapshotType type, String description) {
    }

    private final WorldAdapter world;
    private final LoadedChunkIndex index;
    private final DimensionRepository repository;
    private final SnapshotWriteQueue queue;
    private final TrackerSettings settings;
    private final MonotonicClock clock;
    private final LongSupplier wallClock;
    private final Executor mainThread;
    private final SnapshotListener listener;
    private final ChangeCollector collector = new ChangeCollector();
    private final BlockEntityScanner scanner;
    private final ChunkCoverage coverage = new ChunkCoverage();
    private final ChainCursor cursor;
    private final SnapshotTimer timer = new SnapshotTimer();
    private final ArrayDeque<Request> requests = new ArrayDeque<>();

    private TrackingArea area;
    private ScheduleConfig schedule = ScheduleConfig.DEFAULT;
    private CaptureJob job;
    private boolean autoDue;
    private int suppressed;
    private Optional<SnapshotRecord> lastSnapshot = Optional.empty();

    public TrackingEngine(WorldAdapter world, LoadedChunkIndex index, DimensionRepository repository,
            SnapshotWriteQueue queue, TrackerSettings settings, MonotonicClock clock, LongSupplier wallClock,
            Executor mainThread, SnapshotListener listener) {
        this.world = world;
        this.index = index;
        this.repository = repository;
        this.queue = queue;
        this.settings = settings;
        this.clock = clock;
        this.wallClock = wallClock;
        this.mainThread = mainThread;
        this.listener = listener;
        this.scanner = new BlockEntityScanner(world, collector);
        this.cursor = new ChainCursor(repository);
    }

    public boolean isActive() {
        return area != null;
    }

    public Optional<TrackingArea> area() {
        return Optional.ofNullable(area);
    }

    public ScheduleConfig schedule() {
        return schedule;
    }

    public void activate(TrackingArea newArea) {
        if (newArea.equals(area)) {
            return;
        }
        resetState();
        area = newArea;
        cursor.requireBase();
        for (ChunkKey key : index.snapshot()) {
            if (newArea.containsChunk(key)) {
                coverage.markLoaded(key);
                scanner.scan(key, newArea);
            }
        }
        enqueue(new Request(SnapshotType.AUTO_SNAPSHOT, "Initial full snapshot"));
    }

    public void deactivate() {
        resetState();
        area = null;
        requests.clear();
    }

    public void requireBase() {
        cursor.requireBase();
    }

    public void resyncChain() {
        cursor.resync();
        if (area != null) {
            rescanLoaded();
        }
    }

    public void rescanLoaded() {
        if (area == null) {
            return;
        }
        scanner.clear();
        for (ChunkKey key : trackedLoaded()) {
            scanner.scan(key, area);
        }
    }

    public Set<SnapshotId> pinnedSnapshots() {
        if (area == null || cursor.baseRequired()) {
            return Set.of();
        }
        Set<SnapshotId> pinned = new HashSet<>();
        cursor.activeBase().ifPresent(pinned::add);
        cursor.activeHead().ifPresent(pinned::add);
        return Set.copyOf(pinned);
    }

    public Optional<CompletableFuture<SnapshotRecord>> submitImmediateBase(SnapshotType type, TrackingArea scope,
            Collection<ChunkKey> fallbackChunks, String description) {
        if (!queue.hasCapacity()) {
            return Optional.empty();
        }
        Set<ChunkKey> targets = new TreeSet<>();
        for (ChunkKey key : index.snapshot()) {
            if (scope.containsChunk(key)) {
                targets.add(key);
            }
        }
        for (ChunkKey key : fallbackChunks) {
            if (scope.containsChunk(key) && index.contains(key)) {
                targets.add(key);
            }
        }
        List<ChunkImage> images = new ArrayList<>(targets.size());
        Set<ChunkKey> captured = new TreeSet<>();
        for (ChunkKey key : targets) {
            Optional<ChunkImage> image = world.captureChunk(key);
            if (image.isPresent()) {
                images.add(image.get());
                captured.add(key);
            }
        }
        if (images.isEmpty()) {
            return Optional.empty();
        }
        job = null;
        collector.clear();
        String text = scope.summary();
        String areaSummary = text.length() > SnapshotMeta.MAX_AREA_SUMMARY_LENGTH
                ? text.substring(0, SnapshotMeta.MAX_AREA_SUMMARY_LENGTH) : text;
        SnapshotMeta meta = cursor.nextBase(type, world.dimensionId(), areaSummary, wallClock.getAsLong(), description);
        if (area != null && scope.equals(area)) {
            coverage.replace(captured, trackedLoaded());
        } else if (area != null) {
            cursor.requireBase();
        }
        return submitWithFuture(meta, new BaseBody(images), type);
    }

    public void configureSchedule(ScheduleConfig config) {
        this.schedule = config;
        long now = clock.nowMillis();
        if (!config.autoEnabled()) {
            timer.disable();
        } else if (timer.status() == dev.worldtimeline.core.schedule.TimerStatus.DISABLED) {
            timer.enable(config.intervalMillis(), now);
        } else {
            timer.changeInterval(config.intervalMillis(), now);
        }
    }

    public void pauseAuto() {
        timer.pause(clock.nowMillis());
    }

    public void resumeAuto() {
        timer.resume(clock.nowMillis());
    }

    public RequestResult requestSnapshot(SnapshotType type, String description) {
        if (area == null) {
            return RequestResult.INACTIVE;
        }
        if (requests.size() >= settings.maxQueuedRequests()) {
            return RequestResult.TOO_MANY_PENDING;
        }
        requests.add(new Request(type, description));
        processRequests();
        return RequestResult.ACCEPTED;
    }

    public Suppression suppress() {
        suppressed++;
        return new Suppression() {
            private boolean closed;

            @Override
            public void close() {
                if (!closed) {
                    closed = true;
                    suppressed--;
                }
            }
        };
    }

    public boolean tracksBlock(int x, int y, int z) {
        return area != null && suppressed == 0 && y >= PackedPos.MIN_Y && y <= PackedPos.MAX_Y
                && area.containsBlock(x, y, z) && index.contains(ChunkKey.ofBlock(x, z));
    }

    public void recordBlock(int x, int y, int z, BlockKey before, BlockKey after) {
        if (before.equals(after) || !tracksBlock(x, y, z)) {
            return;
        }
        collector.recordBlock(PackedPos.pack(x, y, z), before, after);
    }

    public void onChunkLoaded(ChunkKey key) {
        if (area != null && area.containsChunk(key)) {
            coverage.markLoaded(key);
            scanner.scan(key, area);
        }
    }

    public void onChunkUnloading(ChunkKey key) {
        if (area != null && area.containsChunk(key)) {
            if (suppressed == 0) {
                scanner.scan(key, area);
            }
            scanner.forget(key);
            coverage.markUnloaded(key);
        }
    }

    public void updateFollowAnchor(int x, int z) {
        if (!(area instanceof PlayerRadiusArea radius) || !radius.follow() || radius.sameChunkCenter(x, z)) {
            return;
        }
        PlayerRadiusArea moved = radius.recentered(x, z);
        AreaTransition transition = AreaTransition.between(
                radius.boundedChunks().orElseThrow(), moved.boundedChunks().orElseThrow());
        for (ChunkKey key : transition.left()) {
            coverage.forget(key);
            scanner.forget(key);
        }
        area = moved;
        if (job != null) {
            job = null;
            cursor.requireBase();
            enqueueFront(new Request(SnapshotType.AUTO_SNAPSHOT, "Area moved during capture"));
        }
        for (ChunkKey key : transition.entered()) {
            if (index.contains(key)) {
                coverage.markLoaded(key);
                scanner.scan(key, moved);
            }
        }
    }

    public void onPlayerDisconnect() {
        if (area != null && schedule.saveOnDisconnect()) {
            enqueueUnique(SnapshotType.AUTO_SNAPSHOT, "Saved on disconnect");
        }
    }

    public void tick() {
        if (area == null) {
            return;
        }
        long now = clock.nowMillis();
        if (timer.poll(now)) {
            autoDue = true;
        }
        if (autoDue && requests.size() < settings.maxQueuedRequests()) {
            autoDue = false;
            enqueueUnique(SnapshotType.AUTO_SNAPSHOT, "");
        }
        if (job != null) {
            advanceCapture();
        }
        processRequests();
        if (suppressed == 0 && job == null) {
            scanner.scanSlice(trackedLoaded(), area, settings.scanChunksPerTick(), now, settings.scanCycleMinMillis());
            if (collector.pendingCount() > settings.maxPendingChanges() && requests.isEmpty()) {
                enqueue(new Request(SnapshotType.AUTO_SNAPSHOT, "Early save: pending change limit reached"));
                processRequests();
            }
        }
    }

    public void shutdown(boolean saveFinal) {
        try {
            if (saveFinal && area != null && schedule.saveOnWorldExit() && job == null && !cursor.baseRequired()) {
                for (ChunkKey key : trackedLoaded()) {
                    scanner.scan(key, area);
                }
                IncrementBody body = collector.drain();
                if (!body.journals().isEmpty()) {
                    SnapshotMeta meta = cursor.nextIncrement(SnapshotType.AUTO_SNAPSHOT, world.dimensionId(), summary(),
                            wallClock.getAsLong(), "Saved on world exit", body.changedBlockCount(),
                            body.modifiedBlockEntityCount());
                    Optional<CompletableFuture<SnapshotRecord>> future = queue.submitBlocking(meta, body, 30_000);
                    if (future.isEmpty()) {
                        listener.failed(SnapshotType.AUTO_SNAPSHOT, "Write queue unavailable during shutdown");
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            queue.close();
            resetState();
            area = null;
        }
    }

    public EngineStatus status() {
        long now = clock.nowMillis();
        return new EngineStatus(
                area != null,
                Optional.ofNullable(area),
                timer.status(),
                timer.millisUntilNext(now),
                area == null ? 0 : trackedLoaded().size(),
                coverage.uncoveredCount(),
                collector.pendingCount(),
                requests.size(),
                job != null,
                job == null ? 0 : job.done(),
                job == null ? 0 : job.total(),
                cursor.baseRequired(),
                cursor.incrementsSinceBase(),
                lastSnapshot);
    }

    private void resetState() {
        job = null;
        collector.clear();
        scanner.clear();
        coverage.reset();
    }

    private List<ChunkKey> trackedLoaded() {
        List<ChunkKey> tracked = new ArrayList<>();
        for (ChunkKey key : index.snapshot()) {
            if (area.containsChunk(key)) {
                tracked.add(key);
            }
        }
        Collections.sort(tracked);
        return tracked;
    }

    private String summary() {
        String text = area.summary();
        return text.length() > SnapshotMeta.MAX_AREA_SUMMARY_LENGTH
                ? text.substring(0, SnapshotMeta.MAX_AREA_SUMMARY_LENGTH) : text;
    }

    private void enqueue(Request request) {
        if (requests.size() < settings.maxQueuedRequests()) {
            requests.add(request);
        }
    }

    private void enqueueFront(Request request) {
        requests.addFirst(request);
    }

    private void enqueueUnique(SnapshotType type, String description) {
        for (Request request : requests) {
            if (request.type() == type) {
                return;
            }
        }
        enqueue(new Request(type, description));
    }

    private void processRequests() {
        if (area == null || job != null || requests.isEmpty() || !queue.hasCapacity()) {
            return;
        }
        Request request = requests.poll();
        boolean needBase = cursor.baseRequired() || coverage.hasUncovered()
                || cursor.incrementsSinceBase() >= settings.checkpointEvery();
        if (needBase) {
            startBase(request);
        } else {
            submitIncrement(request);
        }
    }

    private void startBase(Request request) {
        List<ChunkKey> chunks = trackedLoaded();
        if (chunks.isEmpty()) {
            listener.skipped(request.type(), "No loaded chunks inside the tracking area");
            return;
        }
        if (chunks.size() > settings.maxBaseChunks()) {
            listener.failed(request.type(), "Tracking area has " + chunks.size()
                    + " loaded chunks, above the limit of " + settings.maxBaseChunks());
            return;
        }
        collector.clear();
        job = new CaptureJob(request.type(), request.description(), chunks);
        advanceCapture();
    }

    private void advanceCapture() {
        job.step(settings.captureBudgetNanos(), world, collector, scanner, area);
        if (!job.finished() || !queue.hasCapacity()) {
            return;
        }
        CaptureJob finished = job;
        job = null;
        if (finished.images().isEmpty()) {
            listener.skipped(finished.type(), "All chunks were unloaded before they could be captured");
            return;
        }
        BaseBody body = new BaseBody(finished.images());
        SnapshotMeta meta = cursor.nextBase(finished.type(), world.dimensionId(), summary(), wallClock.getAsLong(),
                finished.description());
        coverage.replace(finished.captured(), trackedLoaded());
        submit(meta, body, finished.type());
    }

    private void submitIncrement(Request request) {
        List<ChunkKey> tracked = trackedLoaded();
        if (tracked.size() <= settings.syncScanChunkLimit()) {
            for (ChunkKey key : tracked) {
                scanner.scan(key, area);
            }
        }
        IncrementBody body = collector.drain();
        if (body.journals().isEmpty() && request.type() == SnapshotType.AUTO_SNAPSHOT) {
            listener.skipped(request.type(), "No changes since the previous snapshot");
            return;
        }
        SnapshotMeta meta = cursor.nextIncrement(request.type(), world.dimensionId(), summary(), wallClock.getAsLong(),
                request.description(), body.changedBlockCount(), body.modifiedBlockEntityCount());
        submit(meta, body, request.type());
    }

    private void submit(SnapshotMeta meta, SnapshotBody body, SnapshotType type) {
        submitWithFuture(meta, body, type);
    }

    private Optional<CompletableFuture<SnapshotRecord>> submitWithFuture(SnapshotMeta meta, SnapshotBody body, SnapshotType type) {
        Optional<CompletableFuture<SnapshotRecord>> future = queue.submit(meta, body);
        if (future.isEmpty()) {
            cursor.invalidate();
            listener.failed(type, "Snapshot writer is not accepting work");
            return Optional.empty();
        }
        SnapshotKind kind = meta.kind();
        future.get().whenComplete((record, failure) -> mainThread.execute(() -> {
            if (failure != null) {
                cursor.invalidate();
                String reason = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                listener.failed(type, kind + " snapshot failed: " + reason);
            } else {
                lastSnapshot = Optional.of(record);
                listener.completed(type, record);
            }
        }));
        return future;
    }

}
