package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class RoadSourceRulesTest {
   private static String source(String fileName) throws Exception {
      Path found = Files.walk(Path.of("src", "main", "java"))
         .filter(p -> p.getFileName().toString().equals(fileName))
         .findFirst()
         .orElseThrow(() -> new AssertionError(fileName + " not found"));
      return Files.readString(found);
   }

   private static String methodBody(String text, String signatureStart) {
      int start = text.indexOf(signatureStart);
      assertTrue(start >= 0, signatureStart + " missing");
      int depth = 0;
      int open = text.indexOf('{', start);
      for (int i = open; i < text.length(); i++) {
         char c = text.charAt(i);
         if (c == '{') {
            depth++;
         } else if (c == '}') {
            depth--;
            if (depth == 0) {
               return text.substring(open, i + 1);
            }
         }
      }

      throw new AssertionError("unbalanced " + signatureStart);
   }

   @Test
   void adaptivePathsAreDirtOnlyInEveryBranch() throws Exception {
      String body = methodBody(source("ExpansionService.java"), "Material biomePathMaterial(");
      assertTrue(body.contains("roadStandard().dirtSurface()") || body.contains("RoadStandard.dirtSurface()"), body);
      assertFalse(body.contains("COBBLESTONE"), body);
      assertFalse(body.contains("GRAVEL"), body);
      assertFalse(body.contains("SMOOTH_SANDSTONE"), body);
      assertFalse(body.contains("PACKED_MUD"), body);
   }

   @Test
   void adaptivePathStepLimitIsOneBlock() throws Exception {
      String body = methodBody(source("ExpansionService.java"), "private List<int[]> findAdaptiveRoadPath(");
      assertTrue(body.contains("dy <= RoadStandard.MAX_STEP_RISE"), body);
      assertFalse(body.contains("dy <= 2"), body);
      assertFalse(body.contains("nearEnds"), body);
   }

   @Test
   void tradeRoadsLayDirtOnly() throws Exception {
      String body = methodBody(source("TradeRoadService.java"), "private boolean layTerrainRoadSlice(");
      assertTrue(body.contains("RoadStandard.dirtSurface()"), body);
      assertFalse(body.contains("COBBLESTONE"), body);
      assertFalse(body.contains("COBBLESTONE_SLAB"), body);
   }

   @Test
   void blueprintRoadsLayDirtSurfaceOnly() throws Exception {
      String road = methodBody(source("BlueprintPlanner.java"), "private static void buildStreetsRoadSegment(");
      String paved = methodBody(source("BlueprintPlanner.java"), "private static void buildStreetsPavedRoad(");
      assertTrue(road.contains("Material.DIRT_PATH"), road);
      assertFalse(road.contains("p.stone"), road);
      assertFalse(road.contains("stoneBrick"), road);
      assertTrue(paved.contains("Material.DIRT_PATH"), paved);
      assertFalse(paved.contains("p.stone"), paved);
      assertFalse(paved.contains("polishedStone"), paved);
   }

   @Test
   void constructionRegistersRoadDirtForModernization() throws Exception {
      String body = methodBody(source("ConstructionService.java"), "private void place(Block block, BlockTask task, Polity polity) {");
      assertTrue(body.contains("StructureKind.ROAD") && body.contains("RoadStandard.isDirtRoad(mat)") && body.contains("roadModernization.register("), body);
   }

   @Test
   void onlyModernizationServiceWritesStoneRoadSurface() throws Exception {
      String service = source("RoadModernizationService.java");
      assertTrue(service.contains("setType(RoadStandard.stoneSurface()"), "modernization writer");
      String trade = methodBody(source("TradeRoadService.java"), "private boolean layTerrainRoadSlice(");
      assertFalse(trade.contains("STONE_BRICKS"), trade);
      assertFalse(trade.contains("OAK_PLANKS"), trade);
      assertFalse(trade.contains("OAK_FENCE"), trade);
   }
}
