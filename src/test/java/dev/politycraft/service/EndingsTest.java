package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.SettlementState;
import dev.politycraft.model.SettlementTier;
import dev.politycraft.model.SettlementTier.TierDecision;
import dev.politycraft.model.WarState;
import org.junit.jupiter.api.Test;

/**
 * Endings of a town, driven through the same decision functions the simulation calls:
 * tier ascension and demotion ({@link SettlementTier#decideTierTransition}, called by
 * ExpansionService.evaluate), protest/riot -> fall or restoration
 * ({@link PoliticsService}), war score ({@link WarState}), and population gates
 * ({@link MigrationService}).
 */
class EndingsTest {
   private static final int HAMLET_POP = 5;
   private static final int VILLAGE_POP = 9;
   private static final int TOWN_POP = 14;
   private static final int CITY_POP = 22;
   private static final int KINGDOM_POP = 32;
   private static final long GRACE_MS = 180_000L;
   private static final long NOW = 1_000_000L;
   private static final int ANARCHY_MIN_POP = 10;
   private static final int ANARCHY_STABILITY = 5;
   private static final int RIOT_MIN_POP = 8;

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

   private static SettlementTier.TierMetrics weak() {
      return metrics(0, 1, 0, 0, 0L, 0, 0, false, false, false, false, 0);
   }

   private static SettlementTier.TierMetrics hamletReady() {
      return metrics(5, 1, 0, 12, 0L, 2, 0, false, false, false, false, 0);
   }

   private static SettlementTier.TierMetrics villageReady() {
      return metrics(9, 9, 0, 28, 0L, 5, 2, true, true, false, false, 0);
   }

   private static SettlementTier.TierMetrics townReady() {
      return metrics(14, 14, 30, 50, 8L, 9, 3, true, true, true, true, 2);
   }

   private static SettlementTier.TierMetrics cityReady() {
      return metrics(22, 24, 50, 80, 25L, 15, 5, true, true, true, true, 4);
   }

   private static SettlementTier.TierMetrics kingdomReady() {
      return metrics(32, 36, 90, 120, 60L, 22, 7, true, true, true, true, 6);
   }

   private static SettlementTier evaluate(SettlementTier.TierMetrics m) {
      return SettlementTier.evaluateTier(m, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP);
   }

   private static SettlementTier.TierTransition transition(
      SettlementTier current, SettlementTier.TierMetrics m, long demoteWarningAt, long now
   ) {
      return SettlementTier.decideTierTransition(
         current, m, HAMLET_POP, VILLAGE_POP, TOWN_POP, CITY_POP, KINGDOM_POP, demoteWarningAt, now, GRACE_MS
      );
   }

   @Test
   void ascensionReachesKingdomThroughEvaluateTierAndPromotes() {
      assertEquals(SettlementTier.CITY, evaluate(cityReady()));
      assertEquals(SettlementTier.KINGDOM, evaluate(kingdomReady()));
      SettlementTier.TierTransition promoted = transition(SettlementTier.CITY, kingdomReady(), 0L, NOW);
      assertEquals(TierDecision.PROMOTE, promoted.decision());
      assertEquals(SettlementTier.KINGDOM, promoted.target());
   }

   @Test
   void declineWarnsFirstThenDemotesOnlyAfterTheGracePeriod() {
      SettlementTier.TierTransition warned = transition(SettlementTier.CITY, townReady(), 0L, NOW);
      assertEquals(TierDecision.WARN_DEMOTION, warned.decision());
      assertEquals(TierDecision.HOLD, transition(SettlementTier.CITY, townReady(), NOW, NOW + GRACE_MS - 1L).decision());
      SettlementTier.TierTransition demoted = transition(SettlementTier.CITY, townReady(), NOW, NOW + GRACE_MS);
      assertEquals(TierDecision.DEMOTE, demoted.decision());
      assertEquals(SettlementTier.TOWN, demoted.target());
   }

   @Test
   void recoveryBeforeTheGracePeriodClearsTheDemotionWarning() {
      SettlementTier.TierTransition cleared = transition(SettlementTier.CITY, cityReady(), NOW, NOW + 60_000L);
      assertEquals(TierDecision.CLEAR_WARNING, cleared.decision());
      assertEquals(SettlementTier.CITY, cleared.target());
      assertEquals(TierDecision.HOLD, transition(SettlementTier.CITY, cityReady(), 0L, NOW).decision());
   }

   @Test
   void everyTierDemotesToTheEvaluatedTierAfterGraceAndReAscendsOnRecovery() {
      SettlementTier[] tiers = new SettlementTier[]{
         SettlementTier.HAMLET, SettlementTier.VILLAGE, SettlementTier.TOWN, SettlementTier.CITY, SettlementTier.KINGDOM
      };
      SettlementTier.TierMetrics[] ready = new SettlementTier.TierMetrics[]{
         hamletReady(), villageReady(), townReady(), cityReady(), kingdomReady()
      };
      SettlementTier.TierMetrics[] oneTierDown = new SettlementTier.TierMetrics[]{
         weak(), hamletReady(), villageReady(), townReady(), cityReady()
      };
      SettlementTier[] downTiers = new SettlementTier[]{
         SettlementTier.SETTLEMENT, SettlementTier.HAMLET, SettlementTier.VILLAGE, SettlementTier.TOWN, SettlementTier.CITY
      };

      for (int i = 0; i < tiers.length; i++) {
         SettlementTier tier = tiers[i];
         assertEquals(TierDecision.WARN_DEMOTION, transition(tier, oneTierDown[i], 0L, NOW).decision(), tier.name());
         SettlementTier.TierTransition demoted = transition(tier, oneTierDown[i], NOW, NOW + GRACE_MS);
         assertEquals(TierDecision.DEMOTE, demoted.decision(), tier.name());
         assertEquals(downTiers[i], demoted.target(), tier.name());

         SettlementTier.TierTransition comeback = transition(demoted.target(), ready[i], 0L, NOW);
         assertEquals(TierDecision.PROMOTE, comeback.decision(), tier.name());
         assertEquals(tier, comeback.target(), tier.name());
      }
   }

   @Test
   void villageWithEightResidentsDemotesToHamletAfterGrace() {
      SettlementTier.TierMetrics m = metrics(8, 9, 0, 28, 0L, 5, 2, true, true, false, false, 0);
      assertEquals(SettlementTier.HAMLET, evaluate(m));
      SettlementTier.TierTransition warned = transition(SettlementTier.VILLAGE, m, 0L, NOW);
      assertEquals(TierDecision.WARN_DEMOTION, warned.decision());
      assertEquals(SettlementTier.HAMLET, warned.target());
      assertEquals(TierDecision.HOLD, transition(SettlementTier.VILLAGE, m, NOW, NOW + GRACE_MS - 1L).decision());
      SettlementTier.TierTransition demoted = transition(SettlementTier.VILLAGE, m, NOW, NOW + GRACE_MS);
      assertEquals(TierDecision.DEMOTE, demoted.decision());
      assertEquals(SettlementTier.HAMLET, demoted.target());
      assertEquals(TierDecision.HOLD, transition(SettlementTier.HAMLET, m, 0L, NOW).decision());
      assertEquals(TierDecision.PROMOTE, transition(SettlementTier.HAMLET, villageReady(), 0L, NOW).decision());
   }

   @Test
   void townWithThirteenResidentsDemotesToVillageAfterGrace() {
      SettlementTier.TierMetrics m = metrics(13, 14, 30, 50, 8L, 9, 3, true, true, true, true, 2);
      assertEquals(SettlementTier.VILLAGE, evaluate(m));
      SettlementTier.TierTransition warned = transition(SettlementTier.TOWN, m, 0L, NOW);
      assertEquals(TierDecision.WARN_DEMOTION, warned.decision());
      assertEquals(SettlementTier.VILLAGE, warned.target());
      SettlementTier.TierTransition demoted = transition(SettlementTier.TOWN, m, NOW, NOW + GRACE_MS);
      assertEquals(TierDecision.DEMOTE, demoted.decision());
      assertEquals(SettlementTier.VILLAGE, demoted.target());
   }

   @Test
   void villageMissingFarmAndEconomyDemotesToHamletAfterGrace() {
      SettlementTier.TierMetrics m = metrics(9, 9, 0, 16, 0L, 5, 2, false, false, false, false, 0);
      assertEquals(SettlementTier.HAMLET, evaluate(m));
      assertEquals(TierDecision.WARN_DEMOTION, transition(SettlementTier.VILLAGE, m, 0L, NOW).decision());
      SettlementTier.TierTransition demoted = transition(SettlementTier.VILLAGE, m, NOW, NOW + GRACE_MS);
      assertEquals(TierDecision.DEMOTE, demoted.decision());
      assertEquals(SettlementTier.HAMLET, demoted.target());
   }

   @Test
   void demoteWarningTimestampRoundTripsThroughSettlementState() {
      SettlementState state = SettlementState.initial(1L, 0L, 3_600_000L);
      assertEquals(0L, state.demoteWarningAt());
      SettlementState warned = state.withDemoteWarningAt(NOW);
      assertEquals(NOW, warned.demoteWarningAt());
      assertEquals(state.stability(), warned.stability());
      assertEquals(state.approval(), warned.approval());
      assertEquals(0L, warned.withDemoteWarningAt(0L).demoteWarningAt());
   }

   @Test
   void fallToAnarchyNeedsVacantSeatCollapsedOrderAndMinimumPopulation() {
      assertTrue(PoliticsService.shouldCollapseToAnarchy(true, 10, ANARCHY_MIN_POP, 2, 5, ANARCHY_STABILITY, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(false, 10, ANARCHY_MIN_POP, 2, 5, ANARCHY_STABILITY, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 9, ANARCHY_MIN_POP, 2, 5, ANARCHY_STABILITY, 75, 25, false));
      assertTrue(PoliticsService.shouldCollapseToAnarchy(true, 10, ANARCHY_MIN_POP, 1, 5, ANARCHY_STABILITY, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, ANARCHY_MIN_POP, 2, 6, ANARCHY_STABILITY, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, ANARCHY_MIN_POP, 2, 5, ANARCHY_STABILITY, 74, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, ANARCHY_MIN_POP, 2, 5, ANARCHY_STABILITY, 75, 26, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, ANARCHY_MIN_POP, 2, 5, ANARCHY_STABILITY, 75, 25, true));
   }

   @Test
   void riotEndsInRestorationUnlessTheSeatIsVacantAndOrderCollapsed() {
      // Same post-riot state: a living leader yields restoration, a vacant seat falls to anarchy.
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 12, ANARCHY_MIN_POP, 3, 5, ANARCHY_STABILITY, 75, 25, true));
      assertTrue(PoliticsService.shouldCollapseToAnarchy(true, 12, ANARCHY_MIN_POP, 3, 5, ANARCHY_STABILITY, 75, 25, false));
   }

   @Test
   void riotBreaksOutAtCollapsedApprovalUnrestAndStabilityAtAnyTier() {
      assertTrue(PoliticsService.canRiot(RIOT_MIN_POP, RIOT_MIN_POP, 2, 20, 68, 32));
      assertTrue(PoliticsService.canRiot(RIOT_MIN_POP, RIOT_MIN_POP, 1, 20, 68, 32));
      assertFalse(PoliticsService.canRiot(RIOT_MIN_POP - 1, RIOT_MIN_POP, 2, 20, 68, 32));
      assertFalse(PoliticsService.canRiot(RIOT_MIN_POP, RIOT_MIN_POP, 2, 21, 68, 32));
      assertFalse(PoliticsService.canRiot(RIOT_MIN_POP, RIOT_MIN_POP, 2, 20, 67, 32));
      assertFalse(PoliticsService.canRiot(RIOT_MIN_POP, RIOT_MIN_POP, 2, 20, 68, 33));
   }

   @Test
   void protestNeedsMinimumPopulationAndLowApprovalOrHighUnrest() {
      assertTrue(PoliticsService.canProtest(6, 6, 30, 30, 0));
      assertTrue(PoliticsService.canProtest(6, 6, 60, 30, 78));
      assertFalse(PoliticsService.canProtest(5, 6, 30, 30, 0));
      assertFalse(PoliticsService.canProtest(6, 6, 31, 30, 77));
   }

   @Test
   void restorationFromAnarchyGateNeedsRuinedTownResidentsFoodAndCooldown() {
      long cooldown = 600_000L;
      assertTrue(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 12, 12, cooldown, cooldown));
      assertFalse(PoliticsService.canRestoreFromAnarchy(false, 5, 5, 12, 12, cooldown, cooldown));
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 4, 5, 12, 12, cooldown, cooldown));
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 11, 12, cooldown, cooldown));
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 12, 12, cooldown - 1L, cooldown));
   }

   @Test
   void warScoreReachesTheVictoryThresholdFromBellCapturesAndCasualties() {
      WarState war = new WarState(1L, 2L, 1L, 2L, 0, 0, 0, 0, 0, NOW, 0L);
      WarState afterOneBell = war.addScore(1L, 60);
      assertEquals(60, afterOneBell.warScore());
      assertTrue(Math.abs(afterOneBell.warScore()) < 100);
      assertEquals(1L, afterOneBell.leadingSide());
      WarState afterTwoBells = afterOneBell.addScore(1L, 60);
      assertTrue(Math.abs(afterTwoBells.warScore()) >= 100);
      WarState defenderLead = war.addScore(2L, 60).addScore(2L, 60);
      assertEquals(-120, defenderLead.warScore());
      assertEquals(2L, defenderLead.leadingSide());
      WarState casualties = war.addCasualty(2L).addCasualty(2L).addCasualty(2L).addScore(1L, 12 * 3)
         .addScore(1L, 12 * 3).addScore(1L, 12 * 3).addScore(1L, 12);
      assertTrue(Math.abs(casualties.warScore()) >= 100);
   }

   @Test
   void vacatedTownGetsRescueMigrantsInsteadOfVanishing() {
      assertTrue(MigrationService.canAcceptMigrant(0, 5, 48, 78, false, false));
      assertTrue(MigrationService.canAcceptMigrant(2, 5, 2, 25, false, false));
      assertFalse(MigrationService.canAcceptMigrant(2, 5, 2, 24, false, false));
      assertFalse(MigrationService.canAcceptMigrant(0, 5, 48, 78, true, false));
      assertFalse(MigrationService.canAcceptMigrant(0, 5, 48, 78, false, true));
   }
}
