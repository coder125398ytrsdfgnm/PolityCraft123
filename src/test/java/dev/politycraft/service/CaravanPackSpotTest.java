package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CaravanPackSpotTest {
   @Test
   void openAirOverSolidGroundIsSafe() {
      assertTrue(CourierService.packSpotIsSafe(true, false, true, false, true));
   }

   @Test
   void aSpotInsideAWallOrTheGroundIsNotSafe() {
      assertFalse(CourierService.packSpotIsSafe(false, false, true, false, true));
      assertFalse(CourierService.packSpotIsSafe(true, false, false, false, true));
      assertFalse(CourierService.packSpotIsSafe(true, false, true, false, false));
      assertFalse(CourierService.packSpotIsSafe(true, true, true, false, true));
      assertFalse(CourierService.packSpotIsSafe(true, false, true, true, true));
   }
}
