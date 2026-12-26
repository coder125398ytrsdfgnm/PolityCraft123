package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WaterRescueTest {
   @Test
   void hardRescueOnlyAfterPersistentWaterExposure() {
      assertFalse(VillagerBehaviorService.shouldHardRescueFromWater(0L, 10000L));
      assertFalse(VillagerBehaviorService.shouldHardRescueFromWater(1000L, 5999L));
      assertTrue(VillagerBehaviorService.shouldHardRescueFromWater(1000L, 6000L));
      assertTrue(VillagerBehaviorService.shouldHardRescueFromWater(1000L, 9000L));
   }
}
