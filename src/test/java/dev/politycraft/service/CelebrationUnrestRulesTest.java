package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CelebrationUnrestRulesTest {
   @Test
   void celebrationEndsWhenProtestOrStrikeStarts() {
      assertFalse(PoliticsService.celebrationCancelledByUnrest(false, false));
      assertTrue(PoliticsService.celebrationCancelledByUnrest(true, false));
      assertTrue(PoliticsService.celebrationCancelledByUnrest(false, true));
      assertTrue(PoliticsService.celebrationCancelledByUnrest(true, true));
   }

   @Test
   void celebrationStartIsBlockedByUnrest() {
      assertFalse(PoliticsService.celebrationBlockedByUnrest(false, false, false));
      assertTrue(PoliticsService.celebrationBlockedByUnrest(true, false, false));
      assertTrue(PoliticsService.celebrationBlockedByUnrest(false, true, false));
      assertTrue(PoliticsService.celebrationBlockedByUnrest(false, false, true));
   }
}
