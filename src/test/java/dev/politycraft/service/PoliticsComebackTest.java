package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PoliticsComebackTest {
   private static final long COOLDOWN = 600_000L;

   @Test
   void ruinedTownWithReturningResidentsAndFoodComesBack() {
      assertTrue(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 12, 12, COOLDOWN, COOLDOWN));
   }

   @Test
   void livingTownNeverTriggersComeback() {
      assertFalse(PoliticsService.canRestoreFromAnarchy(false, 20, 5, 50, 12, COOLDOWN * 2, COOLDOWN));
   }

   @Test
   void tooFewResidentsBlocksComeback() {
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 4, 5, 12, 12, COOLDOWN, COOLDOWN));
   }

   @Test
   void tooLittleFoodBlocksComeback() {
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 11, 12, COOLDOWN, COOLDOWN));
   }

   @Test
   void comebackWaitsForCooldownAfterAnarchy() {
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 12, 12, COOLDOWN - 1, COOLDOWN));
   }
}
