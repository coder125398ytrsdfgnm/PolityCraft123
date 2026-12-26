package dev.politycraft.qa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.service.ExpansionService;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HousingPriorityTest {
   private static final Set<String> HOMES = Set.of("cottage", "house", "longhouse", "manor", "townhouse");

   @Test
   void deficitCountsResidentsWithoutABed() {
      assertEquals(4, ExpansionService.housingDeficit(4, 0, 0));
      assertEquals(2, ExpansionService.housingDeficit(4, 2, 0));
      assertEquals(0, ExpansionService.housingDeficit(4, 4, 0));
      assertEquals(-2, ExpansionService.housingDeficit(2, 4, 0));
      assertEquals(0, ExpansionService.housingDeficit(0, 0, 0));
   }

   @Test
   void housingGateOpensOnlyWhileSomeResidentHasNoBedOrPendingBed() {
      assertTrue(ExpansionService.housingGateOpen(4, 2, 0));
      assertTrue(ExpansionService.housingGateOpen(1, 0, 0));
      assertTrue(ExpansionService.housingGateOpen(5, 4, 0));
      assertTrue(ExpansionService.housingGateOpen(3, 2, 0));
   }

   @Test
   void housingGateClosesWhenEveryResidentIsCovered() {
      assertFalse(ExpansionService.housingGateOpen(0, 0, 0));
      assertFalse(ExpansionService.housingGateOpen(1, 2, 0));
      assertFalse(ExpansionService.housingGateOpen(2, 2, 0));
      assertFalse(ExpansionService.housingGateOpen(2, 2, 2));
      assertFalse(ExpansionService.housingGateOpen(3, 2, 1));
      assertFalse(ExpansionService.housingGateOpen(5, 4, 1));
   }

   @Test
   void housingPriorityCandidatesAreHomesOnly() {
      for (int residents = 1; residents <= 30; residents++) {
         for (int settledBeds = 0; settledBeds <= 30; settledBeds++) {
            for (int pendingBeds = 0; pendingBeds <= 2; pendingBeds++) {
               if (!ExpansionService.housingGateOpen(residents, settledBeds, pendingBeds)) {
                  assertTrue(ExpansionService.housingPriorityCandidates(residents, settledBeds, pendingBeds, 3, 4).isEmpty());
                  continue;
               }

               List<String> picks = ExpansionService.housingPriorityCandidates(residents, settledBeds, pendingBeds, 3, 4);
               assertFalse(picks.isEmpty(), "homeless village must be offered a home");
               for (String bp : picks) {
                  assertTrue(HOMES.contains(bp), "non-housing candidate " + bp + " offered while homeless");
               }
            }
         }
      }
   }

   @Test
   void shortfallPicksEnoughBedsForEveryoneWaiting() {
      List<String> one = ExpansionService.housingPriorityCandidates(1, 0, 0, 1, 0);
      assertEquals(List.of("cottage", "house"), one);
      List<String> four = ExpansionService.housingPriorityCandidates(5, 1, 0, 2, 3);
      assertTrue(four.contains("longhouse"));
      assertTrue(four.contains("cottage") || four.contains("house"));
   }

   @Test
   void choosingBlueprintsNeverReturnsNonHomes() {
      for (int shortage = 1; shortage <= 12; shortage++) {
         for (int tier = 1; tier <= 6; tier++) {
            for (int built = 0; built <= 12; built++) {
               List<String> picks = ExpansionService.chooseHousingBlueprints(shortage, tier, built);
               assertFalse(picks.isEmpty());
               for (String bp : picks) {
                  assertTrue(HOMES.contains(bp), "non-housing blueprint " + bp);
               }
            }
         }
      }
   }
}
