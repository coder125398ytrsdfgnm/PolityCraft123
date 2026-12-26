package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class TownPlannerTest {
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
   void everyBlueprintMapsToADistrictWithAValidDistanceBand() {
      for (String key : KEYS) {
         assertTrue(BlueprintPlanner.supported(key), key + " registry drift");
         TownPlanner.District district = TownPlanner.districtOf(key);
         assertTrue(district != null, key + " has no district");
         int[] range = TownPlanner.idealDistanceRange(key);
         assertEquals(2, range.length, key + " range length");
         assertTrue(range[0] >= 0, key + " range min");
         assertTrue(range[0] <= range[1], key + " range inverted");
      }
   }

   @Test
   void districtsMatchTheBlueprintRole() {
      assertEquals(TownPlanner.District.CIVIC_CORE, TownPlanner.districtOf("town-hall"));
      assertEquals(TownPlanner.District.CIVIC_CORE, TownPlanner.districtOf("cathedral"));
      assertEquals(TownPlanner.District.MARKET_CRAFT, TownPlanner.districtOf("market-stall"));
      assertEquals(TownPlanner.District.RESIDENTIAL, TownPlanner.districtOf("cottage"));
      assertEquals(TownPlanner.District.RESIDENTIAL, TownPlanner.districtOf("tavern-inn"));
      assertEquals(TownPlanner.District.AGRICULTURAL, TownPlanner.districtOf("farm-plot"));
      assertEquals(TownPlanner.District.INDUSTRIAL, TownPlanner.districtOf("lumberyard"));
      assertEquals(TownPlanner.District.INDUSTRIAL, TownPlanner.districtOf("jail-house"));
      assertEquals(TownPlanner.District.DEFENSE, TownPlanner.districtOf("gatehouse"));
      assertEquals(TownPlanner.District.WATERFRONT, TownPlanner.districtOf("fisher-hut"));
      assertEquals(TownPlanner.District.TERRAIN_SPAN, TownPlanner.districtOf("timber-bridge"));
      assertEquals(TownPlanner.District.UTILITY_DECOR, TownPlanner.districtOf("street-lamp"));
      assertEquals(TownPlanner.District.MARKET_CRAFT, TownPlanner.districtOf("unknown-blueprint"));
   }

   @Test
   void civicLandmarksSitCloserToTheBellThanHousesAndFields() {
      assertTrue(TownPlanner.idealDistanceRange("well-fountain")[1] < TownPlanner.idealDistanceRange("cottage")[1]);
      assertTrue(TownPlanner.idealDistanceRange("cottage")[1] < TownPlanner.idealDistanceRange("farm-plot")[1]);
      assertTrue(TownPlanner.idealDistanceRange("lumberyard")[0] >= 18);
      assertTrue(TownPlanner.idealDistanceRange("border-post")[0] >= 28);
   }

   @Test
   void spanBlueprintsAreTheFiveTerrainCrossers() {
      for (String key : List.of("timber-bridge", "stone-bridge", "sky-bridge", "aqueduct", "mountain-stair")) {
         assertTrue(TownPlanner.isSpanBlueprint(key), key + " should be a span");
      }

      for (String key : KEYS) {
         if (!List.of("timber-bridge", "stone-bridge", "sky-bridge", "aqueduct", "mountain-stair").contains(key)) {
            assertFalse(TownPlanner.isSpanBlueprint(key), key + " should not be a span");
         }
      }
   }
}
