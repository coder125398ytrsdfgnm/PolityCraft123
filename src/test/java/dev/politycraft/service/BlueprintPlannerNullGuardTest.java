package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.StructureKind;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;

class BlueprintPlannerNullGuardTest {
   @Test
   void nullBlueprintIsNeverSupportedAndIsNotAdaptive() {
      assertFalse(BlueprintPlanner.supported(null));
      assertFalse(BlueprintPlanner.isAdaptiveBlueprint(null));
   }

   @Test
   void nullBlueprintFallsBackToBuildingKindEmptyNameAndDefaultFootprint() {
      assertEquals(StructureKind.BUILDING, BlueprintPlanner.kindOf(null));
      assertEquals("", BlueprintPlanner.displayName(null));
      assertEquals(2, BlueprintPlanner.footprintRadius(null));
      assertArrayEquals(new int[]{2, 2}, BlueprintPlanner.footprintHalfExtents(null, BlockFace.SOUTH));
      assertArrayEquals(new int[]{2, 2}, BlueprintPlanner.footprintHalfExtents(null, BlockFace.EAST));
   }

   @Test
   void nullOrUnknownBlueprintHasNoCost() {
      assertThrows(IllegalArgumentException.class, () -> BlueprintPlanner.cost(null));
      assertThrows(IllegalArgumentException.class, () -> BlueprintPlanner.cost("no-such-blueprint"));
   }

   @Test
   void unknownBlueprintNameIsHumanised() {
      assertEquals("NOT A BLUEPRINT", BlueprintPlanner.displayName("not-a-blueprint"));
      assertEquals(StructureKind.BUILDING, BlueprintPlanner.kindOf("not-a-blueprint"));
   }

   @Test
   void dirtRoadBlueprintIsSupported() {
      assertTrue(BlueprintPlanner.supported("road-segment"));
   }
}
