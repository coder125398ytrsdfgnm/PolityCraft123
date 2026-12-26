package dev.politycraft.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SettlementTierTest {
   private static SettlementTier.TierMetrics metrics(
      int residents,
      int chunks,
      int stone,
      int wood,
      long treasury,
      int completedBuildings,
      int completedHomes,
      boolean farm,
      boolean economy,
      boolean seat,
      boolean defense,
      int civic
   ) {
      return new SettlementTier.TierMetrics(residents, chunks, stone, wood, treasury, completedBuildings, completedHomes, farm, economy, seat, defense, civic);
   }

   private static SettlementTier evaluate(SettlementTier.TierMetrics m) {
      return SettlementTier.evaluateTier(m, 5, 9, 14, 22, 32);
   }

   private static SettlementTier.TierMetrics bareTown() {
      return metrics(0, 1, 0, 0, 0L, 0, 0, false, false, false, false, 0);
   }

   @Test
   void fromLevelRoundTripsEveryTier() {
      for (SettlementTier tier : SettlementTier.values()) {
         assertEquals(tier, SettlementTier.fromLevel(tier.level()));
      }
   }

   @Test
   void fromLevelFallsBackToSettlementForUnknownValues() {
      assertEquals(SettlementTier.SETTLEMENT, SettlementTier.fromLevel(0));
      assertEquals(SettlementTier.SETTLEMENT, SettlementTier.fromLevel(99));
      assertEquals(SettlementTier.SETTLEMENT, SettlementTier.fromLevel(-3));
   }

   @Test
   void tierLadderIsStrictlyIncreasing() {
      SettlementTier[] tiers = SettlementTier.values();
      for (int i = 1; i < tiers.length; i++) {
         assertTrue(tiers[i].level() > tiers[i - 1].level());
         assertTrue(tiers[i].maxRadiusChunks() >= tiers[i - 1].maxRadiusChunks());
         assertTrue(tiers[i].maxGuards() >= tiers[i - 1].maxGuards());
         assertTrue(tiers[i].maxHorseGuards() >= tiers[i - 1].maxHorseGuards());
      }
   }

   @Test
   void governmentSeatStartsAtCity() {
      assertFalse(SettlementTier.SETTLEMENT.hasGovernmentSeat());
      assertFalse(SettlementTier.HAMLET.hasGovernmentSeat());
      assertFalse(SettlementTier.VILLAGE.hasGovernmentSeat());
      assertFalse(SettlementTier.TOWN.hasGovernmentSeat());
      assertTrue(SettlementTier.CITY.hasGovernmentSeat());
      assertTrue(SettlementTier.KINGDOM.hasGovernmentSeat());
   }

   @Test
   void emptyTownIsSettlement() {
      assertEquals(SettlementTier.SETTLEMENT, evaluate(bareTown()));
   }

   @Test
   void hamletNeedsPopulationBuildingsAndWood() {
      SettlementTier.TierMetrics m = metrics(5, 1, 0, 12, 0L, 2, 0, false, false, false, false, 0);
      assertEquals(SettlementTier.HAMLET, evaluate(m));
      assertEquals(SettlementTier.SETTLEMENT, evaluate(metrics(4, 1, 0, 12, 0L, 2, 0, false, false, false, false, 0)));
      assertEquals(SettlementTier.SETTLEMENT, evaluate(metrics(5, 1, 0, 11, 0L, 2, 0, false, false, false, false, 0)));
      assertEquals(SettlementTier.SETTLEMENT, evaluate(metrics(5, 1, 0, 12, 0L, 1, 1, false, false, false, false, 0)));
   }

   @Test
   void hamletSingleBuildingWithTwoHomesAlsoQualifies() {
      SettlementTier.TierMetrics m = metrics(5, 1, 0, 12, 0L, 1, 2, false, false, false, false, 0);
      assertEquals(SettlementTier.HAMLET, evaluate(m));
   }

   @Test
   void villageNeedsFarmAndEconomyHub() {
      SettlementTier.TierMetrics m = metrics(9, 9, 0, 28, 0L, 5, 2, true, true, false, false, 0);
      assertEquals(SettlementTier.VILLAGE, evaluate(m));
      assertEquals(SettlementTier.HAMLET, evaluate(metrics(9, 9, 0, 28, 0L, 5, 2, false, true, false, false, 0)));
      assertEquals(SettlementTier.HAMLET, evaluate(metrics(9, 9, 0, 28, 0L, 5, 2, true, false, false, false, 0)));
      assertEquals(SettlementTier.HAMLET, evaluate(metrics(9, 8, 0, 28, 0L, 5, 2, true, true, false, false, 0)));
   }

   @Test
   void townRequiresCivicSeatAndDefense() {
      SettlementTier.TierMetrics m = metrics(14, 14, 30, 50, 8L, 9, 3, true, true, true, true, 2);
      assertEquals(SettlementTier.TOWN, evaluate(m));
      assertEquals(SettlementTier.VILLAGE, evaluate(metrics(14, 14, 30, 50, 8L, 9, 3, true, true, true, false, 2)));
      assertEquals(SettlementTier.VILLAGE, evaluate(metrics(14, 14, 30, 50, 7L, 9, 3, true, true, true, true, 2)));
      assertEquals(SettlementTier.VILLAGE, evaluate(metrics(14, 14, 30, 50, 8L, 9, 3, true, true, true, true, 1)));
   }

   @Test
   void cityRequiresFourGrandCivics() {
      SettlementTier.TierMetrics m = metrics(22, 24, 50, 80, 25L, 15, 5, true, true, true, true, 4);
      assertEquals(SettlementTier.CITY, evaluate(m));
      assertEquals(SettlementTier.TOWN, evaluate(metrics(22, 24, 50, 80, 25L, 15, 5, true, true, true, true, 3)));
      assertEquals(SettlementTier.TOWN, evaluate(metrics(22, 23, 50, 80, 25L, 15, 5, true, true, true, true, 4)));
   }

   @Test
   void kingdomIsTheTopTierAndGatedOnChunksAndCivics() {
      SettlementTier.TierMetrics m = metrics(32, 36, 90, 120, 60L, 22, 7, true, true, true, true, 6);
      assertEquals(SettlementTier.KINGDOM, evaluate(m));
      assertEquals(SettlementTier.CITY, evaluate(metrics(32, 35, 90, 120, 60L, 22, 7, true, true, true, true, 6)));
      assertEquals(SettlementTier.CITY, evaluate(metrics(32, 36, 90, 120, 60L, 22, 7, true, true, true, true, 5)));
   }

   @Test
   void configuredPopulationThresholdsRaiseTheBar() {
      SettlementTier.TierMetrics hamletReady = metrics(5, 1, 0, 12, 0L, 2, 0, false, false, false, false, 0);
      assertEquals(SettlementTier.SETTLEMENT, SettlementTier.evaluateTier(hamletReady, 8, 9, 14, 22, 32));
      assertEquals(SettlementTier.HAMLET, SettlementTier.evaluateTier(hamletReady, 5, 9, 14, 22, 32));
   }

   @Test
   void kingdomDemotesToCityWhenItFallsShort() {
      SettlementTier.TierMetrics strong = metrics(25, 28, 0, 0, 0L, 16, 0, false, false, true, false, 4);
      assertEquals(SettlementTier.KINGDOM, SettlementTier.demotedTarget(SettlementTier.KINGDOM, strong, 5, 9, 14, 22, 32));
      assertEquals(SettlementTier.CITY, SettlementTier.demotedTarget(SettlementTier.KINGDOM, metrics(24, 28, 0, 0, 0L, 16, 0, false, false, true, false, 4), 5, 9, 14, 22, 32));
      assertEquals(SettlementTier.CITY, SettlementTier.demotedTarget(SettlementTier.KINGDOM, metrics(25, 27, 0, 0, 0L, 16, 0, false, false, true, false, 4), 5, 9, 14, 22, 32));
      assertEquals(SettlementTier.CITY, SettlementTier.demotedTarget(SettlementTier.KINGDOM, metrics(25, 28, 0, 0, 0L, 16, 0, false, false, true, false, 3), 5, 9, 14, 22, 32));
   }

   @Test
   void cityDemotesToTownWithoutTwoGrandCivicsOrDefense() {
      SettlementTier.TierMetrics ok = metrics(17, 18, 0, 0, 0L, 10, 0, false, false, true, true, 2);
      assertEquals(SettlementTier.CITY, SettlementTier.demotedTarget(SettlementTier.CITY, ok, 5, 9, 14, 22, 32));
      assertEquals(SettlementTier.TOWN, SettlementTier.demotedTarget(SettlementTier.CITY, metrics(17, 18, 0, 0, 0L, 10, 0, false, false, true, false, 2), 5, 9, 14, 22, 32));
   }

   @Test
   void hamletDemotesToSettlementWhenDepopulated() {
      assertEquals(SettlementTier.SETTLEMENT, SettlementTier.demotedTarget(SettlementTier.HAMLET, metrics(2, 4, 0, 0, 0L, 0, 0, false, false, false, false, 0), 5, 9, 14, 22, 32));
      assertEquals(SettlementTier.HAMLET, SettlementTier.demotedTarget(SettlementTier.HAMLET, metrics(3, 4, 0, 0, 0L, 0, 0, false, false, false, false, 0), 5, 9, 14, 22, 32));
      assertEquals(SettlementTier.SETTLEMENT, SettlementTier.demotedTarget(SettlementTier.SETTLEMENT, metrics(50, 50, 0, 0, 0L, 0, 0, false, false, false, false, 0), 5, 9, 14, 22, 32));
   }

   @Test
   void nextTierProgressReportsMaxTierAtKingdom() {
      assertEquals("Max Tier Reached (Kingdom)", SettlementTier.describeNextTierProgress(SettlementTier.KINGDOM, bareTown(), 5, 9, 14, 22, 32));
      assertTrue(SettlementTier.describeNextTierProgress(SettlementTier.SETTLEMENT, bareTown(), 5, 9, 14, 22, 32).startsWith("Next HAMLET: "));
      assertTrue(SettlementTier.describeNextTierProgress(SettlementTier.SETTLEMENT, bareTown(), 5, 9, 14, 22, 32).contains("unmet"));
      assertTrue(SettlementTier.describeNextTierProgress(SettlementTier.SETTLEMENT, metrics(5, 1, 0, 12, 0L, 2, 0, false, false, false, false, 0), 5, 9, 14, 22, 32).endsWith("ready"));
   }
}
