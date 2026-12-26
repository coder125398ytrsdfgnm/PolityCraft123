package dev.politycraft.qa;

import dev.politycraft.model.RoadStandard;
import dev.politycraft.model.SettlementTier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class P03RoadsTest {
   @Test
   void modernizationDeniedBelowTownTierEvenWithCoins() {
      long plenty = 1_000_000L;
      assertFalse(RoadStandard.tierAllowsModernization(SettlementTier.SETTLEMENT));
      assertFalse(RoadStandard.tierAllowsModernization(SettlementTier.HAMLET));
      assertFalse(RoadStandard.tierAllowsModernization(SettlementTier.VILLAGE));
      assertFalse(RoadStandard.canModernize(SettlementTier.VILLAGE, plenty, 4));
      assertFalse(RoadStandard.tierAllowsModernization(null));
      assertTrue(RoadStandard.tierAllowsModernization(SettlementTier.TOWN));
      assertTrue(RoadStandard.tierAllowsModernization(SettlementTier.CITY));
      assertTrue(RoadStandard.tierAllowsModernization(SettlementTier.KINGDOM));
   }

   @Test
   void modernizationNeedsTheTownTreasuryToPayForEveryTile() {
      int tiles = 10;
      long cost = RoadStandard.modernizationCost(tiles);
      assertEquals(20L, cost);
      assertTrue(RoadStandard.canModernize(SettlementTier.TOWN, cost, tiles));
      assertFalse(RoadStandard.canModernize(SettlementTier.TOWN, cost - 1L, tiles));
      assertFalse(RoadStandard.canModernize(SettlementTier.TOWN, 1_000_000L, 0));
      assertEquals(0, RoadStandard.affordableTiles(0L));
      assertEquals(0, RoadStandard.affordableTiles(-5L));
      assertEquals(1, RoadStandard.affordableTiles(2L));
      assertEquals(1, RoadStandard.affordableTiles(3L));
      assertEquals(5, RoadStandard.affordableTiles(10L));
   }

   @Test
   void steepStepsAreRejected() {
      assertFalse(RoadStandard.stepIsSteep(64, 64));
      assertFalse(RoadStandard.stepIsSteep(64, 65));
      assertFalse(RoadStandard.stepIsSteep(65, 64));
      assertTrue(RoadStandard.stepIsSteep(64, 66));
      assertTrue(RoadStandard.stepIsSteep(70, 68));
   }
}
