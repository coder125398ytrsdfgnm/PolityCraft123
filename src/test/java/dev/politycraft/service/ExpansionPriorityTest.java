package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.StructureKind;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExpansionPriorityTest {
   @Test
   void priorityCandidatesAreEmptyWhenHousingIsNotDue() {
      assertTrue(ExpansionService.housingPriorityCandidates(5, 4, 2, 3, 4).isEmpty());
      assertTrue(ExpansionService.housingPriorityCandidates(0, 0, 0, 1, 0).isEmpty());
      assertTrue(ExpansionService.housingPriorityCandidates(2, 2, 0, 3, 4).isEmpty());
      assertTrue(ExpansionService.housingPriorityCandidates(1, 3, 0, 2, 4).isEmpty());
   }

   @Test
   void priorityCandidatesAreHomesOnlyWhenHousingIsDue() {
      List<String> two = ExpansionService.housingPriorityCandidates(2, 0, 0, 1, 0);
      assertEquals(List.of("cottage", "house"), two);
      List<String> three = ExpansionService.housingPriorityCandidates(3, 0, 0, 1, 0);
      assertEquals(List.of("house", "cottage"), three);
      List<String> sevenTier2 = ExpansionService.housingPriorityCandidates(7, 0, 0, 2, 0);
      assertEquals(List.of("longhouse", "house", "cottage"), sevenTier2);

      for (String bp : sevenTier2) {
         assertTrue(BlueprintPlanner.kindOf(bp) == StructureKind.HOUSE, bp + " is not housing");
      }
   }

   @Test
   void largeShortageAtHighTierOffersManor() {
      List<String> picks = ExpansionService.chooseHousingBlueprints(5, 4, 0);
      assertEquals(List.of("longhouse", "manor", "house", "cottage"), picks);
      assertEquals(List.of("longhouse", "house", "cottage"), ExpansionService.chooseHousingBlueprints(5, 2, 0));
      assertEquals(List.of("house", "cottage"), ExpansionService.chooseHousingBlueprints(5, 1, 0));
   }

   @Test
   void housingStockInputsOnlyWhenNoHomeIsAffordable() {
      assertTrue(ExpansionService.housingStockInputs(true, false, true, false, true).isEmpty());
      assertEquals(List.of("lumberyard", "mine-shaft"), ExpansionService.housingStockInputs(false, false, true, false, true));
      assertTrue(ExpansionService.housingStockInputs(false, true, true, true, true).isEmpty());
   }

   @Test
   void showcaseOpensOnlyForCoveredTownsOnTheFourthMilestone() {
      assertTrue(ExpansionService.showcaseAllowed(4, 2, 8, 0));
      assertFalse(ExpansionService.showcaseAllowed(4, 2, 8, 1));
      assertFalse(ExpansionService.showcaseAllowed(5, 2, 8, 0));
      assertFalse(ExpansionService.showcaseAllowed(4, 1, 8, 0));
      assertFalse(ExpansionService.showcaseAllowed(4, 2, 7, 0));
   }

   @Test
   void showcaseIsOnlyAllowedWithoutAHousingDeficit() {
      assertTrue(ExpansionService.showcaseAllowed(4, 2, 8, 0));
      assertFalse(ExpansionService.showcaseAllowed(4, 2, 8, 1));
      assertFalse(ExpansionService.showcaseAllowed(3, 2, 8, 0));
      assertFalse(ExpansionService.showcaseAllowed(5, 2, 8, 0));
      assertFalse(ExpansionService.showcaseAllowed(4, 1, 8, 0));
      assertFalse(ExpansionService.showcaseAllowed(4, 2, 7, 0));
   }

   @Test
   void housingStockFallbackOnlyOffersProductionBuildingsWhenNoHomeIsAffordable() {
      assertEquals(List.of(), ExpansionService.housingStockInputs(true, false, true, false, true));
      assertEquals(List.of("lumberyard"), ExpansionService.housingStockInputs(false, false, true, true, true));
      assertEquals(List.of("mine-shaft"), ExpansionService.housingStockInputs(false, true, true, false, true));
      assertEquals(List.of("lumberyard", "mine-shaft"), ExpansionService.housingStockInputs(false, false, true, false, true));
      assertEquals(List.of(), ExpansionService.housingStockInputs(false, false, false, false, false));
      assertEquals(List.of(), ExpansionService.housingStockInputs(false, true, true, true, true));
   }

   @Test
   void wallSegmentBlocksScaleWithTierAndMilitaryFocus() {
      assertEquals(16, ExpansionService.requiredWallSegments(1, false));
      assertEquals(20, ExpansionService.requiredWallSegments(2, false));
      assertEquals(24, ExpansionService.requiredWallSegments(3, false));
      assertEquals(28, ExpansionService.requiredWallSegments(4, false));
      assertEquals(32, ExpansionService.requiredWallSegments(5, false));
      assertEquals(20, ExpansionService.requiredWallSegments(1, true));
      assertEquals(36, ExpansionService.requiredWallSegments(5, true));
      assertEquals(36, ExpansionService.requiredWallSegments(6, true));
   }
}
