package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class TownPlannerRoadSiteTest {
   @Test
   void onlyDirtAndModernStoneCountAsPaths() {
      assertTrue(TownPlanner.isPathMat(Material.DIRT_PATH));
      assertTrue(TownPlanner.isPathMat(Material.STONE_BRICKS));
      assertFalse(TownPlanner.isPathMat(Material.COBBLESTONE));
      assertFalse(TownPlanner.isPathMat(Material.MOSSY_COBBLESTONE));
      assertFalse(TownPlanner.isPathMat(Material.GRAVEL));
      assertFalse(TownPlanner.isPathMat(Material.SMOOTH_SANDSTONE));
      assertFalse(TownPlanner.isPathMat(Material.PACKED_MUD));
      assertFalse(TownPlanner.isPathMat(Material.GRASS_BLOCK));
   }

   @Test
   void roadBlueprintsAreRejectedOnSteepTerrain() {
      assertTrue(TownPlanner.roadSiteMeetsTerrain("road-segment", 0, 64, 64, true));
      assertTrue(TownPlanner.roadSiteMeetsTerrain("road-segment", 1, 64, 65, true));
      assertFalse(TownPlanner.roadSiteMeetsTerrain("road-segment", 2, 64, 64, true));
      assertFalse(TownPlanner.roadSiteMeetsTerrain("road-segment", 0, 64, 66, true));
      assertFalse(TownPlanner.roadSiteMeetsTerrain("road-segment", 2, 64, 64, false));
      assertTrue(TownPlanner.roadSiteMeetsTerrain("road-segment", 0, 64, 64, false));
      assertFalse(TownPlanner.roadSiteMeetsTerrain("road-segment", 0, 64, 62, true));
   }

   @Test
   void nonRoadBlueprintsIgnoreRoadTerrainGate() {
      assertTrue(TownPlanner.roadSiteMeetsTerrain("cottage", 4, 64, 70, true));
      assertTrue(TownPlanner.roadSiteMeetsTerrain("market-stall", 6, 64, 58, true));
   }
}
