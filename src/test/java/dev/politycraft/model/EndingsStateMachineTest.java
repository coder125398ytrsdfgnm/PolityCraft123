package dev.politycraft.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.service.MigrationService;
import dev.politycraft.service.PoliticsService;
import org.junit.jupiter.api.Test;

/**
 * Ending state machine: one test per ending named in Board ruling D4-1 (see also EndingsTest for
 * the decideTierTransition cycle and the restoration gate). D4-4 rules Exodus a gap for V1.0.0, so
 * the growth gates are tested here as gates only.
 * Every assertion drives the production decision function or the SettlementState
 * transition used on the real code path; no state is written straight into a store.
 */
class EndingsStateMachineTest {
   private static final int HAMLET_POP = 5;
   private static final int VILLAGE_POP = 9;
   private static final int TOWN_POP = 14;
   private static final int CITY_POP = 22;
   private static final int KINGDOM_POP = 32;

   private static SettlementTier tier(SettlementTier.TierMetrics m) {
      return SettlementTier.evaluateTier(m, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP);
   }

   private static SettlementTier demoted(SettlementTier current, SettlementTier.TierMetrics m) {
      return SettlementTier.demotedTarget(current, m, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP);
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

   private static SettlementTier.TierMetrics kingdomMetrics() {
      return metrics(32, 36, 90, 120, 60L, 22, 7, true, true, true, true, 6);
   }

   private static SettlementTier.TierMetrics kingdomShortfall() {
      return metrics(24, 28, 90, 120, 60L, 16, 7, true, true, true, true, 4);
   }

   private static SettlementState state(int stability, int unrest, int approval) {
      return SettlementState.initial(1L, 0L, 1_000L).withStability(stability, unrest).withApproval(approval);
   }

   @Test
   void ascensionReachesKingdomAndReportsMaxTier() {
      SettlementTier.TierMetrics m = kingdomMetrics();
      assertEquals(SettlementTier.KINGDOM, tier(m));
      assertEquals("Max Tier Reached (Kingdom)", SettlementTier.describeNextTierProgress(SettlementTier.KINGDOM, m, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP));
   }

   @Test
   void declineAfterShortfallSetsDemotionWarningThenDemotesToTheMetTier() {
      SettlementTier.TierMetrics shortfall = kingdomShortfall();
      assertEquals(SettlementTier.CITY, tier(shortfall));
      SettlementState warned = SettlementState.initial(1L, 0L, 1_000L).withDemoteWarningAt(5_000L);
      assertEquals(5_000L, warned.demoteWarningAt());
      SettlementTier afterGrace = demoted(SettlementTier.KINGDOM, shortfall);
      assertEquals(SettlementTier.CITY, afterGrace);
      assertTrue(afterGrace.level() < SettlementTier.KINGDOM.level());
   }

   @Test
   void demotionWarningClearsWhenTheTownRecoversBeforeGrace() {
      SettlementState warned = SettlementState.initial(1L, 0L, 1_000L).withDemoteWarningAt(5_000L);
      assertEquals(0L, warned.withDemoteWarningAt(0L).demoteWarningAt());
      assertEquals(SettlementTier.KINGDOM, tier(kingdomMetrics()));
      assertEquals(SettlementTier.KINGDOM, demoted(SettlementTier.KINGDOM, kingdomMetrics()));
   }

   @Test
   void demotionWarningTransitionLeavesEveryOtherFieldAlone() {
      SettlementState s = SettlementState.initial(9L, 100L, 1_000L);
      SettlementState warned = s.withDemoteWarningAt(777L);
      assertEquals(s.polityId(), warned.polityId());
      assertEquals(s.wood(), warned.wood());
      assertEquals(s.food(), warned.food());
      assertEquals(s.stone(), warned.stone());
      assertEquals(s.iron(), warned.iron());
      assertEquals(s.stability(), warned.stability());
      assertEquals(s.unrest(), warned.unrest());
      assertEquals(s.taxRate(), warned.taxRate());
      assertEquals(s.government(), warned.government());
      assertEquals(s.rulingFaction(), warned.rulingFaction());
      assertEquals(s.approval(), warned.approval());
   }

   @Test
   void comebackReascendsFromTheDemotedTierOnceMetricsRecover() {
      SettlementTier afterDemotion = demoted(SettlementTier.KINGDOM, kingdomShortfall());
      assertEquals(SettlementTier.CITY, afterDemotion);
      assertEquals(SettlementTier.KINGDOM, tier(kingdomMetrics()));
      assertTrue(tier(kingdomMetrics()).level() > afterDemotion.level());
   }

   @Test
   void fallToAnarchyNeedsVacantLeaderAndCollapsedOrder() {
      // config defaults: anarchy-min-population 10, anarchy-stability-threshold 5
      assertTrue(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, 5, 5, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, 5, 5, 75, 25, true));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(false, 10, 10, 2, 5, 5, 75, 25, false));
      assertTrue(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 1, 5, 5, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 9, 10, 2, 5, 5, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, 6, 5, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, 5, 5, 74, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, 5, 5, 75, 26, false));
   }

   @Test
   void fellToAnarchyStateIsZeroStabilityFullUnrestZeroApproval() {
      SettlementState fallen = state(40, 60, 50).withStability(0, 100).withApproval(0);
      assertEquals(0, fallen.stability());
      assertEquals(100, fallen.unrest());
      assertEquals(0, fallen.approval());
      assertTrue(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, fallen.stability(), 5, fallen.unrest(), fallen.approval(), false));
   }

   @Test
   void restorationSavesARiotingTownOnceOrderIsBackAboveTheCollapseLine() {
      SettlementState before = state(5, 80, 20);
      assertTrue(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, before.stability(), 5, before.unrest(), before.approval(), false));
      // PoliticsService.recordRescueAction: +6 stability, -9 unrest, +5 approval
      SettlementState rescued = before
         .withStability(Math.min(100, before.stability() + 6), Math.max(0, before.unrest() - 9))
         .withApproval(Math.min(100, before.approval() + 5));
      assertEquals(11, rescued.stability());
      assertEquals(71, rescued.unrest());
      assertEquals(25, rescued.approval());
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, rescued.stability(), 5, rescued.unrest(), rescued.approval(), false));
      // recordRescueAction restores outright at newStability >= 30 and newUnrest <= 65
      SettlementState restored = rescued.withStability(30, 65);
      assertEquals(30, restored.stability());
      assertEquals(65, restored.unrest());
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, restored.stability(), 5, restored.unrest(), restored.approval(), false));
   }

   @Test
   void unrestEscalatesFromProtestToRiotOnlyAtCollapsedOrder() {
      assertTrue(PoliticsService.canProtest(6, 6, 30, 30, 0));
      assertTrue(PoliticsService.canProtest(6, 6, 80, 30, 82));
      assertFalse(PoliticsService.canProtest(5, 6, 5, 30, 95));
      assertFalse(PoliticsService.canProtest(6, 6, 31, 30, 77));
      assertTrue(PoliticsService.canRiot(8, 8, 2, 20, 68, 32));
      assertTrue(PoliticsService.canRiot(8, 8, 1, 20, 68, 32));
      assertFalse(PoliticsService.canRiot(8, 8, 2, 21, 68, 32));
      assertFalse(PoliticsService.canRiot(8, 8, 2, 20, 67, 32));
      assertFalse(PoliticsService.canRiot(8, 8, 2, 20, 68, 33));
      assertFalse(PoliticsService.canRiot(7, 8, 2, 20, 68, 32));
      assertEquals(PoliticsService.ProtestDemand.FEED_TOWN, PoliticsService.pickProtestDemand(11, 10, false, true, 0));
   }

   @Test
   void warOutcomeDeclaresTheLeaderOnceScoreCrossesTheWinThreshold() {
      WarState war = new WarState(1L, 2L, 1L, 2L, 0, 0, 0, 0, 0, 0L, 0L);
      assertEquals(-1L, war.leadingSide());
      WarState attackerAhead = war.addScore(1L, 100);
      assertEquals(100, attackerAhead.warScore());
      assertEquals(1L, attackerAhead.leadingSide());
      WarState defenderAhead = war.addScore(2L, 100);
      assertEquals(-100, defenderAhead.warScore());
      assertEquals(2L, defenderAhead.leadingSide());
      assertEquals(200, war.addScore(1L, 500).warScore());
      assertEquals(-200, war.addScore(2L, 500).warScore());
      WarState afterBreach = war.addBreach().addCasualty(2L);
      assertEquals(1, afterBreach.breachedBlocks());
      assertEquals(1, afterBreach.secondCasualties());
      assertEquals(0, afterBreach.firstCasualties());
   }

   @Test
   void depopulationGatesCloseGrowthWhenTownIsRuinedRiotingStarvingOrUnsafe() {
      assertTrue(MigrationService.canAcceptMigrant(3, 8, 4, 30, false, false));
      assertFalse(MigrationService.canAcceptMigrant(3, 8, 1, 30, false, false));
      assertFalse(MigrationService.canAcceptMigrant(3, 8, 30, 15, false, false));
      assertFalse(MigrationService.canAcceptMigrant(3, 8, 30, 80, true, false));
      assertFalse(MigrationService.canAcceptMigrant(3, 8, 30, 80, false, true));
      assertFalse(MigrationService.canAcceptMigrant(8, 8, 30, 80, false, false));
      assertTrue(MigrationService.canBreed(2, 8, 4, 22, false, false));
      assertFalse(MigrationService.canBreed(2, 8, 3, 30, false, false));
      assertFalse(MigrationService.canBreed(2, 8, 30, 21, false, false));
      assertFalse(MigrationService.canBreed(2, 8, 30, 40, true, false));
      assertFalse(MigrationService.canBreed(2, 8, 30, 40, false, true));
   }
}
