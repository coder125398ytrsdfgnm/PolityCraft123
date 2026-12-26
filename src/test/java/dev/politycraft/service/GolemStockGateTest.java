package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.politycraft.service.RoleAllocator.GuardForgeChoice;
import org.junit.jupiter.api.Test;

class GolemStockGateTest {
   private static final int IRON_COST = 36;

   @Test
   void noIronStockNoGolemNoCoinsMeansNone() {
      assertEquals(GuardForgeChoice.NONE, RoleAllocator.nextGuardForge(false, 0, 2, 0, IRON_COST, false, 0L, true));
   }

   @Test
   void ironAtOrAboveCostForgesIronGolem() {
      assertEquals(GuardForgeChoice.IRON, RoleAllocator.nextGuardForge(false, 0, 2, IRON_COST, IRON_COST, false, 0L, true));
      assertEquals(GuardForgeChoice.IRON, RoleAllocator.nextGuardForge(false, 0, 2, IRON_COST + 20, IRON_COST, true, 500L, true));
   }

   @Test
   void ironBelowCostDoesNotForgeFreeGolem() {
      assertEquals(GuardForgeChoice.NONE, RoleAllocator.nextGuardForge(false, 0, 2, IRON_COST - 1, IRON_COST, false, 100L, true));
   }

   @Test
   void guardCapBlocksBothPaths() {
      assertEquals(GuardForgeChoice.NONE, RoleAllocator.nextGuardForge(false, 2, 2, 100, IRON_COST, true, 500L, true));
   }

   @Test
   void collapsingTownForgesNothing() {
      assertEquals(GuardForgeChoice.NONE, RoleAllocator.nextGuardForge(true, 0, 2, 100, IRON_COST, true, 500L, true));
   }

   @Test
   void unloadedCentreForgesNothing() {
      assertEquals(GuardForgeChoice.NONE, RoleAllocator.nextGuardForge(false, 0, 2, 100, IRON_COST, true, 500L, false));
   }

   @Test
   void coinHireWhenIronShortAndTreasuryAllows() {
      assertEquals(GuardForgeChoice.COINS, RoleAllocator.nextGuardForge(false, 0, 2, 0, IRON_COST, true, 25L, true));
      assertEquals(GuardForgeChoice.NONE, RoleAllocator.nextGuardForge(false, 0, 2, 0, IRON_COST, true, 24L, true));
   }
}
