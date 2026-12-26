package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class StoneDemandGateTest {
   @Test
   void stoneBlueprintsAreDroppedUntilASettlementHasAMine() {
      List<String> demand = List.of("mine-shaft", "cottage", "farm-plot", "well-fountain", "lumberyard", "notice-kiosk");
      assertEquals(List.of("mine-shaft", "farm-plot", "lumberyard"), ExpansionService.withoutStoneDemand(demand, false));
   }

   @Test
   void mineIsAskedForFirstWhenThereIsNoStoneSource() {
      List<String> demand = List.of("cottage", "farm-plot", "lumberyard", "mine-shaft");
      assertEquals(List.of("mine-shaft", "farm-plot", "lumberyard"), ExpansionService.withoutStoneDemand(demand, false));
   }

   @Test
   void stoneBlueprintsReturnOnceAMineExists() {
      List<String> demand = List.of("mine-shaft", "cottage", "farm-plot", "well-fountain");
      assertEquals(demand, ExpansionService.withoutStoneDemand(demand, true));
   }

   @Test
   void housingDemandWithoutAMineIsPulledBackToWoodBuildings() {
      List<String> demand = List.of("cottage", "longhouse", "mine-shaft", "lumberyard", "farm-plot");
      assertEquals(List.of("mine-shaft", "lumberyard", "farm-plot"), ExpansionService.withoutStoneDemand(demand, false));
   }

   @Test
   void stoneCostIsReadFromTheBlueprintCatalogue() {
      assertTrue(ExpansionService.requiresStone("cottage"));
      assertTrue(ExpansionService.requiresStone("well-fountain"));
      assertFalse(ExpansionService.requiresStone("lumberyard"));
      assertFalse(ExpansionService.requiresStone("farm-plot"));
      assertFalse(ExpansionService.requiresStone("market-stall"));
      assertFalse(ExpansionService.requiresStone("road-segment"));
   }
}
