package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class LevelingFillRulesTest {
   @Test
   void levelTargetIsFilledUpToTheBlockBelowTheBuildBase() {
      assertEquals(63, ConstructionService.levelFillTop(64));
      assertTrue(ConstructionService.needsLevelFill(63, 64));
      assertFalse(ConstructionService.needsLevelFill(64, 64));
      assertFalse(ConstructionService.needsLevelFill(65, 64));
   }

   @Test
   void deepDepressionStillFills() {
      assertTrue(ConstructionService.needsLevelFill(40, 64));
      assertTrue(ConstructionService.needsLevelFill(56, 64));
      assertTrue(ConstructionService.needsLevelFill(57, 64));
   }

   @Test
   void grassColumnLayersGrassDirtAndStone() {
      int fillTop = ConstructionService.levelFillTop(64);
      List<Material> column = new ArrayList<>();
      for (int y = 40; y <= fillTop; y++) {
         column.add(ConstructionService.levelFillMaterial(y, fillTop, Material.GRASS_BLOCK));
      }

      assertEquals(24, column.size());
      assertEquals(Material.GRASS_BLOCK, column.get(column.size() - 1));
      assertEquals(Material.DIRT, column.get(column.size() - 2));
      assertEquals(Material.DIRT, column.get(column.size() - 3));
      assertEquals(Material.DIRT, column.get(column.size() - 4));
      assertEquals(Material.STONE, column.get(column.size() - 5));
      assertEquals(Material.STONE, column.get(0));
   }

   @Test
   void sandColumnKeepsSandSurfaceAndSubsoil() {
      int fillTop = ConstructionService.levelFillTop(70);
      assertEquals(Material.SAND, ConstructionService.levelFillMaterial(fillTop, fillTop, Material.SAND));
      assertEquals(Material.SAND, ConstructionService.levelFillMaterial(fillTop - 1, fillTop, Material.SAND));
      assertEquals(Material.STONE, ConstructionService.levelFillMaterial(fillTop - 4, fillTop, Material.SAND));
      assertEquals(Material.RED_SAND, ConstructionService.levelFillMaterial(fillTop, fillTop, Material.RED_SAND));
   }

   @Test
   void singleBlockDipIsFilled() {
      int fillTop = ConstructionService.levelFillTop(64);
      assertEquals(Material.GRASS_BLOCK, ConstructionService.levelFillMaterial(fillTop, fillTop, Material.GRASS_BLOCK));
   }

   @Test
   void entityBoundingBoxBlocksOnlyTheBlocksItOverlaps() {
      assertTrue(ConstructionService.boxOverlapsBlock(10.3, 64.0, 10.3, 10.9, 65.9, 10.9, 10, 64, 10));
      assertTrue(ConstructionService.boxOverlapsBlock(10.3, 64.0, 10.3, 10.9, 65.9, 10.9, 10, 65, 10));
      assertFalse(ConstructionService.boxOverlapsBlock(10.3, 64.0, 10.3, 10.9, 65.9, 10.9, 10, 66, 10));
      assertTrue(ConstructionService.boxOverlapsBlock(10.9, 64.0, 10.3, 11.4, 65.9, 10.9, 11, 64, 10));
      assertFalse(ConstructionService.boxOverlapsBlock(11.0, 64.0, 10.3, 11.6, 65.9, 10.9, 10, 64, 10));
   }
}
