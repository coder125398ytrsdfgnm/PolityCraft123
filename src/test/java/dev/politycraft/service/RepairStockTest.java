package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Set;
import org.junit.jupiter.api.Test;

class RepairStockTest {
   private static final String[] STONE_REPAIRS = {
      "STONE", "STONE_BRICKS", "COBBLESTONE", "SANDSTONE", "DEEPSLATE_TILES"
   };
   private static final String[] IRON_REPAIRS = { "IRON_BARS", "IRON_BLOCK" };
   private static final String[] WOOD_REPAIRS = {
      "OAK_LOG", "OAK_PLANKS", "OAK_FENCE", "OAK_FENCE_GATE", "OAK_SLAB",
      "BARREL", "CHEST", "WHITE_BANNER", "GLASS", "GLASS_PANE", "WHITE_WOOL"
   };

   @Test
   void everyRepairableMaterialMapsToARealResource() {
      for (String name : STONE_REPAIRS) {
         assertEquals("stone", ConstructionService.repairResourceName(name), name);
      }

      for (String name : IRON_REPAIRS) {
         assertEquals("iron", ConstructionService.repairResourceName(name), name);
      }

      for (String name : WOOD_REPAIRS) {
         assertEquals("wood", ConstructionService.repairResourceName(name), name);
      }
   }

   @Test
   void noBuildingMaterialRepairsForFree() {
      Set<String> blocks = Set.of(
         "STONE", "STONE_BRICKS", "COBBLESTONE", "COBBLESTONE_STAIRS", "MOSSY_STONE_BRICKS", "SANDSTONE", "DEEPSLATE_TILES",
         "DEEPSLATE_BRICKS", "BRICK", "MUD_BRICKS", "IRON_BARS", "IRON_BLOCK", "IRON_TRAPDOOR", "IRON_DOOR",
         "OAK_LOG", "SPRUCE_LOG", "OAK_PLANKS", "SPRUCE_PLANKS", "OAK_FENCE", "OAK_FENCE_GATE", "OAK_SLAB", "OAK_STAIRS",
         "OAK_DOOR", "OAK_TRAPDOOR", "BARREL", "CHEST", "OAK_SIGN", "WHITE_BANNER", "GLASS", "GLASS_PANE", "WHITE_WOOL",
         "TORCH", "LANTERN", "WHITE_BED", "SHORT_GRASS", "DIRT_PATH", "GRAVEL"
      );
      for (String name : blocks) {
         String resource = ConstructionService.repairResourceName(name);
         assertEquals(true, Set.of("wood", "stone", "iron").contains(resource), name + " -> " + resource);
         assertFalse(resource.isEmpty(), name);
      }
   }
}
