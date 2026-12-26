package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.SettlementState;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ZeroStockJobGateTest {
   private static final Path MAIN_JAVA = Path.of("src", "main", "java");
   private static final Pattern SPEC_KEY = Pattern.compile(
      "Map\\.entry\\(\\s*\"([a-z0-9\\-]+)\",\\s*new BlueprintPlanner\\.BlueprintSpec\\("
   );

   private static String readMain(String fileName) throws Exception {
      try (Stream<Path> walk = Files.walk(MAIN_JAVA)) {
         Path found = walk.filter(p -> p.getFileName().toString().equals(fileName)).findFirst().orElse(null);
         assertNotNull(found, fileName + " not found under " + MAIN_JAVA);
         return Files.readString(found);
      }
   }

   private static Set<String> blueprintKeys() throws Exception {
      Set<String> keys = new LinkedHashSet<>();
      Matcher matcher = SPEC_KEY.matcher(readMain("BlueprintPlanner.java"));
      while (matcher.find()) {
         keys.add(matcher.group(1));
      }

      assertTrue(keys.size() >= 60, "expected the full blueprint registry, got " + keys.size());
      return keys;
   }

   private static boolean candidateAffordable(SettlementState state, String blueprint) throws Exception {
      Method method = ExpansionService.class.getDeclaredMethod("canAfford", SettlementState.class, String.class);
      method.setAccessible(true);
      return (boolean) method.invoke(null, state, blueprint);
   }

   @Test
   void zeroStockPolityCannotStartAnyBlueprintCandidate() throws Exception {
      SettlementState empty = SettlementState.initial(11L, 0L, 3_600_000L);
      for (String key : blueprintKeys()) {
         assertFalse(candidateAffordable(empty, key), key + " must not pass the ExpansionService candidate gate with zero stock");
      }
   }

   @Test
   void stockedPolityPassesTheCandidateGateForEveryBlueprint() throws Exception {
      SettlementState stocked = SettlementState.initial(12L, 0L, 3_600_000L)
         .changeResource("wood", 1000)
         .changeResource("stone", 1000)
         .changeResource("food", 1000)
         .changeResource("iron", 1000);
      for (String key : blueprintKeys()) {
         assertTrue(candidateAffordable(stocked, key), key + " must pass once stock is real");
      }
   }

   @Test
   void everyBlueprintNeedsItsDominantMaterialAsASiteCrate() throws Exception {
      for (String key : blueprintKeys()) {
         String resource = ConstructionService.crateResource(key);
         assertNotNull(resource, key + " has no crate resource");
         assertTrue(resource.equals("wood") || resource.equals("stone"), key + " crate " + resource);
         int wood = BlueprintPlanner.cost(key).getOrDefault("wood", 0);
         int stone = BlueprintPlanner.cost(key).getOrDefault("stone", 0);
         assertEquals(stone >= wood ? "stone" : "wood", resource, key + " crate must be the dominant material");
      }

      assertNull(ConstructionService.crateResource("not-a-blueprint"));
   }

   @Test
   void candidateSelectionChecksAffordabilityBeforePlacing() throws Exception {
      String expansion = readMain("ExpansionService.java");
      int guard = expansion.indexOf("if (!canAfford(state, blueprint))");
      int place = expansion.indexOf("if (this.tryPlaceBlueprint(polity, world, blueprint, builtCount))");
      assertTrue(guard > 0, "canAfford guard missing in ExpansionService candidate loop");
      assertTrue(place > guard, "tryPlaceBlueprint must be gated by canAfford");
   }

   @Test
   void constructionJobSpendsItsCostBeforeTheJobIsCreated() throws Exception {
      String construction = readMain("ConstructionService.java");
      int spend = construction.indexOf("if (!this.settlements.spend(polity, cost))");
      int create = construction.indexOf("BuildJob job = null;", spend);
      assertTrue(spend > 0, "blueprint cost spend call missing in ConstructionService");
      assertTrue(create > spend, "cost must be spent before the build job exists");
   }
}
