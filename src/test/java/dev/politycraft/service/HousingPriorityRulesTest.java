package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.BuildJob;
import dev.politycraft.model.StructureKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HousingPriorityRulesTest {
   private static final Set<String> HOMES = Set.of("cottage", "house", "longhouse", "townhouse", "manor");

   private static BuildJob job(long id, String blueprint, long createdAt) {
      return new BuildJob(id, 1L, new UUID(0L, 0L), blueprint, StructureKind.BUILDING, 0, 64, 0, List.of(), 0, createdAt);
   }

   @Test
   void repairsFirstThenHousingThenEverythingElse() {
      BuildJob market = job(1L, "market-stall", 10L);
      BuildJob farm = job(2L, "farm-plot", 20L);
      BuildJob homeNew = job(3L, "house", 30L);
      BuildJob homeOld = job(4L, "cottage", 40L);
      BuildJob repair = job(5L, "repair", 50L);
      List<BuildJob> jobs = new ArrayList<>(List.of(market, farm, homeNew, homeOld, repair));
      jobs.sort(ConstructionService.jobPriorityOrder());
      assertEquals(List.of(repair, homeNew, homeOld, market, farm), jobs);
   }

   @Test
   void housingJobsStayAheadOfMarketsFarmsAndCivicWhileShortOfBeds() {
      List<BuildJob> jobs = new ArrayList<>();
      long id = 0L;
      for (String bp : List.of("farm-plot", "market-stall", "notice-kiosk", "well-fountain", "jail-house", "farm-plot", "market-stall")) {
         jobs.add(job(id++, bp, id * 10L));
      }

      for (String bp : HOMES) {
         jobs.add(job(id++, bp, 1000L + id));
      }

      jobs.sort(ConstructionService.jobPriorityOrder());
      for (int i = 0; i < HOMES.size(); i++) {
         assertTrue(HOMES.contains(jobs.get(i).blueprint()), "position " + i + " is " + jobs.get(i).blueprint());
      }

      assertFalse(HOMES.contains(jobs.get(HOMES.size()).blueprint()));
   }

   @Test
   void housingShortfallIsStrictDeficit() {
      assertTrue(ConstructionService.housingShortfall(3, 1, 0));
      assertTrue(ConstructionService.housingShortfall(1, 0, 0));
      assertTrue(ConstructionService.housingShortfall(4, 0, 2));
      assertFalse(ConstructionService.housingShortfall(2, 2, 0));
      assertFalse(ConstructionService.housingShortfall(3, 2, 1));
      assertFalse(ConstructionService.housingShortfall(0, 0, 0));
   }

   @Test
   void clearedNonHousingSiteNeverStartsWhileResidentsLackBeds() {
      for (int residents = 1; residents <= 20; residents++) {
         for (int settled = 0; settled <= 20; settled++) {
            for (int pending = 0; pending <= 3; pending++) {
               boolean shortfall = ConstructionService.housingShortfall(residents, settled, pending);
               for (String bp : List.of("market-stall", "farm-plot", "notice-kiosk", "jail-house", "guard-post", "town-hall", "street-lamp")) {
                  assertEquals(!shortfall, ConstructionService.shouldStartClearedBlueprint(bp, residents, settled, pending), bp + " " + residents + "/" + settled + "+" + pending);
               }

               for (String bp : HOMES) {
                  assertTrue(ConstructionService.shouldStartClearedBlueprint(bp, residents, settled, pending));
               }
            }
         }
      }
   }

   @Test
   void expansionGateAndHousingCandidatesAgree() {
      for (int residents = 0; residents <= 20; residents++) {
         for (int settled = 0; settled <= 20; settled++) {
            for (int pending = 0; pending <= 3; pending++) {
               boolean gate = ExpansionService.housingGateOpen(residents, settled, pending);
               assertEquals(gate, ConstructionService.housingShortfall(residents, settled, pending));
               List<String> picks = ExpansionService.housingPriorityCandidates(residents, settled, pending, 3, 2);
               assertEquals(gate, !picks.isEmpty(), residents + "/" + settled + "+" + pending);
               for (String bp : picks) {
                  assertTrue(HOMES.contains(bp), "non-home candidate " + bp);
               }
            }
         }
      }
   }

   @Test
   void residentialBlueprintListCoversEveryHomeKey() {
      for (String bp : HOMES) {
         assertTrue(ConstructionService.isResidentialBlueprint(bp), bp);
      }

      for (String bp : List.of("market-stall", "farm-plot", "jail-house", "town-square", "notice-kiosk", "repair", "road-segment")) {
         assertFalse(ConstructionService.isResidentialBlueprint(bp), bp);
      }
   }
}
