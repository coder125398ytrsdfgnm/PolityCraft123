package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class NaturalSiteClearProtectionTest {
   @Test
   void builtBlocksAreNeverNaturalCover() {
      Material[] built = new Material[]{
         Material.OAK_FENCE,
         Material.OAK_FENCE_GATE,
         Material.OAK_STAIRS,
         Material.OAK_SLAB,
         Material.STONE_BRICK_STAIRS,
         Material.GLASS,
         Material.GLASS_PANE,
         Material.LANTERN,
         Material.TORCH,
         Material.COBBLESTONE_WALL,
         Material.BRICK_WALL,
         Material.WHITE_CARPET,
         Material.IRON_BARS,
         Material.OAK_TRAPDOOR,
         Material.FLOWER_POT,
         Material.STONE_PRESSURE_PLATE,
         Material.LEVER,
         Material.STONE_BUTTON
      };

      for (Material m : built) {
         assertFalse(ConstructionService.isNaturalCover(m), m.name() + " must not be treated as natural cover");
      }
   }

   @Test
   void naturalVegetationIsStillCover() {
      Material[] natural = new Material[]{
         Material.SHORT_GRASS,
         Material.TALL_GRASS,
         Material.FERN,
         Material.POPPY,
         Material.OAK_SAPLING,
         Material.WHEAT
      };

      for (Material m : natural) {
         assertTrue(ConstructionService.isNaturalCover(m), m.name() + " is natural cover");
      }

      assertFalse(ConstructionService.isNaturalCover(Material.AIR));
      assertFalse(ConstructionService.isNaturalCover(Material.WATER));
      assertFalse(ConstructionService.isNaturalCover(Material.LAVA));
   }
}
