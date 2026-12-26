package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.RoadStandard;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class RoadPaintRulesTest {
   @Test
   void paintedRoadSurfaceIsAlwaysDirtPath() {
      assertEquals(Material.DIRT_PATH, ExpansionService.biomePathMaterial(null, 0, 0));
      assertEquals(Material.DIRT_PATH, ExpansionService.biomePathMaterial(null, 100, -100));
      assertEquals(RoadStandard.dirtSurface(), ExpansionService.biomePathMaterial(null, -7, 7));
   }

   @Test
   void adaptiveStepRejectsFootprintsAndSteepRises() {
      assertTrue(ExpansionService.roadStepAllowed(false, 64, 64));
      assertTrue(ExpansionService.roadStepAllowed(false, 64, 65));
      assertTrue(ExpansionService.roadStepAllowed(false, 65, 64));
      assertFalse(ExpansionService.roadStepAllowed(false, 64, 66));
      assertFalse(ExpansionService.roadStepAllowed(false, 64, 62));
      assertFalse(ExpansionService.roadStepAllowed(true, 64, 64));
      assertFalse(ExpansionService.roadStepAllowed(true, 64, 65));
   }

   @Test
   void roadPlanNeverLaysStoneBeforeModernization() {
      Material paint = ExpansionService.biomePathMaterial(null, 0, 0);
      assertFalse(RoadStandard.isModernRoad(paint));
      assertFalse(RoadStandard.stepIsSteep(70, 71));
      assertTrue(RoadStandard.stepIsSteep(70, 72));
   }
}
