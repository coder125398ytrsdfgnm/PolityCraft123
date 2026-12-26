package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HousingPriorityCandidateTest {
   private static final Set<String> HOMES = Set.of("cottage", "house", "longhouse", "townhouse", "manor");
   private static final Set<String> STOCK_INPUTS = Set.of("lumberyard", "mine-shaft");

   @Test
   void bedlessVillageIsOfferedOnlyHomes() {
      for (int residents = 1; residents <= 24; residents++) {
         for (int settledBeds = 0; settledBeds < residents; settledBeds++) {
            for (int pendingBeds = 0; pendingBeds <= 1; pendingBeds++) {
               if (residents <= settledBeds + pendingBeds) {
                  continue;
               }

               assertTrue(ExpansionService.housingGateOpen(residents, settledBeds, pendingBeds));
               for (int tier = 1; tier <= 6; tier++) {
                  List<String> picks = ExpansionService.housingPriorityCandidates(residents, settledBeds, pendingBeds, tier, residents / 2);
                  assertFalse(picks.isEmpty(), "deficit " + (residents - settledBeds - pendingBeds) + " must be offered a home");
                  for (String bp : picks) {
                     assertTrue(HOMES.contains(bp), "non-housing candidate offered while deficit > 0: " + bp);
                  }
               }
            }
         }
      }
   }

   @Test
   void zeroDeficitYieldsNoHousingOverrideAndNormalDemandResumes() {
      assertEquals(0, ExpansionService.housingDeficit(4, 4, 0));
      assertFalse(ExpansionService.housingGateOpen(4, 4, 0));
      assertTrue(ExpansionService.housingPriorityCandidates(4, 4, 0, 3, 4).isEmpty());
      assertFalse(ExpansionService.housingGateOpen(5, 4, 1));
      assertTrue(ExpansionService.housingPriorityCandidates(5, 4, 1, 3, 4).isEmpty());
      assertFalse(ExpansionService.housingGateOpen(0, 0, 0));
      assertFalse(ExpansionService.housingGateOpen(3, 4, 0));
   }

   @Test
   void housingCandidatesLeadWithTheFirstHousingBlueprint() {
      List<String> expected = ExpansionService.chooseHousingBlueprints(3, 2, 1);
      List<String> picks = ExpansionService.housingPriorityCandidates(5, 2, 0, 2, 1);
      assertEquals(expected, picks);
      assertTrue(HOMES.contains(picks.get(0)));
   }

   @Test
   void stockInputsOnlyWhenNoHomeIsAffordable() {
      assertTrue(ExpansionService.housingStockInputs(true, false, true, false, true).isEmpty());
      assertEquals(List.of("lumberyard", "mine-shaft"), ExpansionService.housingStockInputs(false, false, true, false, true));
      assertEquals(List.of("lumberyard"), ExpansionService.housingStockInputs(false, false, true, false, false));
      assertEquals(List.of("mine-shaft"), ExpansionService.housingStockInputs(false, true, true, false, true));
      assertTrue(ExpansionService.housingStockInputs(false, true, true, true, true).isEmpty());
      for (String bp : ExpansionService.housingStockInputs(false, false, true, false, true)) {
         assertTrue(STOCK_INPUTS.contains(bp));
      }
   }

   @Test
   void showcaseFallbackNeverFiresWhileDeficitRemains() {
      for (int built = 0; built <= 20; built++) {
         for (int tier = 1; tier <= 6; tier++) {
            for (int residents = 1; residents <= 30; residents++) {
               for (int deficit = 1; deficit <= 6; deficit++) {
                  assertFalse(ExpansionService.showcaseAllowed(built, tier, residents, deficit));
               }
            }
         }
      }

      assertTrue(ExpansionService.showcaseAllowed(8, 2, 8, 0));
      assertTrue(ExpansionService.showcaseAllowed(4, 3, 12, -3));
      assertFalse(ExpansionService.showcaseAllowed(8, 1, 8, 0));
      assertFalse(ExpansionService.showcaseAllowed(6, 2, 8, 0));
   }
}
