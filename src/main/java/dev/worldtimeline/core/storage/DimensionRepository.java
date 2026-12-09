package dev.worldtimeline.core.storage;

import dev.worldtimeline.core.model.SnapshotBody;
import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.model.SnapshotMeta;
import dev.worldtimeline.core.model.SnapshotType;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class DimensionRepository {
    public static final String SNAPSHOT_DIRECTORY = "snapshots";
    public static final String SNAPSHOT_EXTENSION = ".wts";
    public static final String MANIFEST_FILE = "manifest.wtm";

    private final Path root;
    private final Path snapshotsDirectory;
    private final Path manifestPath;
    private final SchemaRegistry registry;
    private final SnapshotFileReader reader;
    private final SnapshotFileWriter writer;
    private final Map<SnapshotId, SnapshotRecord> records = new HashMap<>();
    private final List<String> recoveryNotes = new ArrayList<>();
    private long maxSequence = -1;

    private DimensionRepository(Path root, SchemaRegistry registry) {
        this.root = root;
        this.snapshotsDirectory = root.resolve(SNAPSHOT_DIRECTORY);
        this.manifestPath = root.resolve(MANIFEST_FILE);
        this.registry = registry;
        this.reader = new SnapshotFileReader(registry);
        this.writer = new SnapshotFileWriter(registry);
    }

    public static DimensionRepository open(Path root) throws IOException {
        return open(root, SchemaRegistry.standard());
    }

    public static DimensionRepository open(Path root, SchemaRegistry registry) throws IOException {
        DimensionRepository repository = new DimensionRepository(root.toAbsolutePath(), registry);
        Files.createDirectories(repository.snapshotsDirectory);
        repository.recover();
        return repository;
    }

    public synchronized List<String> recoveryNotes() {
        return List.copyOf(recoveryNotes);
    }

    public synchronized List<SnapshotRecord> list() {
        List<SnapshotRecord> sorted = new ArrayList<>(records.values());
        sorted.sort(Comparator.comparingLong(record -> record.meta().sequence()));
        return sorted;
    }

    public synchronized Optional<SnapshotRecord> find(SnapshotId id) {
        return Optional.ofNullable(records.get(id));
    }

    public synchronized long nextSequence() {
        return maxSequence + 1;
    }

    public synchronized long totalSizeBytes() {
        long total = 0;
        for (SnapshotRecord record : records.values()) {
            total += record.sizeBytes();
        }
        return total;
    }

    public synchronized Set<SnapshotId> dependentsOf(SnapshotId id) {
        Set<SnapshotId> dependents = new LinkedHashSet<>();
        for (SnapshotRecord record : list()) {
            if (record.meta().requiredIds().contains(id)) {
                dependents.add(record.meta().id());
            }
        }
        return dependents;
    }

    public Path pathOf(SnapshotRecord record) {
        return snapshotsDirectory.resolve(record.fileName());
    }

    public SnapshotRecord append(SnapshotMeta meta, SnapshotBody body, CompressionSettings settings)
            throws IOException {
        synchronized (this) {
            requireAppendable(meta);
        }
        String fileName = meta.id() + SNAPSHOT_EXTENSION;
        Path target = snapshotsDirectory.resolve(fileName);
        writer.write(target, meta, body, settings);
        SnapshotRecord record = new SnapshotRecord(meta, Files.size(target), fileName);
        synchronized (this) {
            try {
                requireAppendable(meta);
            } catch (IllegalArgumentException e) {
                Files.deleteIfExists(target);
                throw e;
            }
            records.put(meta.id(), record);
            long previousMax = maxSequence;
            maxSequence = Math.max(maxSequence, meta.sequence());
            try {
                writeManifest();
            } catch (IOException e) {
                records.remove(meta.id());
                maxSequence = previousMax;
                Files.deleteIfExists(target);
                throw e;
            }
        }
        return record;
    }

    public LoadedSnapshot load(SnapshotId id) throws IOException {
        SnapshotRecord record;
        synchronized (this) {
            record = records.get(id);
        }
        if (record == null) {
            throw new NoSuchElementException("Unknown snapshot " + id);
        }
        LoadedSnapshot loaded = reader.read(pathOf(record));
        if (!loaded.meta().equals(record.meta())) {
            throw new CorruptSnapshotException("Snapshot " + id + " does not match its manifest entry");
        }
        return loaded;
    }

    public synchronized void delete(SnapshotId id) throws IOException {
        SnapshotRecord record = records.get(id);
        if (record == null) {
            throw new NoSuchElementException("Unknown snapshot " + id);
        }
        Set<SnapshotId> dependents = dependentsOf(id);
        if (!dependents.isEmpty()) {
            throw new SnapshotInUseException(id, dependents);
        }
        Files.deleteIfExists(pathOf(record));
        records.remove(id);
        maxSequence = records.values().stream().mapToLong(r -> r.meta().sequence()).max().orElse(maxSequence);
        writeManifest();
    }

    public synchronized Optional<SnapshotRecord> resolve(String selector) {
        String trimmed = selector.trim();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }
        List<SnapshotRecord> ordered = list();
        if (ordered.isEmpty()) {
            return Optional.empty();
        }
        if (trimmed.equalsIgnoreCase("latest")) {
            return Optional.of(ordered.get(ordered.size() - 1));
        }
        String numeric = trimmed.startsWith("#") ? trimmed.substring(1) : trimmed;
        if (numeric.chars().allMatch(Character::isDigit) && !numeric.isEmpty()) {
            long seq = Long.parseLong(numeric);
            for (SnapshotRecord record : ordered) {
                if (record.meta().sequence() == seq) {
                    return Optional.of(record);
                }
            }
            return Optional.empty();
        }
        try {
            SnapshotId exact = new SnapshotId(UUID.fromString(trimmed));
            return Optional.ofNullable(records.get(exact));
        } catch (IllegalArgumentException ignored) {
            String prefix = trimmed.toLowerCase(Locale.ROOT);
            List<SnapshotRecord> matches = new ArrayList<>();
            for (SnapshotRecord record : ordered) {
                if (record.meta().id().toString().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    matches.add(record);
                }
            }
            if (matches.size() > 1) {
                throw new IllegalArgumentException("Ambiguous snapshot prefix: " + selector);
            }
            return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(0));
        }
    }

    public synchronized RetentionReport previewRetention(RetentionPolicy policy, long nowEpochMillis, boolean forceManual) {
        return computeRetention(policy, nowEpochMillis, forceManual, Set.of());
    }

    public synchronized RetentionReport applyRetention(RetentionPolicy policy, long nowEpochMillis, boolean forceManual)
            throws IOException {
        return applyRetention(policy, nowEpochMillis, forceManual, Set.of());
    }

    public synchronized RetentionReport applyRetention(RetentionPolicy policy, long nowEpochMillis, boolean forceManual,
                                                       Set<SnapshotId> pinned) throws IOException {
        RetentionReport plan = computeRetention(policy, nowEpochMillis, forceManual, pinned);
        if (plan.deleted().isEmpty()) {
            return plan;
        }
        List<SnapshotRecord> deleted = new ArrayList<>();
        long actualFreed = 0;
        IOException failure = null;
        for (SnapshotRecord victim : plan.deleted()) {
            try {
                Files.deleteIfExists(pathOf(victim));
                records.remove(victim.meta().id());
                deleted.add(victim);
                actualFreed += victim.sizeBytes();
            } catch (IOException e) {
                if (failure == null) {
                    failure = e;
                }
            }
        }
        if (!deleted.isEmpty()) {
            writeManifest();
        }
        if (failure != null) {
            throw failure;
        }
        return new RetentionReport(deleted, actualFreed, records.size(), totalSizeBytes(), plan.skippedManual(), plan.skippedInUse());
    }

    private RetentionReport computeRetention(RetentionPolicy policy, long nowEpochMillis, boolean forceManual,
                                             Set<SnapshotId> pinned) {
        List<SnapshotRecord> ordered = list();
        Map<SnapshotId, SnapshotRecord> remaining = new LinkedHashMap<>();
        for (SnapshotRecord record : ordered) {
            remaining.put(record.meta().id(), record);
        }
        long totalBytes = totalSizeBytes();
        List<SnapshotRecord> candidates = new ArrayList<>();
        long freedBytes = 0;

        if (policy.maxAgeMillis() > 0) {
            boolean progress;
            do {
                progress = false;
                for (SnapshotRecord record : List.copyOf(remaining.values())) {
                    long age = nowEpochMillis - record.meta().createdAtEpochMillis();
                    if (age > policy.maxAgeMillis()
                            && !isRetentionProtected(record, forceManual, pinned)
                            && !hasDependentsIn(remaining, record.meta().id())) {
                        remaining.remove(record.meta().id());
                        candidates.add(record);
                        totalBytes -= record.sizeBytes();
                        freedBytes += record.sizeBytes();
                        progress = true;
                    }
                }
            } while (progress);
        }

        if (policy.maxSnapshots() > 0 || policy.maxStorageBytes() > 0) {
            long newestSequence = remaining.values().stream()
                    .mapToLong(r -> r.meta().sequence())
                    .max()
                    .orElse(-1L);
            while ((policy.maxSnapshots() > 0 && remaining.size() > policy.maxSnapshots())
                    || (policy.maxStorageBytes() > 0 && totalBytes > policy.maxStorageBytes())) {
                SnapshotRecord victim = null;
                for (SnapshotRecord record : remaining.values()) {
                    if (record.meta().sequence() < newestSequence
                            && !isRetentionProtected(record, forceManual, pinned)
                            && !hasDependentsIn(remaining, record.meta().id())) {
                        victim = record;
                        break;
                    }
                }
                if (victim == null) {
                    break;
                }
                remaining.remove(victim.meta().id());
                candidates.add(victim);
                totalBytes -= victim.sizeBytes();
                freedBytes += victim.sizeBytes();
            }
        }

        int skippedManual = 0;
        int skippedInUse = 0;
        boolean overLimit = (policy.maxSnapshots() > 0 && remaining.size() > policy.maxSnapshots())
                || (policy.maxStorageBytes() > 0 && totalBytes > policy.maxStorageBytes());
        for (SnapshotRecord record : remaining.values()) {
            boolean expired = policy.maxAgeMillis() > 0
                    && (nowEpochMillis - record.meta().createdAtEpochMillis()) > policy.maxAgeMillis();
            if (!expired && !overLimit) {
                continue;
            }
            if (!forceManual && record.meta().type() == SnapshotType.MANUAL_CHECKPOINT) {
                skippedManual++;
            } else if (hasDependentsIn(remaining, record.meta().id())) {
                skippedInUse++;
            }
        }
        return new RetentionReport(candidates, freedBytes, remaining.size(), Math.max(0L, totalBytes), skippedManual, skippedInUse);
    }

    private static boolean isRetentionProtected(SnapshotRecord record, boolean forceManual, Set<SnapshotId> pinned) {
        if (pinned.contains(record.meta().id())) {
            return true;
        }
        return !forceManual && record.meta().type() == SnapshotType.MANUAL_CHECKPOINT;
    }

    private static boolean hasDependentsIn(Map<SnapshotId, SnapshotRecord> pool, SnapshotId id) {
        for (SnapshotRecord candidate : pool.values()) {
            if (candidate.meta().requiredIds().contains(id)) {
                return true;
            }
        }
        return false;
    }

    private void requireAppendable(SnapshotMeta meta) {
        if (records.containsKey(meta.id())) {
            throw new IllegalArgumentException("Snapshot already exists: " + meta.id());
        }
        if (meta.sequence() <= maxSequence) {
            throw new IllegalArgumentException("Sequence " + meta.sequence() + " must exceed " + maxSequence);
        }
        meta.parentId().ifPresent(parent -> {
            if (!records.containsKey(parent)) {
                throw new IllegalArgumentException("Unknown parent snapshot " + parent);
            }
        });
        if (meta.kind() == SnapshotKind.INCREMENTAL) {
            SnapshotRecord base = records.get(meta.baseId());
            if (base == null || base.meta().kind() != SnapshotKind.BASE) {
                throw new IllegalArgumentException("Base snapshot " + meta.baseId() + " is missing or not a base");
            }
            SnapshotMeta parent = records.get(meta.parentId().orElseThrow()).meta();
            SnapshotId parentBase = parent.kind() == SnapshotKind.BASE ? parent.id() : parent.baseId();
            if (!parentBase.equals(meta.baseId())) {
                throw new IllegalArgumentException("Parent snapshot belongs to a different chain");
            }
        }
    }

    private void recover() throws IOException {
        deleteTemporaryFiles(root);
        deleteTemporaryFiles(snapshotsDirectory);
        Map<String, SnapshotRecord> known = loadManifest();
        Set<String> knownNames = new HashSet<>(known.keySet());
        Map<SnapshotId, SnapshotRecord> found = new HashMap<>();
        Set<String> foundNames = new HashSet<>();
        boolean changed = !Files.exists(manifestPath);
        try (DirectoryStream<Path> files = Files.newDirectoryStream(snapshotsDirectory, "*" + SNAPSHOT_EXTENSION)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                long size = Files.size(file);
                SnapshotRecord existing = known.get(name);
                if (existing != null && existing.sizeBytes() == size) {
                    accept(found, foundNames, existing);
                    continue;
                }
                changed = true;
                try {
                    SnapshotMeta meta = reader.readMeta(file);
                    accept(found, foundNames, new SnapshotRecord(meta, size, name));
                    recoveryNotes.add("Indexed " + name);
                } catch (CorruptSnapshotException | UnsupportedFormatException e) {
                    recoveryNotes.add("Skipped " + name + ": " + e.getMessage());
                }
            }
        }
        for (String name : knownNames) {
            if (!foundNames.contains(name)) {
                changed = true;
                recoveryNotes.add("Dropped missing file " + name);
            }
        }
        records.putAll(found);
        maxSequence = records.values().stream().mapToLong(r -> r.meta().sequence()).max().orElse(-1);
        for (SnapshotRecord record : records.values()) {
            for (SnapshotId required : record.meta().requiredIds()) {
                if (!records.containsKey(required)) {
                    recoveryNotes.add("Snapshot " + record.meta().id() + " is missing required snapshot " + required);
                }
            }
        }
        if (changed) {
            writeManifest();
        }
    }

    private void accept(Map<SnapshotId, SnapshotRecord> found, Set<String> foundNames, SnapshotRecord record) {
        SnapshotRecord previous = found.put(record.meta().id(), record);
        if (previous != null) {
            recoveryNotes.add("Duplicate snapshot id " + record.meta().id() + " in " + record.fileName());
            foundNames.remove(previous.fileName());
        }
        foundNames.add(record.fileName());
    }

    private Map<String, SnapshotRecord> loadManifest() throws IOException {
        Map<String, SnapshotRecord> known = new HashMap<>();
        if (!Files.exists(manifestPath)) {
            return known;
        }
        try {
            for (SnapshotRecord record : ManifestCodec.decode(Files.readAllBytes(manifestPath), registry)) {
                known.put(record.fileName(), record);
            }
        } catch (CorruptSnapshotException | UnsupportedFormatException e) {
            recoveryNotes.add("Manifest rebuilt: " + e.getMessage());
            known.clear();
        }
        return known;
    }

    private void writeManifest() throws IOException {
        AtomicFileWriter.write(manifestPath, ManifestCodec.encode(list(), registry));
    }

    private static void deleteTemporaryFiles(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*" + AtomicFileWriter.TEMP_SUFFIX)) {
            for (Path file : files) {
                Files.deleteIfExists(file);
            }
        }
    }
}
