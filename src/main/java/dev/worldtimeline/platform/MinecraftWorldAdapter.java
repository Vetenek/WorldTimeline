package dev.worldtimeline.platform;

import dev.worldtimeline.core.model.BlockKey;
import dev.worldtimeline.core.model.ChunkImage;
import dev.worldtimeline.core.model.ChunkKey;
import dev.worldtimeline.core.model.NbtBlob;
import dev.worldtimeline.core.model.PackedPos;
import dev.worldtimeline.core.model.SectionImage;
import dev.worldtimeline.core.restore.LiveChunkSource;
import dev.worldtimeline.core.restore.RestoreApplyResult;
import dev.worldtimeline.core.restore.RestoreFailure;
import dev.worldtimeline.core.restore.RestoreOp;
import dev.worldtimeline.core.restore.RestorePhase;
import dev.worldtimeline.core.restore.RestorePlan;
import dev.worldtimeline.core.track.WorldAdapter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.fluid.FluidState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Clearable;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MinecraftWorldAdapter implements WorldAdapter, LiveChunkSource {
    private static final Logger LOGGER = LoggerFactory.getLogger("worldtimeline");
    private static final int APPLY_FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;

    private final ServerWorld world;

    public MinecraftWorldAdapter(ServerWorld world) {
        this.world = world;
    }

    @Override
    public String dimensionId() {
        return world.getRegistryKey().getValue().toString();
    }

    @Override
    public Optional<ChunkImage> captureChunk(ChunkKey key) {
        WorldChunk chunk = loadedChunk(key);
        if (chunk == null) {
            return Optional.empty();
        }
        ChunkSection[] sections = chunk.getSectionArray();
        int bottom = chunk.getBottomSectionCoord();
        List<SectionImage> images = new ArrayList<>(sections.length);
        for (int i = 0; i < sections.length; i++) {
            images.add(captureSection(sections[i], bottom + i));
        }
        return Optional.of(new ChunkImage(key, images, new TreeMap<>(encodeBlockEntities(chunk))));
    }

    @Override
    public Optional<ChunkImage> capture(ChunkKey key) {
        return captureChunk(key);
    }

    @Override
    public Optional<Map<Long, NbtBlob>> readBlockEntities(ChunkKey key) {
        WorldChunk chunk = loadedChunk(key);
        return chunk == null ? Optional.empty() : Optional.of(encodeBlockEntities(chunk));
    }

    public RestoreApplyResult apply(RestorePlan plan) {
        if (!world.getServer().isOnThread()) {
            throw new IllegalStateException("Restore must execute on the server thread");
        }
        int appliedOps = 0;
        int skippedUnloaded = 0;
        List<RestoreFailure> failures = new ArrayList<>();
        Set<WorldChunk> dirtyChunks = new HashSet<>();
        List<BlockPos> fluidPositions = new ArrayList<>();
        List<BlockPos> comparatorPositions = new ArrayList<>();

        for (RestoreOp op : plan.ops()) {
            WorldChunk chunk = loadedChunk(ChunkKey.ofPacked(op.pos()));
            if (chunk == null) {
                skippedUnloaded++;
                continue;
            }
            BlockPos pos = new BlockPos(op.x(), op.y(), op.z());
            if (world.isOutOfHeightLimit(pos)) {
                failures.add(new RestoreFailure(op.pos(), op.phase(), "Outside world height limit"));
                continue;
            }
            try {
                if (op.changesBlock()) {
                    Optional<BlockState> resolved = BlockKeys.toBlockState(op.block());
                    if (resolved.isEmpty()) {
                        failures.add(new RestoreFailure(op.pos(), op.phase(), "Unknown block " + op.block().blockId()));
                        continue;
                    }
                    BlockState nextState = resolved.get();
                    clearAndRemoveBlockEntity(chunk, pos);
                    world.setBlockState(pos, nextState, APPLY_FLAGS);
                    dirtyChunks.add(chunk);
                    if (!nextState.getFluidState().isEmpty()) {
                        fluidPositions.add(pos.toImmutable());
                    }
                    if (!op.blockEntity().isAbsent()) {
                        applyBlockEntity(pos, op.blockEntity());
                    }
                    if (nextState.hasComparatorOutput()) {
                        comparatorPositions.add(pos.toImmutable());
                    }
                    appliedOps++;
                } else {
                    if (op.blockEntity().isAbsent()) {
                        clearAndRemoveBlockEntity(chunk, pos);
                        world.getChunkManager().markForUpdate(pos);
                    } else {
                        applyBlockEntity(pos, op.blockEntity());
                    }
                    dirtyChunks.add(chunk);
                    BlockState state = world.getBlockState(pos);
                    if (state.hasComparatorOutput()) {
                        comparatorPositions.add(pos.toImmutable());
                    }
                    appliedOps++;
                }
            } catch (IOException | RuntimeException e) {
                String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                failures.add(new RestoreFailure(op.pos(), op.phase(), message));
            }
        }

        for (WorldChunk chunk : dirtyChunks) {
            chunk.setNeedsSaving(true);
        }
        for (BlockPos pos : fluidPositions) {
            FluidState fluidState = world.getFluidState(pos);
            if (!fluidState.isEmpty()) {
                int delay = Math.max(1, fluidState.getFluid().getTickRate(world));
                world.scheduleFluidTick(pos, fluidState.getFluid(), delay);
            }
        }
        for (BlockPos pos : comparatorPositions) {
            BlockState state = world.getBlockState(pos);
            if (state.hasComparatorOutput()) {
                world.updateComparators(pos, state.getBlock());
            }
        }
        return new RestoreApplyResult(plan.ops().size(), appliedOps, skippedUnloaded, failures);
    }

    private void clearAndRemoveBlockEntity(WorldChunk chunk, BlockPos pos) {
        BlockEntity existing = chunk.getBlockEntity(pos);
        if (existing == null) {
            existing = world.getBlockEntity(pos);
        }
        if (existing != null) {
            Clearable.clear(existing);
            world.removeBlockEntity(pos);
        }
    }

    private void applyBlockEntity(BlockPos pos, NbtBlob blob) throws IOException {
        NbtCompound nbt = CanonicalNbt.decode(blob.toByteArray());
        nbt.putInt("x", pos.getX());
        nbt.putInt("y", pos.getY());
        nbt.putInt("z", pos.getZ());
        BlockState state = world.getBlockState(pos);
        BlockEntity existing = world.getBlockEntity(pos);
        String targetId = nbt.getString("id");
        if (existing != null) {
            Identifier existingId = BlockEntityType.getId(existing.getType());
            if (existingId != null && existingId.toString().equals(targetId)) {
                Clearable.clear(existing);
                existing.read(nbt, world.getRegistryManager());
                existing.markDirty();
                world.getChunkManager().markForUpdate(pos);
                return;
            }
            Clearable.clear(existing);
            world.removeBlockEntity(pos);
        }
        BlockEntity created = BlockEntity.createFromNbt(pos, state, nbt, world.getRegistryManager());
        if (created == null) {
            throw new IOException("Failed to create block entity " + targetId);
        }
        world.addBlockEntity(created);
        created.markDirty();
        world.getChunkManager().markForUpdate(pos);
    }

    private WorldChunk loadedChunk(ChunkKey key) {
        Chunk chunk = world.getChunk(key.x(), key.z(), ChunkStatus.FULL, false);
        return chunk instanceof WorldChunk worldChunk ? worldChunk : null;
    }

    private static SectionImage captureSection(ChunkSection section, int sectionY) {
        BlockKey[] blocks = new BlockKey[SectionImage.VOLUME];
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    blocks[PackedPos.localIndex(x, y, z)] = BlockKeys.of(section.getBlockState(x, y, z));
                }
            }
        }
        return SectionImage.fromBlocks(sectionY, blocks);
    }

    private Map<Long, NbtBlob> encodeBlockEntities(WorldChunk chunk) {
        Map<Long, NbtBlob> result = new HashMap<>();
        for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
            BlockPos pos = entry.getKey();
            if (pos.getY() < PackedPos.MIN_Y || pos.getY() > PackedPos.MAX_Y) {
                continue;
            }
            try {
                byte[] bytes = CanonicalNbt.encode(entry.getValue().createNbtWithIdentifyingData(world.getRegistryManager()));
                result.put(PackedPos.pack(pos.getX(), pos.getY(), pos.getZ()), NbtBlob.of(bytes));
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Skipping block entity at {} in {}: {}", pos, dimensionId(), e.toString());
            }
        }
        return result;
    }
}
