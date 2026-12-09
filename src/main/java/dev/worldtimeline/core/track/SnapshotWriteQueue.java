package dev.worldtimeline.core.track;

import dev.worldtimeline.core.model.SnapshotBody;
import dev.worldtimeline.core.model.SnapshotMeta;
import dev.worldtimeline.core.storage.CompressionSettings;
import dev.worldtimeline.core.storage.DimensionRepository;
import dev.worldtimeline.core.storage.SnapshotRecord;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class SnapshotWriteQueue implements AutoCloseable {
    private final DimensionRepository repository;
    private final CompressionSettings compression;
    private final ArrayBlockingQueue<Runnable> pending;
    private final ThreadPoolExecutor executor;

    public SnapshotWriteQueue(DimensionRepository repository, CompressionSettings compression, int capacity, String threadName) {
        this.repository = repository;
        this.compression = compression;
        this.pending = new ArrayBlockingQueue<>(capacity);
        this.executor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, pending, runnable -> {
            Thread thread = new Thread(runnable, threadName);
            thread.setDaemon(true);
            return thread;
        }, new ThreadPoolExecutor.AbortPolicy());
    }

    public boolean hasCapacity() {
        return pending.remainingCapacity() > 0 && !executor.isShutdown();
    }

    public Optional<CompletableFuture<SnapshotRecord>> submit(SnapshotMeta meta, SnapshotBody body) {
        CompletableFuture<SnapshotRecord> future = new CompletableFuture<>();
        try {
            executor.execute(() -> {
                try {
                    future.complete(repository.append(meta, body, compression));
                } catch (Throwable failure) {
                    future.completeExceptionally(failure);
                }
            });
        } catch (RejectedExecutionException rejected) {
            return Optional.empty();
        }
        return Optional.of(future);
    }

    public Optional<CompletableFuture<SnapshotRecord>> submitBlocking(SnapshotMeta meta, SnapshotBody body, long timeoutMillis)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        while (true) {
            Optional<CompletableFuture<SnapshotRecord>> future = submit(meta, body);
            if (future.isPresent() || executor.isShutdown() || System.nanoTime() >= deadline) {
                return future;
            }
            Thread.sleep(20);
        }
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(60, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
