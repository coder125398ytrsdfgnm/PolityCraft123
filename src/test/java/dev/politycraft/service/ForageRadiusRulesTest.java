package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ForageRadiusRulesTest {
   @Test
   void settleTwoChunkRadiusLooksPastTheClaimEdge() {
      assertEquals(48, VillagerBehaviorService.forageSearchRadius(2));
   }

   @Test
   void forageRadiusAlwaysReachesTheNearestWildTrees() {
      assertTrue(VillagerBehaviorService.forageSearchRadius(1) >= 32);
      assertTrue(VillagerBehaviorService.forageSearchRadius(2) > 28);
      assertEquals(64, VillagerBehaviorService.forageSearchRadius(6));
      assertEquals(64, VillagerBehaviorService.forageSearchRadius(3));
   }
}
