package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;
import dev.politycraft.model.SettlementState;
import org.junit.jupiter.api.Test;

class StockGateRulesTest {
   private static final String[] WOOD_SITE_BLUEPRINTS = { "cottage", "house", "longhouse", "market-stall", "farm-plot", "lumberyard", "road-segment" };
   private static final String[] STONE_SITE_BLUEPRINTS = { "stone-bridge", "aqueduct", "memorial-obelisk" };

   @Test
   void woodSiteBuildsRequireAWoodCrate() {
      for (String bp : WOOD_SITE_BLUEPRINTS) {
         assertEquals("wood", ConstructionService.crateResource(bp), bp);
      }
   }

   @Test
   void stoneSiteBuildsRequireAStoneCrate() {
      for (String bp : STONE_SITE_BLUEPRINTS) {
         assertEquals("stone", ConstructionService.crateResource(bp), bp);
      }
   }

   @Test
   void unknownBlueprintGetsNoCrate() {
      assertNull(ConstructionService.crateResource("not-a-blueprint"));
   }

   @Test
   void zeroStockTownCannotAffordAnySiteBuild() {
      SettlementState empty = SettlementState.initial(9L, 0L, 3_600_000L);

      for (String bp : WOOD_SITE_BLUEPRINTS) {
         assertCannotAfford(empty, bp);
      }

      for (String bp : STONE_SITE_BLUEPRINTS) {
         assertCannotAfford(empty, bp);
      }
   }

   private static void assertCannotAfford(SettlementState state, String blueprint) {
      Map<String, Integer> cost = BlueprintPlanner.cost(blueprint);
      boolean affordable = cost.entrySet().stream().allMatch(e -> state.resource(e.getKey()) >= e.getValue());
      assertEquals(false, affordable, blueprint + " must not be affordable with zero stock");
   }
}
