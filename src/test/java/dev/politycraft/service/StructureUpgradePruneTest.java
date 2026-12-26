package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.BuildFootprint;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StructureUpgradePruneTest {
   private static final BuildFootprint OLD_HOUSE = new BuildFootprint(
      45L, 1L, UUID.fromString("00000000-0000-0000-0000-000000000001"), "house", -2, -21, 8, -12, 38, true, 1
   );

   @Test
   void oldHouseBlockLeftAirByTheUpgradeIsSuperseded() {
      Set<String> keep = Set.of("3:39:-17");
      int topY = OLD_HOUSE.baseY() + 24;

      assertTrue(ConstructionService.isSupersededStructureBlock(OLD_HOUSE, keep, 3, 45, -16, topY));
      assertTrue(ConstructionService.isSupersededStructureBlock(OLD_HOUSE, keep, -2, 38, -21, topY));
      assertTrue(ConstructionService.isSupersededStructureBlock(OLD_HOUSE, keep, 8, 50, -12, topY));
   }

   @Test
   void blocksCoveredByTheNewPlanAreKept() {
      Set<String> keep = Set.of("3:39:-17");
      int topY = OLD_HOUSE.baseY() + 24;

      assertFalse(ConstructionService.isSupersededStructureBlock(OLD_HOUSE, keep, 3, 39, -17, topY));
   }

   @Test
   void blocksOutsideTheOldFootprintOrHeightRangeAreKept() {
      Set<String> keep = Set.of();
      int topY = OLD_HOUSE.baseY() + 24;

      assertFalse(ConstructionService.isSupersededStructureBlock(OLD_HOUSE, keep, 9, 40, -16, topY));
      assertFalse(ConstructionService.isSupersededStructureBlock(OLD_HOUSE, keep, 3, 40, -22, topY));
      assertFalse(ConstructionService.isSupersededStructureBlock(OLD_HOUSE, keep, 3, 37, -16, topY));
      assertFalse(ConstructionService.isSupersededStructureBlock(OLD_HOUSE, keep, 3, 63, -16, topY));
      assertFalse(ConstructionService.isSupersededStructureBlock(null, keep, 3, 40, -16, topY));
   }
}
