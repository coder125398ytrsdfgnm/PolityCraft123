package dev.strata.sim;

import org.bukkit.Material;

import java.util.Set;

/**
 * Material categories for the geological simulation.
 * resistance: how hard it is to erode (1 = soft).
 * repose: the steepest drop, in blocks, a column of this material can hold
 *         against one horizontal neighbour before it slumps.
 */
public enum Cat {
    STONE(0.90, 12, Material.STONE),
    DIRT(0.45, 3, Material.DIRT),
    GRASS(0.40, 3, Material.GRASS_BLOCK),
    SAND(0.20, 1, Material.SAND),
    GRAVEL(0.32, 2, Material.GRAVEL),
    CLAY(0.50, 3, Material.CLAY),
    SNOW(0.15, 1, Material.SNOW_BLOCK),
    ICE(0.10, 1, Material.ICE),
    OTHER(1.00, 99, Material.STONE);

    /** Values in ordinal order: avoids cloning the values array on every lookup. */
    static final Cat[] ALL = values();

    public final double resistance;
    public final int repose;
    public final Material block;

    Cat(double resistance, int repose, Material block) {
        this.resistance = resistance;
        this.repose = repose;
        this.block = block;
    }

    private static final Set<String> STONEY = Set.of(
            "STONE", "GRANITE", "DIORITE", "ANDESITE", "DEEPSLATE", "TUFF", "CALCITE",
            "DRIPSTONE_BLOCK", "SANDSTONE", "RED_SANDSTONE", "BASALT", "BLACKSTONE",
            "NETHERRACK", "END_STONE", "OBSIDIAN", "SMOOTH_BASALT", "TUFF_BRICKS"
    );

    public static Cat of(Material m) {
        if (m == null) return OTHER;
        String n = m.name();
        if (STONEY.contains(n) || n.endsWith("_ORE") || n.equals("TERRACOTTA") || n.endsWith("_TERRACOTTA")) {
            return STONE;
        }
        switch (n) {
            case "GRASS_BLOCK", "MOSS_BLOCK" -> { return GRASS; }
            case "DIRT", "COARSE_DIRT", "ROOTED_DIRT", "PODZOL", "MYCELIUM", "MUD", "DIRT_PATH",
                 "FARMLAND", "SOUL_SAND", "SOUL_SOIL" -> { return DIRT; }
            case "SAND", "RED_SAND", "SUSPICIOUS_SAND" -> { return SAND; }
            case "GRAVEL", "SUSPICIOUS_GRAVEL" -> { return GRAVEL; }
            case "CLAY" -> { return CLAY; }
            case "SNOW_BLOCK" -> { return SNOW; }
            case "ICE", "PACKED_ICE", "BLUE_ICE", "FROSTED_ICE" -> { return ICE; }
            default -> { return OTHER; }
        }
    }

    /** Plants, trees, snow layers and anything else that is not ground. */
    public static boolean isVegetation(Material m) {
        if (m == null) return false;
        String n = m.name();
        if (n.equals("SNOW") || n.equals("SHORT_GRASS") || n.equals("TALL_GRASS") || n.equals("FERN")
                || n.equals("LARGE_FERN") || n.equals("DEAD_BUSH") || n.equals("SEAGRASS")
                || n.equals("TALL_SEAGRASS") || n.equals("KELP") || n.equals("KELP_PLANT")
                || n.equals("BAMBOO") || n.equals("SUGAR_CANE") || n.equals("CACTUS") || n.equals("VINE")
                || n.equals("LILY_PAD") || n.equals("GLOW_LICHEN") || n.equals("MOSS_CARPET")
                || n.equals("SWEET_BERRY_BUSH") || n.equals("LARGE_DRIPSTONE") || n.equals("POINTED_DRIPSTONE")
                || n.equals("HANGING_ROOTS") || n.equals("PINK_PETALS") || n.equals("LEAF_LITTER")) {
            return true;
        }
        return n.endsWith("_LEAVES") || n.endsWith("_LOG") || n.endsWith("_WOOD")
                || n.endsWith("_SAPLING") || n.endsWith("_TULIP") || n.endsWith("_MUSHROOM")
                || n.equals("DANDELION") || n.equals("POPPY") || n.equals("BLUE_ORCHID")
                || n.equals("ALLIUM") || n.equals("AZURE_BLUET") || n.equals("OXEYE_DAISY")
                || n.equals("CORNFLOWER") || n.equals("LILAC") || n.equals("ROSE_BUSH")
                || n.equals("PEONY") || n.equals("SUNFLOWER");
    }
}
