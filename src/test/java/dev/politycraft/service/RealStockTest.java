package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.SettlementState;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RealStockTest {
   private static final String[] CORE_BUILDINGS = {
      "farm-plot", "lumberyard", "mine-shaft", "cottage", "market-stall", "granary", "smithy", "windmill", "road-segment"
   };

   private static boolean canAfford(SettlementState state, Map<String, Integer> cost) {
      for (Map.Entry<String, Integer> entry : cost.entrySet()) {
         if (state.resource(entry.getKey()) < entry.getValue()) {
            return false;
         }
      }
      return true;
   }

   @Test
   void freshlyFoundedPolityStartsWithNoStock() {
      SettlementState founded = SettlementState.initial(1L, 0L, 3_600_000L);
      assertEquals(0, founded.wood(), "wood");
      assertEquals(0, founded.stone(), "stone");
      assertEquals(0, founded.food(), "food");
      assertEquals(0, founded.iron(), "iron");
   }

   @Test
   void zeroBuildStockTownCannotAffordAnyCoreBuild() {
      SettlementState founded = SettlementState.initial(2L, 0L, 3_600_000L);
      for (String blueprint : CORE_BUILDINGS) {
         Map<String, Integer> cost = BlueprintPlanner.cost(blueprint);
         assertFalse(cost.isEmpty(), blueprint + " must cost real stock");
         assertTrue(cost.values().stream().anyMatch(amount -> amount > 0), blueprint + " must cost at least one unit");
         assertFalse(canAfford(founded, cost), blueprint + " must not be affordable on the founding seed alone");
      }
   }

   @Test
   void stockedTownAffordsWhatTheFoundingTownCannot() {
      SettlementState stocked = SettlementState.initial(3L, 0L, 3_600_000L);
      int wood = 0;
      int stone = 0;
      int food = 0;
      int iron = 0;
      for (String blueprint : CORE_BUILDINGS) {
         Map<String, Integer> cost = BlueprintPlanner.cost(blueprint);
         wood = Math.max(wood, cost.getOrDefault("wood", 0));
         stone = Math.max(stone, cost.getOrDefault("stone", 0));
         food = Math.max(food, cost.getOrDefault("food", 0));
         iron = Math.max(iron, cost.getOrDefault("iron", 0));
      }
      stocked = stocked.changeResource("wood", wood)
         .changeResource("stone", stone)
         .changeResource("food", food)
         .changeResource("iron", iron);
      for (String blueprint : CORE_BUILDINGS) {
         assertTrue(canAfford(stocked, BlueprintPlanner.cost(blueprint)), blueprint + " must be affordable once stock is real");
      }
   }
}
