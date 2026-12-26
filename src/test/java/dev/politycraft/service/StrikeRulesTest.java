package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StrikeRulesTest {
   @Test
   void strikeDemandFollowsFoodThenWarThenTax() {
      assertEquals(PoliticsService.StrikeDemand.FEED_TOWN, PoliticsService.pickStrikeDemand(4, 25, true));
      assertEquals(PoliticsService.StrikeDemand.END_WAR, PoliticsService.pickStrikeDemand(20, 25, true));
      assertEquals(PoliticsService.StrikeDemand.CUT_TAXES, PoliticsService.pickStrikeDemand(20, 15, false));
      assertEquals(PoliticsService.StrikeDemand.FAIR_TREATMENT, PoliticsService.pickStrikeDemand(20, 10, false));
   }

   @Test
   void strikeDemandThresholds() {
      assertFalse(PoliticsService.isStrikeDemandMet(PoliticsService.StrikeDemand.FEED_TOWN, 15, 10, 30, 40, false));
      assertTrue(PoliticsService.isStrikeDemandMet(PoliticsService.StrikeDemand.FEED_TOWN, 16, 10, 30, 40, false));
      assertFalse(PoliticsService.isStrikeDemandMet(PoliticsService.StrikeDemand.CUT_TAXES, 20, 10, 30, 40, false));
      assertTrue(PoliticsService.isStrikeDemandMet(PoliticsService.StrikeDemand.CUT_TAXES, 20, 9, 30, 40, false));
      assertFalse(PoliticsService.isStrikeDemandMet(PoliticsService.StrikeDemand.END_WAR, 20, 10, 30, 40, true));
      assertTrue(PoliticsService.isStrikeDemandMet(PoliticsService.StrikeDemand.END_WAR, 20, 10, 30, 40, false));
      assertFalse(PoliticsService.isStrikeDemandMet(PoliticsService.StrikeDemand.FAIR_TREATMENT, 20, 10, 39, 40, false));
      assertFalse(PoliticsService.isStrikeDemandMet(PoliticsService.StrikeDemand.FAIR_TREATMENT, 20, 10, 45, 46, false));
      assertTrue(PoliticsService.isStrikeDemandMet(PoliticsService.StrikeDemand.FAIR_TREATMENT, 20, 10, 40, 45, false));
   }

   @Test
   void strikeKindEscalatesWithWarApprovalAndFood() {
      assertEquals(PoliticsService.StrikeKind.BUILDERS_MINERS, PoliticsService.pickStrikeKind(false, 40, 20, 10));
      assertEquals(PoliticsService.StrikeKind.FARMERS_HAULERS, PoliticsService.pickStrikeKind(false, 40, 20, 15));
      assertEquals(PoliticsService.StrikeKind.BUILDERS_MINERS, PoliticsService.pickStrikeKind(false, 40, 8, 20));
      assertEquals(PoliticsService.StrikeKind.GENERAL, PoliticsService.pickStrikeKind(true, 40, 20, 10));
      assertEquals(PoliticsService.StrikeKind.GENERAL, PoliticsService.pickStrikeKind(false, 20, 20, 10));
   }

   @Test
   void unresolvedStrikeEscalatesOnlyOnceAndAfterDelay() {
      assertFalse(PoliticsService.shouldEscalateStrike(PoliticsService.StrikeKind.BUILDERS_MINERS, 1000L, 1000L + 179999L, 180000L));
      assertTrue(PoliticsService.shouldEscalateStrike(PoliticsService.StrikeKind.BUILDERS_MINERS, 1000L, 1000L + 180000L, 180000L));
      assertFalse(PoliticsService.shouldEscalateStrike(PoliticsService.StrikeKind.GENERAL, 1000L, 1000L + 999999L, 180000L));
      assertFalse(PoliticsService.shouldEscalateStrike(PoliticsService.StrikeKind.NONE, 1000L, 1000L + 999999L, 180000L));
   }

   @Test
   void celebrationIsBlockedWhileUnrestIsActive() {
      assertFalse(PoliticsService.celebrationBlockedByUnrest(false, false, false));
      assertTrue(PoliticsService.celebrationBlockedByUnrest(true, false, false));
      assertTrue(PoliticsService.celebrationBlockedByUnrest(false, true, false));
      assertTrue(PoliticsService.celebrationBlockedByUnrest(false, false, true));
   }
}
