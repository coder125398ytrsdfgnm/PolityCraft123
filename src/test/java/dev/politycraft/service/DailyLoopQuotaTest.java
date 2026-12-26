package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.politycraft.model.RoleType;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DailyLoopQuotaTest {
   private static int total(Map<RoleType, Integer> quotas) {
      return quotas.values().stream().mapToInt(Integer::intValue).sum();
   }

   @Test
   void singleResidentIsMagistrateOnly() {
      Map<RoleType, Integer> q = RoleAllocator.computeQuotas(1, 50, 50, 50, 50, 0, 0, false, true);
      assertEquals(Map.of(RoleType.MAGISTRATE, 1), q);
   }

   @Test
   void twoResidentsGetMagistrateAndGuardWhenStockedAndIdle() {
      Map<RoleType, Integer> q = RoleAllocator.computeQuotas(2, 50, 50, 50, 50, 0, 0, false, true);
      assertEquals(1, q.get(RoleType.MAGISTRATE));
      assertEquals(1, q.get(RoleType.HORSE_GUARD));
      assertEquals(2, total(q));
   }

   @Test
   void zeroStockStartupAssignsProducersBeforeBuilder() {
      Map<RoleType, Integer> two = RoleAllocator.computeQuotas(2, 0, 0, 0, 0, 0, 0, false, true);
      assertEquals(1, two.get(RoleType.FARMER));
      assertEquals(null, two.get(RoleType.BUILDER));

      Map<RoleType, Integer> three = RoleAllocator.computeQuotas(3, 0, 0, 0, 0, 0, 0, false, true);
      assertEquals(1, three.get(RoleType.LUMBERJACK));
      assertEquals(null, three.get(RoleType.BUILDER));

      Map<RoleType, Integer> four = RoleAllocator.computeQuotas(4, 0, 0, 0, 0, 0, 0, false, true);
      assertEquals(1, four.get(RoleType.MINER));
      assertEquals(null, four.get(RoleType.BUILDER));

      Map<RoleType, Integer> busy = RoleAllocator.computeQuotas(4, 0, 0, 0, 0, 1, 0, false, true);
      assertEquals(1, busy.get(RoleType.BUILDER));
   }

   @Test
   void threeResidentsAlwaysAddAFarmer() {
      Map<RoleType, Integer> q = RoleAllocator.computeQuotas(3, 50, 50, 50, 50, 0, 0, false, true);
      assertEquals(1, q.get(RoleType.FARMER));
      assertEquals(3, total(q));
   }

   @Test
   void lowStockAddsProducerRoles() {
      Map<RoleType, Integer> wood = RoleAllocator.computeQuotas(5, 50, 10, 50, 50, 0, 0, false, true);
      assertEquals(1, wood.get(RoleType.LUMBERJACK));

      Map<RoleType, Integer> stone = RoleAllocator.computeQuotas(6, 50, 50, 10, 50, 0, 0, false, true);
      assertEquals(1, stone.get(RoleType.MINER));

      Map<RoleType, Integer> iron = RoleAllocator.computeQuotas(9, 50, 50, 50, 5, 0, 0, false, true);
      assertEquals(1, iron.get(RoleType.SMITH));

      Map<RoleType, Integer> ironSmall = RoleAllocator.computeQuotas(8, 50, 50, 50, 5, 0, 0, false, true);
      assertEquals(null, ironSmall.get(RoleType.SMITH));
   }

   @Test
   void secondBuilderOnlyWithJobsAndEightResidents() {
      Map<RoleType, Integer> idle = RoleAllocator.computeQuotas(8, 50, 50, 50, 50, 0, 0, false, true);
      assertEquals(1, idle.get(RoleType.BUILDER));

      Map<RoleType, Integer> busy = RoleAllocator.computeQuotas(8, 50, 50, 50, 50, 1, 0, false, true);
      assertEquals(2, busy.get(RoleType.BUILDER));

      Map<RoleType, Integer> small = RoleAllocator.computeQuotas(7, 50, 50, 50, 50, 1, 0, false, true);
      assertEquals(1, small.get(RoleType.BUILDER));
   }

   @Test
   void warDraftsMilitiaAndSkipsCouriers() {
      Map<RoleType, Integer> q = RoleAllocator.computeQuotas(6, 50, 50, 50, 50, 1, 0, true, true);
      assertEquals(2, q.get(RoleType.MILITIA));
      assertEquals(null, q.get(RoleType.COURIER));
      assertEquals(6, total(q));
   }

   @Test
   void tradeOpenAddsCourierFromFiveResidents() {
      Map<RoleType, Integer> q = RoleAllocator.computeQuotas(6, 50, 50, 10, 50, 0, 0, false, true);
      assertEquals(1, q.get(RoleType.COURIER));
      assertEquals(6, total(q));
   }

   @Test
   void surplusResidentsFillHaulerMilitiaAndBuilderBeforeAnythingElse() {
      Map<RoleType, Integer> q = RoleAllocator.computeQuotas(20, 50, 50, 50, 50, 0, 0, false, false);
      assertEquals(20, total(q));
      assertEquals(1, q.get(RoleType.MAGISTRATE));
      assertEquals(4, q.get(RoleType.BUILDER));
      assertEquals(1, q.get(RoleType.FARMER));
      assertEquals(0, q.getOrDefault(RoleType.LUMBERJACK, 0));
      assertEquals(0, q.getOrDefault(RoleType.MINER, 0));
      assertEquals(4, q.get(RoleType.HAULER));
      assertEquals(0, q.getOrDefault(RoleType.SMITH, 0));
      assertEquals(6, q.get(RoleType.MILITIA));
      assertEquals(0, q.getOrDefault(RoleType.COURIER, 0));
      assertEquals(4, q.get(RoleType.HORSE_GUARD));
   }

   @Test
   void zeroResidentsMeansNoQuotas() {
      assertEquals(Map.of(), RoleAllocator.computeQuotas(0, 0, 0, 0, 0, 0, 0, true, true));
   }
}
