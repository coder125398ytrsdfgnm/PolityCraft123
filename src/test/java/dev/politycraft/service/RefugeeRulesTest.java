package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RefugeeRulesTest {
   @Test
   void onlyLivingNonLeaderAdultsOfTheSourcePolityCanFlee() {
      assertTrue(MigrationService.canEmigrate(false, false, false, true));
      assertFalse(MigrationService.canEmigrate(true, false, false, true));
      assertFalse(MigrationService.canEmigrate(false, true, false, true));
      assertFalse(MigrationService.canEmigrate(false, false, true, true));
      assertFalse(MigrationService.canEmigrate(false, false, false, false));
   }
}
