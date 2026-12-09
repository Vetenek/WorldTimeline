package dev.worldtimeline.core.restore;

import dev.worldtimeline.core.model.BlockKey;
import java.util.Set;

public enum PlacementClass {
    SUPPORT,
    FLUID,
    ATTACHED;

    private static final Set<String> FLUIDS = Set.of("minecraft:water", "minecraft:lava", "minecraft:bubble_column");
    private static final Set<String> EXACT = Set.of("minecraft:ladder", "minecraft:lever", "minecraft:vine",
            "minecraft:tripwire", "minecraft:tripwire_hook", "minecraft:redstone_wire", "minecraft:repeater",
            "minecraft:comparator", "minecraft:rail", "minecraft:snow", "minecraft:short_grass", "minecraft:tall_grass",
            "minecraft:fern", "minecraft:large_fern", "minecraft:dead_bush", "minecraft:sugar_cane", "minecraft:kelp",
            "minecraft:kelp_plant", "minecraft:seagrass", "minecraft:tall_seagrass", "minecraft:cactus",
            "minecraft:bamboo", "minecraft:lily_pad", "minecraft:sweet_berry_bush", "minecraft:nether_wart",
            "minecraft:wheat", "minecraft:carrots", "minecraft:potatoes", "minecraft:beetroots",
            "minecraft:dandelion", "minecraft:poppy", "minecraft:cornflower", "minecraft:lily_of_the_valley",
            "minecraft:sunflower", "minecraft:lilac", "minecraft:rose_bush", "minecraft:peony",
            "minecraft:brown_mushroom", "minecraft:red_mushroom", "minecraft:glow_lichen", "minecraft:sculk_vein",
            "minecraft:fire", "minecraft:soul_fire", "minecraft:end_rod", "minecraft:lightning_rod");
    private static final String[] SUFFIXES = {"_torch", "_sign", "_hanging_sign", "_button", "_door", "_pressure_plate",
            "_carpet", "_rail", "_banner", "_sapling", "_tulip", "_orchid", "_bluet", "_allium", "_azalea",
            "_head", "_skull", "_candle", "_bed", "_coral_fan", "_wall_fan", "_pickle"};

    public static PlacementClass of(BlockKey key) {
        String id = key.blockId();
        if (FLUIDS.contains(id)) {
            return FLUID;
        }
        if (EXACT.contains(id) || id.equals("minecraft:torch")) {
            return ATTACHED;
        }
        for (String suffix : SUFFIXES) {
            if (id.endsWith(suffix)) {
                return ATTACHED;
            }
        }
        return SUPPORT;
    }
}
