package dev.worldtimeline.platform;

import dev.worldtimeline.core.model.BlockKey;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;

public final class BlockKeys {
    private static final Map<BlockState, BlockKey> CACHE = new ConcurrentHashMap<>();
    private static final Map<BlockKey, BlockState> REVERSE_CACHE = new ConcurrentHashMap<>();

    private BlockKeys() {
    }

    public static BlockKey of(BlockState state) {
        BlockKey cached = CACHE.get(state);
        if (cached != null) {
            return cached;
        }
        Map<String, String> properties = new TreeMap<>();
        for (Property<?> property : state.getProperties()) {
            properties.put(property.getName(), valueName(property, state));
        }
        BlockKey key = BlockKey.of(Registries.BLOCK.getId(state.getBlock()).toString(), properties);
        CACHE.put(state, key);
        return key;
    }

    public static Optional<BlockState> toBlockState(BlockKey key) {
        BlockState cached = REVERSE_CACHE.get(key);
        if (cached != null) {
            return Optional.of(cached);
        }
        Identifier id = Identifier.tryParse(key.blockId());
        if (id == null) {
            return Optional.empty();
        }
        Optional<Block> block = Registries.BLOCK.getOrEmpty(id);
        if (block.isEmpty()) {
            return Optional.empty();
        }
        BlockState state = block.get().getDefaultState();
        StateManager<Block, BlockState> manager = block.get().getStateManager();
        for (Map.Entry<String, String> entry : key.properties().entrySet()) {
            Property<?> property = manager.getProperty(entry.getKey());
            if (property != null) {
                state = applyProperty(state, property, entry.getValue());
            }
        }
        REVERSE_CACHE.put(key, state);
        return Optional.of(state);
    }

    private static <T extends Comparable<T>> String valueName(Property<T> property, BlockState state) {
        return property.name(state.get(property));
    }

    private static <T extends Comparable<T>> BlockState applyProperty(BlockState state, Property<T> property, String value) {
        return property.parse(value).map(parsed -> state.with(property, parsed)).orElse(state);
    }
}
