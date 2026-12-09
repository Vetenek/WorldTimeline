package dev.worldtimeline.core.storage;

import dev.worldtimeline.core.model.SnapshotId;
import dev.worldtimeline.core.model.SnapshotKind;
import dev.worldtimeline.core.model.SnapshotMeta;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public final class SnapshotArchive {
    public static final int FORMAT_VERSION = 1;

    private static final String ARCHIVE_PROPERTIES = "archive.properties";
    private static final String SNAPSHOTS_PREFIX = DimensionRepository.SNAPSHOT_DIRECTORY + "/";
    private static final int MAX_ENTRIES = 1 << 16;
    private static final int MAX_SMALL_ENTRY_BYTES = 16 * 1024 * 1024;
    private static final long MAX_SNAPSHOT_ENTRY_BYTES = 1L << 30;
    private static final int IO_BUFFER = 64 * 1024;

    private SnapshotArchive() {
    }

    public record ExportResult(Optional<SnapshotId> targetId, List<SnapshotId> exportedIds, Path archiveFile, long archiveBytes) {
    }

    public record ImportResult(List<SnapshotId> importedIds, List<SnapshotId> skippedIds, String dimension) {
    }

    public static ExportResult exportChain(DimensionRepository repository, SnapshotId targetId, Path archiveFile) throws IOException {
        List<SnapshotRecord> chain = resolveChain(repository, targetId);
        return writeArchive(repository, Optional.of(targetId), chain, archiveFile);
    }

    public static ExportResult exportAll(DimensionRepository repository, Path archiveFile) throws IOException {
        List<SnapshotRecord> all = repository.list();
        if (all.isEmpty()) {
            throw new IllegalArgumentException("No snapshots available to export");
        }
        return writeArchive(repository, Optional.empty(), all, archiveFile);
    }

    public static ImportResult importArchive(DimensionRepository repository, Path archiveFile, CompressionSettings settings,
                                             Optional<String> expectedDimension) throws IOException {
        if (!Files.isRegularFile(archiveFile)) {
            throw new NoSuchElementException("Archive file not found: " + archiveFile);
        }
        SchemaRegistry registry = SchemaRegistry.standard();
        SnapshotFileReader reader = new SnapshotFileReader(registry);
        Path tempDir = Files.createTempDirectory("wt-archive-import-");
        try {
            List<SnapshotRecord> manifestRecords;
            Map<String, Path> extractedFiles = new HashMap<>();
            try (ZipFile zip = new ZipFile(archiveFile.toFile(), StandardCharsets.UTF_8)) {
                manifestRecords = readAndExtract(zip, tempDir, registry, extractedFiles);
            }
            if (manifestRecords.isEmpty()) {
                throw new CorruptSnapshotException("Archive manifest contains no snapshots");
            }
            List<SnapshotRecord> sorted = new ArrayList<>(manifestRecords);
            sorted.sort(Comparator.comparingLong(r -> r.meta().sequence()));
            Map<SnapshotId, LoadedSnapshot> loadedById = new LinkedHashMap<>();
            String dimension = null;
            for (SnapshotRecord record : sorted) {
                Path file = extractedFiles.get(record.fileName());
                if (file == null) {
                    throw new CorruptSnapshotException("Missing snapshot file in archive: " + record.fileName());
                }
                LoadedSnapshot loaded = reader.read(file);
                if (!loaded.meta().equals(record.meta())) {
                    throw new CorruptSnapshotException("Archive snapshot metadata mismatch for " + record.fileName());
                }
                if (dimension == null) {
                    dimension = loaded.meta().dimension();
                } else if (!dimension.equals(loaded.meta().dimension())) {
                    throw new CorruptSnapshotException("Archive mixes multiple dimensions");
                }
                if (expectedDimension.isPresent() && !expectedDimension.get().equals(dimension)) {
                    throw new IllegalArgumentException("Archive dimension " + dimension + " does not match " + expectedDimension.get());
                }
                if (loadedById.put(loaded.meta().id(), loaded) != null) {
                    throw new CorruptSnapshotException("Duplicate snapshot id in archive: " + loaded.meta().id());
                }
            }
            validateExistingDimension(repository, dimension);
            validateDependencies(repository, loadedById);
            List<SnapshotId> importedIds = new ArrayList<>();
            List<SnapshotId> skippedIds = new ArrayList<>();
            for (LoadedSnapshot loaded : loadedById.values()) {
                SnapshotMeta meta = loaded.meta();
                if (repository.find(meta.id()).isPresent()) {
                    skippedIds.add(meta.id());
                    continue;
                }
                Optional<SnapshotId> parentId = meta.parentId();
                if (meta.kind() == SnapshotKind.BASE && parentId.isPresent() && repository.find(parentId.get()).isEmpty()) {
                    parentId = Optional.empty();
                }
                SnapshotMeta importedMeta = new SnapshotMeta(
                        meta.id(),
                        repository.nextSequence(),
                        meta.createdAtEpochMillis(),
                        meta.type(),
                        meta.kind(),
                        meta.dimension(),
                        meta.areaSummary(),
                        meta.baseId(),
                        parentId,
                        meta.changedBlocks(),
                        meta.modifiedBlockEntities(),
                        meta.description());
                repository.append(importedMeta, loaded.body(), settings);
                importedIds.add(meta.id());
            }
            return new ImportResult(List.copyOf(importedIds), List.copyOf(skippedIds), dimension);
        } finally {
            deleteDirectory(tempDir);
        }
    }

    private static ExportResult writeArchive(DimensionRepository repository, Optional<SnapshotId> targetId,
                                             List<SnapshotRecord> records, Path archiveFile) throws IOException {
        SchemaRegistry registry = SchemaRegistry.standard();
        List<SnapshotRecord> ordered = new ArrayList<>(records);
        ordered.sort(Comparator.comparingLong(r -> r.meta().sequence()));
        String dimension = ordered.get(0).meta().dimension();
        byte[] manifestBytes = ManifestCodec.encode(ordered, registry);
        byte[] propertiesBytes = encodeProperties(targetId, dimension, System.currentTimeMillis());
        AtomicFileWriter.write(archiveFile, out -> {
            try (ZipOutputStream zip = new ZipOutputStream(new NonClosingOutputStream(out), StandardCharsets.UTF_8)) {
                writeEntry(zip, ARCHIVE_PROPERTIES, propertiesBytes);
                writeEntry(zip, DimensionRepository.MANIFEST_FILE, manifestBytes);
                byte[] buffer = new byte[IO_BUFFER];
                for (SnapshotRecord record : ordered) {
                    Path source = repository.pathOf(record);
                    if (!Files.isRegularFile(source)) {
                        throw new NoSuchElementException("Missing snapshot file " + record.fileName());
                    }
                    zip.putNextEntry(new ZipEntry(SNAPSHOTS_PREFIX + record.fileName()));
                    try (InputStream in = Files.newInputStream(source)) {
                        int read;
                        while ((read = in.read(buffer)) >= 0) {
                            zip.write(buffer, 0, read);
                        }
                    }
                    zip.closeEntry();
                }
            }
        });
        List<SnapshotId> exportedIds = ordered.stream().map(r -> r.meta().id()).toList();
        return new ExportResult(targetId, exportedIds, archiveFile.toAbsolutePath(), Files.size(archiveFile));
    }

    private static List<SnapshotRecord> resolveChain(DimensionRepository repository, SnapshotId targetId) throws IOException {
        SnapshotRecord current = repository.find(targetId)
                .orElseThrow(() -> new NoSuchElementException("Unknown snapshot " + targetId));
        List<SnapshotRecord> reversed = new ArrayList<>();
        Set<SnapshotId> visited = new HashSet<>();
        while (true) {
            if (!visited.add(current.meta().id())) {
                throw new CorruptSnapshotException("Cycle in snapshot chain at " + current.meta().id());
            }
            reversed.add(current);
            if (current.meta().kind() == SnapshotKind.BASE) {
                break;
            }
            SnapshotId parentId = current.meta().parentId()
                    .orElseThrow(() -> new CorruptSnapshotException("Incremental snapshot missing parent"));
            current = repository.find(parentId)
                    .orElseThrow(() -> new NoSuchElementException("Missing required parent snapshot " + parentId));
        }
        Collections.reverse(reversed);
        return reversed;
    }

    private static List<SnapshotRecord> readAndExtract(ZipFile zip, Path tempDir, SchemaRegistry registry,
                                                       Map<String, Path> extractedFiles) throws IOException {
        int entries = 0;
        byte[] manifestBytes = null;
        byte[] propertiesBytes = null;
        Enumeration<? extends ZipEntry> enumeration = zip.entries();
        while (enumeration.hasMoreElements()) {
            ZipEntry entry = enumeration.nextElement();
            if (++entries > MAX_ENTRIES) {
                throw new CorruptSnapshotException("Archive contains too many entries");
            }
            String name = entry.getName();
            validateEntryName(name);
            if (entry.isDirectory()) {
                continue;
            }
            if (name.equals(DimensionRepository.MANIFEST_FILE)) {
                manifestBytes = readBounded(zip, entry, MAX_SMALL_ENTRY_BYTES);
            } else if (name.equals(ARCHIVE_PROPERTIES)) {
                propertiesBytes = readBounded(zip, entry, MAX_SMALL_ENTRY_BYTES);
            } else if (name.startsWith(SNAPSHOTS_PREFIX) && name.endsWith(DimensionRepository.SNAPSHOT_EXTENSION)) {
                String fileName = name.substring(SNAPSHOTS_PREFIX.length());
                if (fileName.contains("/") || fileName.contains("\\")) {
                    throw new CorruptSnapshotException("Invalid snapshot entry path: " + name);
                }
                Path target = tempDir.resolve(fileName).normalize();
                if (!target.startsWith(tempDir)) {
                    throw new CorruptSnapshotException("Unsafe archive path: " + name);
                }
                copyBounded(zip, entry, target, MAX_SNAPSHOT_ENTRY_BYTES);
                if (extractedFiles.put(fileName, target) != null) {
                    throw new CorruptSnapshotException("Duplicate snapshot entry: " + fileName);
                }
            } else {
                throw new CorruptSnapshotException("Unexpected archive entry: " + name);
            }
        }
        if (propertiesBytes != null) {
            validateProperties(propertiesBytes);
        }
        if (manifestBytes == null) {
            throw new CorruptSnapshotException("Archive is missing " + DimensionRepository.MANIFEST_FILE);
        }
        List<SnapshotRecord> records = ManifestCodec.decode(manifestBytes, registry);
        if (records.size() != extractedFiles.size()) {
            throw new CorruptSnapshotException("Archive snapshot file count does not match manifest");
        }
        return records;
    }

    private static void validateExistingDimension(DimensionRepository repository, String dimension) {
        List<SnapshotRecord> existing = repository.list();
        if (!existing.isEmpty() && !existing.get(0).meta().dimension().equals(dimension)) {
            throw new IllegalArgumentException("Archive dimension " + dimension + " does not match repository dimension "
                    + existing.get(0).meta().dimension());
        }
    }

    private static void validateDependencies(DimensionRepository repository, Map<SnapshotId, LoadedSnapshot> loaded)
            throws CorruptSnapshotException {
        Set<SnapshotId> available = new HashSet<>();
        for (SnapshotRecord existing : repository.list()) {
            available.add(existing.meta().id());
        }
        for (LoadedSnapshot entry : loaded.values()) {
            SnapshotMeta meta = entry.meta();
            for (SnapshotId required : meta.requiredIds()) {
                if (!available.contains(required)) {
                    throw new CorruptSnapshotException("Snapshot " + meta.id() + " requires missing snapshot " + required);
                }
            }
            available.add(meta.id());
        }
    }

    private static void validateEntryName(String name) throws CorruptSnapshotException {
        if (name.isEmpty() || name.startsWith("/") || name.startsWith("\\") || name.contains("..") || name.contains("\\")) {
            throw new CorruptSnapshotException("Unsafe archive entry name: " + name);
        }
    }

    private static void validateProperties(byte[] bytes) throws IOException {
        Properties props = new Properties();
        try (InputStreamReader reader = new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        String version = props.getProperty("formatVersion");
        if (version == null || !version.equals(Integer.toString(FORMAT_VERSION))) {
            throw new UnsupportedFormatException("Unsupported archive format version: " + version);
        }
    }

    private static byte[] encodeProperties(Optional<SnapshotId> targetId, String dimension, long exportedAt) throws IOException {
        Properties props = new Properties();
        props.setProperty("formatVersion", Integer.toString(FORMAT_VERSION));
        props.setProperty("dimension", dimension);
        props.setProperty("exportedAtEpochMillis", Long.toString(exportedAt));
        targetId.ifPresent(id -> props.setProperty("targetId", id.toString()));
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (OutputStreamWriter writer = new OutputStreamWriter(buffer, StandardCharsets.UTF_8)) {
            props.store(writer, "WorldTimeline snapshot archive");
        }
        return buffer.toByteArray();
    }

    private static void writeEntry(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static byte[] readBounded(ZipFile zip, ZipEntry entry, int maxBytes) throws IOException {
        long declared = entry.getSize();
        if (declared > maxBytes) {
            throw new CorruptSnapshotException("Archive entry too large: " + entry.getName());
        }
        try (InputStream in = zip.getInputStream(entry)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(buffer)) >= 0) {
                total += read;
                if (total > maxBytes) {
                    throw new CorruptSnapshotException("Archive entry exceeds size limit: " + entry.getName());
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    private static void copyBounded(ZipFile zip, ZipEntry entry, Path target, long maxBytes) throws IOException {
        long declared = entry.getSize();
        if (declared > maxBytes) {
            throw new CorruptSnapshotException("Snapshot archive entry too large: " + entry.getName());
        }
        try (InputStream in = zip.getInputStream(entry); var out = Files.newOutputStream(target)) {
            byte[] buffer = new byte[IO_BUFFER];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) >= 0) {
                total += read;
                if (total > maxBytes) {
                    throw new CorruptSnapshotException("Snapshot archive entry exceeds size limit: " + entry.getName());
                }
                out.write(buffer, 0, read);
            }
        }
    }

    private static void deleteDirectory(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (var stream = Files.walk(dir)) {
            List<Path> paths = stream.sorted(Comparator.reverseOrder()).toList();
            for (Path path : paths) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            return;
        }
    }
}
