package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class MasonryDemandTest {
   @Test
   void masonYardNeedsAMineAndStock() {
      assertTrue(ExpansionService.wantsMasonYard(true, false, 22, 16));
      assertTrue(ExpansionService.wantsMasonYard(true, false, 40, 22));
      assertFalse(ExpansionService.wantsMasonYard(false, false, 64, 64));
      assertFalse(ExpansionService.wantsMasonYard(true, true, 64, 64));
      assertFalse(ExpansionService.wantsMasonYard(true, false, 21, 64));
      assertFalse(ExpansionService.wantsMasonYard(true, false, 64, 15));
   }

   @Test
   void masonryIsNeverDemandedWithoutAMine() {
      List<String> asked = List.of("mine-shaft", "mason-yard", "lumberyard");
      assertTrue(ExpansionService.withoutStoneDemand(asked, false).contains("mine-shaft"));
      assertFalse(ExpansionService.withoutStoneDemand(asked, false).contains("mason-yard"));
      assertTrue(ExpansionService.withoutStoneDemand(asked, true).contains("mason-yard"));
   }

   @Test
   void masonYardCostsStoneAndWoodAndIsSupported() {
      assertTrue(BlueprintPlanner.supported("mason-yard"));
      assertTrue(BlueprintPlanner.cost("mason-yard").getOrDefault("stone", 0) > 0);
      assertTrue(BlueprintPlanner.cost("mason-yard").getOrDefault("wood", 0) > 0);
   }
}
