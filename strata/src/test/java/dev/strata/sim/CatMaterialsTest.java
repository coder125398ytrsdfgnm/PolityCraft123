package dev.strata.sim;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Surface materials that vanilla terrain actually generates. */
class CatMaterialsTest {
    @Test
    void badlandsLayersAreRock() {
        assertEquals(Cat.STONE, Cat.of(Material.TERRACOTTA));
        assertEquals(Cat.STONE, Cat.of(Material.ORANGE_TERRACOTTA));
        assertEquals(Cat.STONE, Cat.of(Material.WHITE_TERRACOTTA));
    }

    @Test
    void dirtPathIsSoil() {
        assertEquals(Cat.DIRT, Cat.of(Material.DIRT_PATH));
    }
}
