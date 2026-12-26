package dev.politycraft.qa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.SettlementState;
import dev.politycraft.service.BlueprintPlanner;
import java.util.Map;
import org.junit.jupiter.api.Test;

class P01RealStockTest {
   private static final String[] BUILDS = {
      "farm-plot", "lumberyard", "mine-shaft", "cottage", "house", "market-stall", "granary", "smithy", "road-segment"
   };

   private static boolean affordable(SettlementState state, Map<String, Integer> cost) {
      for (Map.Entry<String, Integer> entry : cost.entrySet()) {
         if (state.resource(entry.getKey()) < entry.getValue()) {
            return false;
         }
      }
      return true;
   }

   @Test
   void aBellVillageStartsWithNothingInTheLedger() {
      for (long id = 1; id <= 5; id++) {
         SettlementState founded = SettlementState.initial(id, 0L, 3_600_000L);
         assertEquals(0, founded.wood());
         assertEquals(0, founded.food());
         assertEquals(0, founded.stone());
         assertEquals(0, founded.iron());
      }
   }

   @Test
   void nothingWoodOrStoneCanBeBuiltOnAnEmptySuperflat() {
      SettlementState empty = SettlementState.initial(1L, 0L, 3_600_000L);
      for (String blueprint : BUILDS) {
         Map<String, Integer> cost = BlueprintPlanner.cost(blueprint);
         assertFalse(cost.isEmpty(), blueprint + " must have a cost");
         assertTrue(cost.values().stream().anyMatch(v -> v > 0), blueprint + " must cost at least one unit");
         assertFalse(affordable(empty, cost), blueprint + " must not be buildable from nothing");
      }
   }

   @Test
   void realStockUnlocksTheSameBuild() {
      SettlementState stocked = SettlementState.initial(2L, 0L, 3_600_000L)
         .changeResource("wood", 64)
         .changeResource("stone", 64)
         .changeResource("food", 64)
         .changeResource("iron", 64);
      Map<String, Integer> cost = BlueprintPlanner.cost("cottage");
      assertFalse(cost.isEmpty());
      assertTrue(affordable(stocked, cost));
   }
}
