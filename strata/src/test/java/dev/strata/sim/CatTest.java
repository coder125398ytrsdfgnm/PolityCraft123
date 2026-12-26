package dev.strata.sim;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatTest {

    @Test
    void bedrockStoneAndOresAreStone() {
        for (Material m : new Material[]{
                Material.STONE, Material.GRANITE, Material.DIORITE, Material.ANDESITE,
                Material.DEEPSLATE, Material.TUFF, Material.SANDSTONE, Material.BASALT,
                Material.OBSIDIAN, Material.COAL_ORE, Material.DIAMOND_ORE, Material.DEEPSLATE_IRON_ORE}) {
            assertEquals(Cat.STONE, Cat.of(m), m.name());
        }
    }

    @Test
    void looseGroundHasItsOwnClass() {
        assertEquals(Cat.GRASS, Cat.of(Material.GRASS_BLOCK));
        assertEquals(Cat.GRASS, Cat.of(Material.MOSS_BLOCK));
        assertEquals(Cat.DIRT, Cat.of(Material.DIRT));
        assertEquals(Cat.DIRT, Cat.of(Material.COARSE_DIRT));
        assertEquals(Cat.DIRT, Cat.of(Material.PODZOL));
        assertEquals(Cat.DIRT, Cat.of(Material.MUD));
        assertEquals(Cat.SAND, Cat.of(Material.SAND));
        assertEquals(Cat.SAND, Cat.of(Material.RED_SAND));
        assertEquals(Cat.GRAVEL, Cat.of(Material.GRAVEL));
        assertEquals(Cat.CLAY, Cat.of(Material.CLAY));
        assertEquals(Cat.SNOW, Cat.of(Material.SNOW_BLOCK));
        assertEquals(Cat.ICE, Cat.of(Material.ICE));
        assertEquals(Cat.ICE, Cat.of(Material.PACKED_ICE));
        assertEquals(Cat.ICE, Cat.of(Material.BLUE_ICE));
    }

    @Test
    void builtAndUnknownBlocksAreOther() {
        for (Material m : new Material[]{
                Material.OAK_PLANKS, Material.COBBLESTONE, Material.STONE_BRICKS, Material.BRICKS,
                Material.GLASS, Material.CHEST, Material.WHITE_WOOL, Material.IRON_BLOCK, null}) {
            assertEquals(Cat.OTHER, Cat.of(m), String.valueOf(m));
        }
    }

    @Test
    void vegetationIsNotGround() {
        assertTrue(Cat.isVegetation(Material.SHORT_GRASS));
        assertTrue(Cat.isVegetation(Material.TALL_GRASS));
        assertTrue(Cat.isVegetation(Material.OAK_LEAVES));
        assertTrue(Cat.isVegetation(Material.OAK_LOG));
        assertTrue(Cat.isVegetation(Material.DANDELION));
        assertTrue(Cat.isVegetation(Material.SNOW));
        assertTrue(Cat.isVegetation(Material.KELP));
        assertFalse(Cat.isVegetation(Material.STONE));
        assertFalse(Cat.isVegetation(Material.DIRT));
        assertFalse(Cat.isVegetation(Material.SAND));
        assertFalse(Cat.isVegetation(null));
    }

    @Test
    void reposeAndResistanceOrdering() {
        assertTrue(Cat.SAND.repose < Cat.GRAVEL.repose);
        assertTrue(Cat.GRAVEL.repose < Cat.DIRT.repose);
        assertTrue(Cat.DIRT.repose < Cat.STONE.repose);
        assertTrue(Cat.STONE.resistance > Cat.SAND.resistance);
        assertTrue(Cat.OTHER.repose > Cat.STONE.repose);
    }
}
