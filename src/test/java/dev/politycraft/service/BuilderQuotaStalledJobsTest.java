package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.politycraft.model.RoleType;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BuilderQuotaStalledJobsTest {
   @Test
   void stalledJobsStillCountAsWorkForTheBuilderQuota() {
      assertEquals(2, RoleAllocator.workSignal(0, 2, false));
      Map<RoleType, Integer> q = RoleAllocator.computeQuotas(4, 1, 0, 14, 0, RoleAllocator.workSignal(0, 2, false), 0, false, true);
      assertEquals(1, q.getOrDefault(RoleType.BUILDER, 0));
   }

   @Test
   void clearTaskAloneIsWork() {
      assertEquals(1, RoleAllocator.workSignal(0, 0, true));
   }

   @Test
   void noJobsNoClearTaskGivesNoBuilderForSmallTown() {
      Map<RoleType, Integer> q = RoleAllocator.computeQuotas(4, 1, 0, 14, 0, 0, 0, false, true);
      assertEquals(0, q.getOrDefault(RoleType.BUILDER, 0));
   }
}
