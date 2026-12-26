package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScaffoldLiftRuleTest {
   @Test
   void oneBlockDipDoesNotPlaceScaffolding() {
      assertFalse(VillagerBehaviorService.shouldScaffoldLiftOut(3, 0));
      assertFalse(VillagerBehaviorService.shouldScaffoldLiftOut(4, 0));
   }

   @Test
   void twoBlockRimWithOpenSidePlacesScaffolding() {
      assertTrue(VillagerBehaviorService.shouldScaffoldLiftOut(3, 1));
      assertTrue(VillagerBehaviorService.shouldScaffoldLiftOut(4, 2));
   }

   @Test
   void tooFewHighSidesDoesNotPlaceScaffolding() {
      assertFalse(VillagerBehaviorService.shouldScaffoldLiftOut(2, 2));
      assertFalse(VillagerBehaviorService.shouldScaffoldLiftOut(0, 0));
   }
}
