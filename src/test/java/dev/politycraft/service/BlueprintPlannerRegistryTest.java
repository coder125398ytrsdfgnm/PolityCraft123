package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.StructureKind;
import java.util.List;
import java.util.Map;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;

class BlueprintPlannerRegistryTest {
   private static final List<String> KEYS = List.of(
      "notice-kiosk", "magistrate-office", "courthouse", "town-hall", "council-hall", "senate-chamber",
      "palace-keep", "grand-plaza", "town-square", "library", "border-post", "town-entrance", "palisade",
      "stone-wall", "gatehouse", "watchtower", "guard-post", "barracks", "granary", "warehouse", "lumberyard",
      "mine-shaft", "mason-yard", "smithy", "windmill", "bakery", "apothecary", "herbal-conservatory",
      "market-stall", "trade-hall", "cottage", "house", "longhouse", "townhouse", "manor", "tavern-inn",
      "bathhouse", "well-fountain", "jail-house", "farm-plot", "road-segment", "street-lamp",
      "archive-hall", "clock-tower", "memorial-obelisk", "timber-bridge", "stone-bridge", "sky-bridge",
      "mountain-stair", "viewing-platform", "dock-pier", "training-yard", "stable-post", "aqueduct", "chapel",
      "fisher-hut", "granary-mill", "town-gate-keep", "blacksmith-yard", "guild-hall", "apiary-garden",
      "leader-house", "leader-villa", "leader-estate", "cathedral", "grand-library", "war-hq", "builders-hq",
      "treasury-hall"
   );

   @Test
   void everyRegistryBlueprintReportsSupportedWithAPositiveCostAndKind() {
      for (String key : KEYS) {
         assertTrue(BlueprintPlanner.supported(key), key + " not supported");
         Map<String, Integer> cost = BlueprintPlanner.cost(key);
         assertFalse(cost.isEmpty(), key + " has empty cost");
         for (Map.Entry<String, Integer> e : cost.entrySet()) {
            assertTrue(e.getValue() > 0, key + " " + e.getKey() + " cost " + e.getValue());
         }

         assertNotNull(BlueprintPlanner.kindOf(key), key + " kind");
         assertNotNull(BlueprintPlanner.displayName(key), key + " displayName");
         assertTrue(BlueprintPlanner.footprintHalfExtents(key, BlockFace.SOUTH)[0] >= 0);
      }

      assertEquals(KEYS.size(), KEYS.stream().distinct().count());
   }

   @Test
   void unknownBlueprintFallsBackOrThrows() {
      assertFalse(BlueprintPlanner.supported("no-such-blueprint"));
      assertEquals(StructureKind.BUILDING, BlueprintPlanner.kindOf("no-such-blueprint"));
      assertEquals("NO SUCH BLUEPRINT", BlueprintPlanner.displayName("no-such-blueprint"));
      assertEquals(2, BlueprintPlanner.footprintRadius("no-such-blueprint"));
      assertEquals(2, BlueprintPlanner.footprintHalfExtents("no-such-blueprint", BlockFace.SOUTH)[0]);
      assertThrows(IllegalArgumentException.class, () -> BlueprintPlanner.cost("no-such-blueprint"));
   }

   @Test
   void axialBlueprintsSwapHalfExtentsOnTheEastWestAxis() {
      assertEquals(1, BlueprintPlanner.footprintHalfExtents("palisade", BlockFace.SOUTH)[0]);
      assertEquals(3, BlueprintPlanner.footprintHalfExtents("palisade", BlockFace.SOUTH)[1]);
      assertEquals(3, BlueprintPlanner.footprintHalfExtents("palisade", BlockFace.EAST)[0]);
      assertEquals(1, BlueprintPlanner.footprintHalfExtents("palisade", BlockFace.EAST)[1]);
      assertEquals(1, BlueprintPlanner.footprintHalfExtents("mountain-stair", BlockFace.SOUTH)[0]);
      assertEquals(3, BlueprintPlanner.footprintHalfExtents("mountain-stair", BlockFace.SOUTH)[1]);
      assertEquals(3, BlueprintPlanner.footprintHalfExtents("mountain-stair", BlockFace.EAST)[0]);
      assertEquals(1, BlueprintPlanner.footprintHalfExtents("mountain-stair", BlockFace.EAST)[1]);
      assertEquals(6, BlueprintPlanner.footprintHalfExtents("gatehouse", BlockFace.SOUTH)[0]);
      assertEquals(2, BlueprintPlanner.footprintHalfExtents("gatehouse", BlockFace.EAST)[0]);
   }

   @Test
   void nonAxialBlueprintsSwapHalfExtentsOnTheEastWestAxis() {
      assertEquals(4, BlueprintPlanner.footprintHalfExtents("chapel", BlockFace.SOUTH)[0]);
      assertEquals(7, BlueprintPlanner.footprintHalfExtents("chapel", BlockFace.SOUTH)[1]);
      assertEquals(7, BlueprintPlanner.footprintHalfExtents("chapel", BlockFace.EAST)[0]);
      assertEquals(4, BlueprintPlanner.footprintHalfExtents("chapel", BlockFace.EAST)[1]);
      assertEquals(5, BlueprintPlanner.footprintHalfExtents("house", BlockFace.NORTH)[0]);
   }

   @Test
   void adaptiveBlueprintsAreTheTerrainFittedOnes() {
      for (String key : List.of("mountain-stair", "aqueduct", "timber-bridge", "stone-bridge", "sky-bridge", "dock-pier", "road-segment")) {
         assertTrue(BlueprintPlanner.isAdaptiveBlueprint(key), key + " should be adaptive");
      }

      assertFalse(BlueprintPlanner.isAdaptiveBlueprint("cottage"));
      assertFalse(BlueprintPlanner.isAdaptiveBlueprint("palisade"));
      assertFalse(BlueprintPlanner.isAdaptiveBlueprint("street-lamp"));
   }

   @Test
   void upgradeCostGrowsAtTierThree() {
      assertEquals(Map.of("stone", 14, "wood", 10), BlueprintPlanner.upgradeCost(2));
      assertEquals(Map.of("stone", 22, "iron", 5, "wood", 10), BlueprintPlanner.upgradeCost(3));
      assertEquals(Map.of("stone", 22, "iron", 5, "wood", 10), BlueprintPlanner.upgradeCost(4));
   }

   @Test
   void costMapCannotBeMutatedByCallers() {
      Map<String, Integer> cost = BlueprintPlanner.cost("cottage");
      assertThrows(UnsupportedOperationException.class, () -> cost.put("wood", 0));
   }
}
