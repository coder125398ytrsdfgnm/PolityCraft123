package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class JailRoutingTest {
   @Test
   void jailVolumeCoversOnlyTheFootprintBox() {
      assertTrue(VillagerBehaviorService.insideJailVolume(10, 64, 10, 8, 64, 8, 12, 70, 12));
      assertTrue(VillagerBehaviorService.insideJailVolume(8, 70, 12, 8, 64, 8, 12, 70, 12));
      assertFalse(VillagerBehaviorService.insideJailVolume(7, 64, 10, 8, 64, 8, 12, 70, 12));
      assertFalse(VillagerBehaviorService.insideJailVolume(10, 71, 10, 8, 64, 8, 12, 70, 12));
      assertFalse(VillagerBehaviorService.insideJailVolume(10, 63, 10, 8, 64, 8, 12, 70, 12));
      assertFalse(VillagerBehaviorService.insideJailVolume(13, 64, 10, 8, 64, 8, 12, 70, 12));
   }
}
