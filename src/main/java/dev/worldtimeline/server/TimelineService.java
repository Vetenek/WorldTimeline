package dev.worldtimeline.server;

import dev.worldtimeline.core.area.CuboidSelection;
import dev.worldtimeline.core.config.TrackingConfigStore;
import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.storage.DimensionRepository;
import dev.worldtimeline.core.storage.RetentionPolicyStore;
import dev.worldtimeline.core.track.LoadedChunkIndex;
import dev.worldtimeline.core.track.TrackingEngine;
import dev.worldtimeline.platform.BlockKeys;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TimelineService {
    private static final Logger LOGGER = LoggerFactory.getLogger("worldtimeline");
    private static final String ROOT_DIRECTORY = "worldtimeline";
    private static volatile TimelineService active;

    private final MinecraftServer server;
    private final Map<RegistryKey<World>, LoadedChunkIndex> indexes = new HashMap<>();
    private final Map<RegistryKey<World>, DimensionTimeline> timelines = new HashMap<>();
    private final Map<UUID, CuboidSelection> selections = new HashMap<>();
    private int tickCounter;
    private boolean hookFailureLogged;

    private TimelineService(MinecraftServer server) {
        this.server = server;
    }

    public static void install(MinecraftServer server) {
        active = new TimelineService(server);
    }

    public static void uninstall() {
        TimelineService service = active;
        active = null;
        if (service != null) {
            service.shutdown();
        }
    }

    public static Optional<TimelineService> current() {
        return Optional.ofNullable(active);
    }

    public static void blockChanged(World world, BlockPos pos, BlockState before, BlockState after) {
        TimelineService service = active;
        if (service != null && world instanceof ServerWorld serverWorld) {
            service.recordBlockChange(serverWorld, pos, before, after);
        }
    }

    public void start() {
        for (ServerWorld world : server.getWorlds()) {
            Path directory = directoryFor(world);
            if (Files.exists(directory.resolve(TrackingConfigStore.FILE_NAME))
                    || Files.exists(directory.resolve(DimensionRepository.MANIFEST_FILE))
                    || Files.exists(directory.resolve(RetentionPolicyStore.FILE_NAME))) {
                try {
                    open(world);
                } catch (IOException e) {
                    LOGGER.error("Could not open WorldTimeline data for {}", world.getRegistryKey().getValue(), e);
                }
            }
        }
    }

    public Optional<DimensionTimeline> timeline(ServerWorld world) {
        return Optional.ofNullable(timelines.get(world.getRegistryKey()));
    }

    public DimensionTimeline open(ServerWorld world) throws IOException {
        DimensionTimeline existing = timelines.get(world.getRegistryKey());
        if (existing != null) {
            return existing;
        }
        Path directory = directoryFor(world);
        Files.createDirectories(directory);
        DimensionTimeline created = new DimensionTimeline(world, index(world), this, directory);
        timelines.put(world.getRegistryKey(), created);
        return created;
    }

    public CuboidSelection selection(UUID player) {
        return selections.computeIfAbsent(player, id -> new CuboidSelection());
    }

    public void onChunkLoad(ServerWorld world, WorldChunk chunk) {
        ChunkKey key = new ChunkKey(chunk.getPos().x, chunk.getPos().z);
        index(world).add(key);
        DimensionTimeline timeline = timelines.get(world.getRegistryKey());
        if (timeline != null) {
            timeline.engine().onChunkLoaded(key);
        }
    }

    public void onChunkUnload(ServerWorld world, WorldChunk chunk) {
        ChunkKey key = new ChunkKey(chunk.getPos().x, chunk.getPos().z);
        DimensionTimeline timeline = timelines.get(world.getRegistryKey());
        if (timeline != null) {
            timeline.engine().onChunkUnloading(key);
        }
        index(world).remove(key);
    }

    public void onTick() {
        tickCounter++;
        for (DimensionTimeline timeline : timelines.values()) {
            timeline.tick(tickCounter);
        }
    }

    public void onDisconnect() {
        for (DimensionTimeline timeline : timelines.values()) {
            timeline.onDisconnect();
        }
    }

    public void notifyPlayers(ServerWorld world, String message, boolean chat) {
        Text text = Text.literal("[WorldTimeline] " + message);
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (player.getServerWorld() == world) {
                player.sendMessage(text, !chat);
            }
        }
        LOGGER.info("{}: {}", world.getRegistryKey().getValue(), message);
    }

    public void log(ServerWorld world, String message) {
        LOGGER.warn("{}: {}", world.getRegistryKey().getValue(), message);
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double value = bytes / 1024.0;
        String[] units = {"KB", "MB", "GB", "TB"};
        int unit = 0;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024;
            unit++;
        }
        return String.format(java.util.Locale.ROOT, "%.1f %s", value, units[unit]);
    }

    private void recordBlockChange(ServerWorld world, BlockPos pos, BlockState before, BlockState after) {
        DimensionTimeline timeline = timelines.get(world.getRegistryKey());
        if (timeline == null || !server.isOnThread()) {
            return;
        }
        TrackingEngine engine = timeline.engine();
        if (!engine.tracksBlock(pos.getX(), pos.getY(), pos.getZ())) {
            return;
        }
        try {
            BlockKey previousKey = BlockKeys.of(before);
            BlockKey nextKey = BlockKeys.of(after);
            engine.recordBlock(pos.getX(), pos.getY(), pos.getZ(), previousKey, nextKey);
        } catch (RuntimeException e) {
            if (!hookFailureLogged) {
                hookFailureLogged = true;
                LOGGER.error("Failed to record a block change; further failures are not logged", e);
            }
        }
    }

    private void shutdown() {
        for (DimensionTimeline timeline : timelines.values()) {
            try {
                timeline.shutdown();
            } catch (RuntimeException e) {
                LOGGER.error("Failed to shut down timeline for {}", timeline.world().getRegistryKey().getValue(), e);
            }
        }
        timelines.clear();
        indexes.clear();
    }

    private LoadedChunkIndex index(ServerWorld world) {
        return indexes.computeIfAbsent(world.getRegistryKey(), key -> new LoadedChunkIndex());
    }

    private Path directoryFor(ServerWorld world) {
        var id = world.getRegistryKey().getValue();
        return server.getSavePath(WorldSavePath.ROOT).resolve(ROOT_DIRECTORY).resolve(id.getNamespace()).resolve(id.getPath());
    }
}
