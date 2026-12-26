package dev.politycraft.model;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RoadModernizationRulesTest {

   @Test
   void completeCleanComponentIsModernizable() {
      assertTrue(RoadStandard.componentIsComplete(4, 4));
      assertTrue(RoadStandard.canModernizeComponent(SettlementTier.TOWN, 8L, 4, 4));
      assertTrue(RoadStandard.canModernizeComponent(SettlementTier.CITY, 8L, 4, 4));
      assertTrue(RoadStandard.canModernizeComponent(SettlementTier.KINGDOM, 100L, 10, 10));
   }

   @Test
   void partialComponentIsRejected() {
      assertFalse(RoadStandard.componentIsComplete(4, 3));
      assertFalse(RoadStandard.componentIsComplete(4, 0));
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.TOWN, 100L, 4, 3));
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.CITY, 100L, 4, 2));
   }

   @Test
   void emptyComponentIsRejected() {
      assertFalse(RoadStandard.componentIsComplete(0, 0));
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.TOWN, 100L, 0, 0));
   }

   @Test
   void treasuryMustCoverWholeComponent() {
      assertTrue(RoadStandard.canModernizeComponent(SettlementTier.TOWN, 8L, 4, 4));
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.TOWN, 7L, 4, 4));
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.TOWN, 0L, 4, 4));
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.TOWN, 2L, 2, 2));
      assertTrue(RoadStandard.canModernizeComponent(SettlementTier.TOWN, 4L, 2, 2));
   }

   @Test
   void villageTierIsRejectedEvenWhenCleanAndFunded() {
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.VILLAGE, 100L, 2, 2));
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.HAMLET, 100L, 2, 2));
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.SETTLEMENT, 100L, 2, 2));
      assertFalse(RoadStandard.canModernizeComponent(null, 100L, 2, 2));
   }

   @Test
   void singleTileNeedsContinuityAndCleanAndStep() {
      assertTrue(RoadStandard.canModernizeTile(SettlementTier.TOWN, 2L, 1, true, true, true));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.TOWN, 2L, 1, false, true, true));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.TOWN, 2L, 1, true, false, true));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.TOWN, 2L, 1, true, true, false));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.VILLAGE, 2L, 1, true, true, true));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.TOWN, 1L, 1, true, true, true));
   }

   @Test
   void continuityNeedsARoadNeighbour() {
      assertFalse(RoadStandard.isContinuous(0));
      assertTrue(RoadStandard.isContinuous(1));
      assertTrue(RoadStandard.isContinuous(2));
   }

   @Test
   void roadBlueprintsAreNotBuildingFootprints() {
      assertFalse(RoadStandard.isBuildingFootprint("road-segment"));
      assertFalse(RoadStandard.isBuildingFootprint("paved-road"));
      assertFalse(RoadStandard.isBuildingFootprint("town-entrance"));
      assertFalse(RoadStandard.isBuildingFootprint("gatehouse"));
      assertFalse(RoadStandard.isBuildingFootprint("town-gate-keep"));
      assertTrue(RoadStandard.isBuildingFootprint("cottage"));
      assertTrue(RoadStandard.isBuildingFootprint("farm-plot"));
      assertFalse(RoadStandard.isBuildingFootprint(null));
   }
}
