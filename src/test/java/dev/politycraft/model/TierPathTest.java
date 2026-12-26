package dev.politycraft.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.service.MigrationService;
import org.junit.jupiter.api.Test;

/**
 * Founding -> growth -> tier path: the tier ladder is driven by
 * {@link SettlementTier#evaluateTier} using the default config thresholds
 * (5, 9, 14, 22, 32), and population growth is gated by housing capacity
 * ({@link MigrationService#canAcceptMigrant}, {@link MigrationService#canBreed}).
 */
class TierPathTest {
   private static final int HAMLET_POP = 5;
   private static final int VILLAGE_POP = 9;
   private static final int TOWN_POP = 14;
   private static final int CITY_POP = 22;
   private static final int KINGDOM_POP = 32;

   private static SettlementTier tier(SettlementTier.TierMetrics m) {
      return SettlementTier.evaluateTier(m, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP);
   }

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

   @Test
   void foundingStateIsSettlement() {
      // SettlementState.initial stocks (SettlementState.java initial()) + the 5x5 founding claim
      // (VillageSimulation.foundPolity: initialRadius=2) with no completed buildings yet.
      SettlementState founding = SettlementState.initial(7L, 0L, 7_200_000L);
      SettlementTier.TierMetrics m = metrics(
         2, 25, founding.stone(), founding.wood(), 0L, 0, 0, false, false, false, false, 0
      );
      assertEquals(SettlementTier.SETTLEMENT, tier(m));
      assertTrue(SettlementTier.describeNextTierProgress(SettlementTier.SETTLEMENT, m, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP).contains("unmet"));
   }


   @Test
   void riseIsMonotonicOnceEveryRequirementIsMet() {
      SettlementTier.TierMetrics hamlet = metrics(5, 25, 20, 28, 0L, 2, 1, false, false, false, false, 0);
      SettlementTier.TierMetrics village = metrics(9, 25, 20, 28, 0L, 5, 2, true, true, false, false, 0);
      SettlementTier.TierMetrics town = metrics(14, 25, 30, 50, 8L, 9, 3, true, true, true, true, 2);
      SettlementTier.TierMetrics city = metrics(22, 25, 50, 80, 25L, 15, 5, true, true, true, true, 4);
      SettlementTier.TierMetrics kingdom = metrics(32, 36, 90, 120, 60L, 22, 7, true, true, true, true, 6);

      assertEquals(SettlementTier.HAMLET, tier(hamlet));
      assertEquals(SettlementTier.VILLAGE, tier(village));
      assertEquals(SettlementTier.TOWN, tier(town));
      assertEquals(SettlementTier.CITY, tier(city));
      assertEquals(SettlementTier.KINGDOM, tier(kingdom));
   }

   @Test
   void evaluateTierJumpsStraightToTheHighestMetTier() {
      // A single evaluate() call returns the highest fully met tier; it never steps one level at a time.
      SettlementTier.TierMetrics kingdom = metrics(32, 36, 90, 120, 60L, 22, 7, true, true, true, true, 6);
      assertEquals(SettlementTier.KINGDOM, tier(kingdom));
      SettlementTier.TierMetrics cityOnly = metrics(22, 25, 50, 80, 25L, 15, 5, true, true, true, true, 4);
      assertEquals(SettlementTier.CITY, tier(cityOnly));
   }

   @Test
   void everyTierRequirementIsNecessaryAtItsBoundary() {
      SettlementTier.TierMetrics kingdom = metrics(32, 36, 90, 120, 60L, 22, 7, true, true, true, true, 6);
      assertEquals(SettlementTier.CITY, tier(metrics(31, 36, 90, 120, 60L, 22, 7, true, true, true, true, 6)));
      assertEquals(SettlementTier.CITY, tier(metrics(32, 35, 90, 120, 60L, 22, 7, true, true, true, true, 6)));
      assertEquals(SettlementTier.CITY, tier(metrics(32, 36, 89, 120, 60L, 22, 7, true, true, true, true, 6)));
      assertEquals(SettlementTier.CITY, tier(metrics(32, 36, 90, 119, 60L, 22, 7, true, true, true, true, 6)));
      assertEquals(SettlementTier.CITY, tier(metrics(32, 36, 90, 120, 59L, 22, 7, true, true, true, true, 6)));
      assertEquals(SettlementTier.CITY, tier(metrics(32, 36, 90, 120, 60L, 21, 7, true, true, true, true, 6)));
      assertEquals(SettlementTier.CITY, tier(metrics(32, 36, 90, 120, 60L, 22, 6, true, true, true, true, 6)));
      assertEquals(SettlementTier.CITY, tier(metrics(32, 36, 90, 120, 60L, 22, 7, true, true, true, true, 5)));
      // farm / economy hub are VILLAGE requirements: losing either drops below VILLAGE
      assertEquals(SettlementTier.HAMLET, tier(metrics(32, 36, 90, 120, 60L, 22, 7, false, true, true, true, 6)));
      assertEquals(SettlementTier.HAMLET, tier(metrics(32, 36, 90, 120, 60L, 22, 7, true, false, true, true, 6)));
      // civic seat / defense are TOWN requirements: losing either drops to VILLAGE
      assertEquals(SettlementTier.VILLAGE, tier(metrics(32, 36, 90, 120, 60L, 22, 7, true, true, false, true, 6)));
      assertEquals(SettlementTier.VILLAGE, tier(metrics(32, 36, 90, 120, 60L, 22, 7, true, true, true, false, 6)));
   }

   @Test
   void villageToTownIsTheOnlyStepTownChunksAreNotGrantedAtFounding() {
      // TOWN needs 14 chunks, CITY 24: both inside the 25 (radius 2) founding claim.
      SettlementTier.TierMetrics town = metrics(14, 25, 30, 50, 8L, 9, 3, true, true, true, true, 2);
      assertEquals(SettlementTier.TOWN, tier(town));
      assertEquals(SettlementTier.VILLAGE, tier(metrics(14, 13, 30, 50, 8L, 9, 3, true, true, true, true, 2)));
      assertEquals(SettlementTier.TOWN, tier(metrics(14, 14, 30, 50, 8L, 9, 3, true, true, true, true, 2)));
   }

   @Test
   void kingdomNeedsChunksBeyondTheFoundingClaim() {
      // KINGDOM requires 36 chunks; the founding radius-2 claim has 25, so expansion is mandatory.
      SettlementTier.TierMetrics kingdomAt25 = metrics(32, 25, 90, 120, 60L, 22, 7, true, true, true, true, 6);
      assertEquals(SettlementTier.CITY, tier(kingdomAt25));
      assertEquals(SettlementTier.KINGDOM, tier(metrics(32, 36, 90, 120, 60L, 22, 7, true, true, true, true, 6)));
   }

   @Test
   void eachPromotionHasAReachableDirectDemotionFloor() {
      SettlementTier.TierMetrics weak = metrics(0, 1, 0, 0, 0L, 0, 0, false, false, false, false, 0);
      assertEquals(SettlementTier.HAMLET, SettlementTier.demotedTarget(SettlementTier.VILLAGE, weak, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP));
      assertEquals(SettlementTier.VILLAGE, SettlementTier.demotedTarget(SettlementTier.TOWN, weak, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP));
      assertEquals(SettlementTier.TOWN, SettlementTier.demotedTarget(SettlementTier.CITY, weak, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP));
      assertEquals(SettlementTier.CITY, SettlementTier.demotedTarget(SettlementTier.KINGDOM, weak, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP));
      assertEquals(SettlementTier.SETTLEMENT, SettlementTier.demotedTarget(SettlementTier.HAMLET, weak, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP));
   }

   @Test
   void villageDemotionFloorHoldsAtSixResidentsSixChunksTwoBuildings() {
      SettlementTier.TierMetrics floor = metrics(6, 6, 0, 0, 0L, 2, 0, false, false, false, false, 0);
      assertEquals(SettlementTier.VILLAGE, SettlementTier.demotedTarget(SettlementTier.VILLAGE, floor, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP));
      assertEquals(SettlementTier.HAMLET, SettlementTier.demotedTarget(SettlementTier.VILLAGE, metrics(5, 6, 0, 0, 0L, 2, 0, false, false, false, false, 0), HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP));
      assertEquals(SettlementTier.HAMLET, SettlementTier.demotedTarget(SettlementTier.VILLAGE, metrics(6, 5, 0, 0, 0L, 2, 0, false, false, false, false, 0), HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP));
      assertEquals(SettlementTier.HAMLET, SettlementTier.demotedTarget(SettlementTier.VILLAGE, metrics(6, 6, 0, 0, 0L, 1, 0, false, false, false, false, 0), HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP));
   }

   @Test
   void tierTransitionStateMachinePromotesOnQualifyingMetrics() {
      SettlementTier.TierMetrics hamlet = metrics(5, 25, 20, 28, 0L, 2, 1, false, false, false, false, 0);
      SettlementTier.TierTransition t = SettlementTier.decideTierTransition(
         SettlementTier.SETTLEMENT, hamlet, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP, 0L, 1_000L, 180_000L
      );
      assertEquals(SettlementTier.TierDecision.PROMOTE, t.decision());
      assertEquals(SettlementTier.HAMLET, t.target());
   }

   @Test
   void tierTransitionWarnsThenDemotesOnlyAfterGrace() {
      // F-DECLINE: after the grace elapses DEMOTE lands on evaluateTier's target, not a floor.
      SettlementTier.TierMetrics hamletStill = metrics(5, 25, 12, 12, 0L, 2, 1, false, false, false, false, 0);
      assertEquals(SettlementTier.HAMLET, tier(hamletStill));
      SettlementTier.TierTransition warn = SettlementTier.decideTierTransition(
         SettlementTier.VILLAGE, hamletStill, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP, 0L, 1_000L, 180_000L
      );
      assertEquals(SettlementTier.TierDecision.WARN_DEMOTION, warn.decision());
      assertEquals(SettlementTier.HAMLET, warn.target());
      SettlementTier.TierTransition held = SettlementTier.decideTierTransition(
         SettlementTier.VILLAGE, hamletStill, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP, 1_000L, 1_000L + 179_999L, 180_000L
      );
      assertEquals(SettlementTier.TierDecision.HOLD, held.decision());
      SettlementTier.TierTransition demote = SettlementTier.decideTierTransition(
         SettlementTier.VILLAGE, hamletStill, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP, 1_000L, 1_000L + 180_000L, 180_000L
      );
      assertEquals(SettlementTier.TierDecision.DEMOTE, demote.decision());
      assertEquals(SettlementTier.HAMLET, demote.target());
   }

   @Test
   void tierTransitionDemotesStraightToEvaluateTierTargetWhenMetricsCollapse() {
      SettlementTier.TierMetrics collapsed = metrics(2, 25, 0, 0, 0L, 0, 0, false, false, false, false, 0);
      assertEquals(SettlementTier.SETTLEMENT, tier(collapsed));
      SettlementTier.TierTransition demote = SettlementTier.decideTierTransition(
         SettlementTier.VILLAGE, collapsed, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP, 1_000L, 1_000L + 180_000L, 180_000L
      );
      assertEquals(SettlementTier.TierDecision.DEMOTE, demote.decision());
      assertEquals(SettlementTier.SETTLEMENT, demote.target());
   }

   @Test
   void tierTransitionClearsWarningWhenTheTownRecovers() {
      SettlementTier.TierMetrics village = metrics(9, 25, 20, 28, 0L, 5, 2, true, true, false, false, 0);
      SettlementTier.TierTransition cleared = SettlementTier.decideTierTransition(
         SettlementTier.VILLAGE, village, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP, 1_000L, 5_000L, 180_000L
      );
      assertEquals(SettlementTier.TierDecision.CLEAR_WARNING, cleared.decision());
      SettlementTier.TierTransition settled = SettlementTier.decideTierTransition(
         SettlementTier.VILLAGE, village, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP, 0L, 5_000L, 180_000L
      );
      assertEquals(SettlementTier.TierDecision.HOLD, settled.decision());
   }

   @Test
   void tierTransitionHoldsAtSettlementForever() {
      SettlementTier.TierTransition hold = SettlementTier.decideTierTransition(
         SettlementTier.SETTLEMENT, metrics(1, 1, 0, 0, 0L, 0, 0, false, false, false, false, 0),
         HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP, 0L, 1_000L, 180_000L
      );
      assertEquals(SettlementTier.TierDecision.HOLD, hold.decision());
      assertEquals(SettlementTier.SETTLEMENT, hold.target());
   }

   @Test
   void foundersAtHousingCapOnlyGrowAfterABuildingAddsBeds() {
      // base-housing-cap 2, settlement starts with 2 residents at full cap.
      assertFalse(MigrationService.canAcceptMigrant(2, 2, 48, 78, false, false));
      assertFalse(MigrationService.canBreed(2, 2, 48, 78, false, false));
      // one cottage adds 3 beds + tier -> cap 5
      assertTrue(MigrationService.canAcceptMigrant(2, 5, 48, 78, false, false));
      assertTrue(MigrationService.canAcceptMigrant(4, 5, 48, 78, false, false));
      assertFalse(MigrationService.canAcceptMigrant(5, 5, 48, 78, false, false));
   }

   @Test
   void breedingNeedsTwoAdultsAndStabilityAndFood() {
      assertTrue(MigrationService.canBreed(2, 4, 4, 22, false, false));
      assertFalse(MigrationService.canBreed(1, 4, 4, 22, false, false));
      assertFalse(MigrationService.canBreed(2, 4, 3, 22, false, false));
      assertFalse(MigrationService.canBreed(2, 4, 4, 21, false, false));
      assertFalse(MigrationService.canBreed(2, 4, 4, 22, true, false));
      assertFalse(MigrationService.canBreed(2, 4, 4, 22, false, true));
   }
}
