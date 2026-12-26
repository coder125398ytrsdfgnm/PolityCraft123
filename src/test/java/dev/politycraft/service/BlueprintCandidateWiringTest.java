package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class BlueprintCandidateWiringTest {
   private static final Path MAIN_JAVA = Path.of("src", "main", "java");
   private static final Pattern SPEC_KEY = Pattern.compile(
      "Map\\.entry\\(\\s*\"([a-z0-9\\-]+)\",\\s*new BlueprintPlanner\\.BlueprintSpec\\("
   );
   private static final Set<String> NON_CANDIDATE_WIRED = Set.of("border-post", "road-segment");
   private static final Set<String> DOCUMENTED_ORPHANS = Set.of();
   private static final Set<String> DOCUMENTED_DORMANT = Set.of("fisher-hut");

   private static String readSource(String fileName) throws Exception {
      try (Stream<Path> walk = Files.walk(MAIN_JAVA)) {
         Path found = walk.filter(p -> p.getFileName().toString().equals(fileName)).findFirst().orElse(null);
         assertTrue(found != null, fileName + " not found under " + MAIN_JAVA);
         return Files.readString(found);
      }
   }

   private static Set<String> specKeys(String plannerSource) {
      Set<String> keys = new LinkedHashSet<>();
      Matcher m = SPEC_KEY.matcher(plannerSource);
      while (m.find()) {
         keys.add(m.group(1));
      }

      return keys;
   }

   private static String demandCandidatesBody(String expansionSource) {
      int start = expansionSource.indexOf("private List<String> buildDemandCandidates");
      assertTrue(start >= 0, "buildDemandCandidates not found in ExpansionService.java");
      int end = expansionSource.indexOf("private static int maxCountForBlueprint", start);
      assertTrue(end > start, "buildDemandCandidates end marker not found in ExpansionService.java");
      return expansionSource.substring(start, end);
   }

   private static String residentialTypes(String expansionSource) {
      int start = expansionSource.indexOf("RESIDENTIAL_TYPES = new String[]");
      assertTrue(start >= 0, "RESIDENTIAL_TYPES not found in ExpansionService.java");
      int end = expansionSource.indexOf("};", start);
      assertTrue(end > start, "RESIDENTIAL_TYPES end marker not found in ExpansionService.java");
      return expansionSource.substring(start, end);
   }

   @Test
   void everySpecKeyIsCandidateWiredOrOnTheDocumentedOrphanList() throws Exception {
      Set<String> keys = specKeys(readSource("BlueprintPlanner.java"));
      assertTrue(keys.size() >= 65, "expected the full blueprint catalogue, found " + keys.size());
      String demandBody = demandCandidatesBody(readSource("ExpansionService.java"));
      String residential = residentialTypes(readSource("ExpansionService.java"));
      Set<String> unwired = new LinkedHashSet<>();

      for (String key : keys) {
         String quoted = "\"" + key + "\"";
         boolean wired = demandBody.contains(quoted)
            || residential.contains(quoted)
            || NON_CANDIDATE_WIRED.contains(key)
            || DOCUMENTED_ORPHANS.contains(key)
            || DOCUMENTED_DORMANT.contains(key);
         if (!wired) {
            unwired.add(key);
         }
      }

      assertEquals(Set.of(), unwired, "blueprint keys that no placement path ever schedules");
   }

   @Test
   void viewingPlatformIsScheduledUnderMountainReliefAtTierTwo() throws Exception {
      String demandBody = demandCandidatesBody(readSource("ExpansionService.java"));
      int reliefStart = demandBody.indexOf("hasMountainRelief(world, polity)");
      assertTrue(reliefStart >= 0, "hasMountainRelief candidate block not found");
      int reliefEnd = demandBody.indexOf("sky-bridge", reliefStart);
      assertTrue(reliefEnd > reliefStart, "sky-bridge candidate not found in the relief block");
      String reliefBlock = demandBody.substring(reliefStart, reliefEnd);
      assertTrue(
         reliefBlock.contains("tier >= 2 && !this.construction.hasBlueprint(pid, \"viewing-platform\")"),
         "viewing-platform must be scheduled at tier >= 2 inside the hasMountainRelief block"
      );
      assertTrue(reliefBlock.contains("list.add(\"viewing-platform\")"), "viewing-platform must be added to the candidate list");
   }

   @Test
   void viewingPlatformHasAStateEffectInThePolityCycle() throws Exception {
      String simulation = readSource("VillageSimulation.java");
      int tierDecl = simulation.indexOf("buildingTier(polity.id(), \"viewing-platform\")");
      assertTrue(tierDecl >= 0, "viewing-platform tier lookup missing in VillageSimulation");
      int effect = simulation.indexOf("platformTier > 0 && stability < 88", tierDecl);
      assertTrue(effect > tierDecl, "viewing-platform stability effect missing in VillageSimulation");
      assertTrue(simulation.indexOf("stability++;", effect) > effect, "viewing-platform effect must raise stability");
   }

   @Test
   void clockTowerHasAStateEffectInThePolityCycle() throws Exception {
      String simulation = readSource("VillageSimulation.java");
      int tierDecl = simulation.indexOf("buildingTier(polity.id(), \"clock-tower\")");
      assertTrue(tierDecl >= 0, "clock-tower tier lookup missing in VillageSimulation");
      int effect = simulation.indexOf("clockTowerTier > 0 && stability < 88", tierDecl);
      assertTrue(effect > tierDecl, "clock-tower stability effect missing in VillageSimulation");
      assertTrue(simulation.indexOf("stability++;", effect) > effect, "clock-tower effect must raise stability");
   }

   @Test
   void inertKeysAreNotScheduledAsCandidates() throws Exception {
      String demandBody = demandCandidatesBody(readSource("ExpansionService.java"));
      for (String key : DOCUMENTED_DORMANT) {
         assertTrue(!demandBody.contains("\"" + key + "\""), key + " is inert and must not be a demand candidate");
      }
   }

   @Test
   void orphanListStaysEmptyAndDormantListAtFisherHut() {
      assertEquals(Set.of(), DOCUMENTED_ORPHANS);
      assertEquals(Set.of("fisher-hut"), DOCUMENTED_DORMANT);
   }

   @Test
   void townEntranceIsScheduledAtARealGateSlot() throws Exception {
      String demandBody = demandCandidatesBody(readSource("ExpansionService.java"));
      assertTrue(
         demandBody.contains("if (realGateSlot && !this.construction.hasBlueprint(pid, \"town-entrance\"))"),
         "town-entrance must be scheduled at a real gate slot"
      );
      assertTrue(demandBody.contains("list.add(\"town-entrance\")"), "town-entrance must be added to the candidate list");
   }

   @Test
   void masonYardIsScheduledOnlyThroughTheMineGate() throws Exception {
      String demandBody = demandCandidatesBody(readSource("ExpansionService.java"));
      assertTrue(demandBody.contains("wantsMasonYard("), "mason-yard must be gated by wantsMasonYard");
      assertTrue(demandBody.contains("list.add(\"mason-yard\")"), "mason-yard must be added to the candidate list");
   }
}
