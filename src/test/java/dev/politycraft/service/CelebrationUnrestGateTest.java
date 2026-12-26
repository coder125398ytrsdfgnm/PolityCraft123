package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CelebrationUnrestGateTest {
   @Test
   void aCelebrationBoostOnlyAppliesWhileNobodyIsProtestingOrStriking() {
      assertTrue(PoliticsService.celebrationBoostActive(true, false, false));
      assertFalse(PoliticsService.celebrationBoostActive(true, true, false));
      assertFalse(PoliticsService.celebrationBoostActive(true, false, true));
      assertFalse(PoliticsService.celebrationBoostActive(false, false, false));
   }

   @Test
   void aCelebrationCannotStartDuringAStrikeOrProtest() {
      assertFalse(PoliticsService.celebrationBlockedByUnrest(false, false, false));
      assertTrue(PoliticsService.celebrationBlockedByUnrest(true, false, false));
      assertTrue(PoliticsService.celebrationBlockedByUnrest(false, true, false));
      assertTrue(PoliticsService.celebrationBlockedByUnrest(false, false, true));
   }
}
