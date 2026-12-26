package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.BlockTask;
import dev.politycraft.model.Government;
import dev.politycraft.model.SettlementTier;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;

class ContentRulesTest {
   @Test
   void everyGovernmentHasADistinctLeaderTitlePerTier() {
      for (Government government : Government.values()) {
         Set<String> titles = new HashSet<>();
         for (SettlementTier tier : SettlementTier.values()) {
            String title = tier.leaderTitle(government);
            assertFalse(title == null || title.isBlank(), government + "/" + tier + " blank title");
            assertTrue(titles.add(title), government + " repeats title " + title);
         }

         assertEquals(SettlementTier.values().length, titles.size(), government.name());
      }
   }

   @Test
   void leaderTitleIsStableForKnownPairs() {
      assertEquals("Tribe Leader", SettlementTier.SETTLEMENT.leaderTitle(Government.COUNCIL));
      assertEquals("King", SettlementTier.KINGDOM.leaderTitle(Government.COUNCIL));
      assertEquals("High Monarch", SettlementTier.KINGDOM.leaderTitle(Government.MONARCHY));
      assertEquals("First Citizen", SettlementTier.KINGDOM.leaderTitle(Government.REPUBLIC));
      assertEquals("High Pontiff", SettlementTier.KINGDOM.leaderTitle(Government.THEOCRACY));
   }

   @Test
   void computePlanBoundsUsesNonAirTasksAndFallsBackWhenAllAir() {
      List<BlockTask> plan = List.of(
         new BlockTask(10, 64, -4, Material.STONE),
         new BlockTask(14, 66, 2, Material.AIR),
         new BlockTask(-3, 64, 8, Material.OAK_PLANKS),
         new BlockTask(12, 65, 1, Material.GLASS)
      );
      assertArrayEquals(new int[]{-3, -4, 12, 8}, BlueprintPlanner.computePlanBounds(plan, 0, 0, new int[]{2, 2}));
      assertArrayEquals(
         new int[]{-2, -3, 2, 3},
         BlueprintPlanner.computePlanBounds(List.of(new BlockTask(0, 64, 0, Material.AIR)), 0, 0, new int[]{2, 3})
      );
      assertArrayEquals(new int[]{4, 5, 6, 7}, BlueprintPlanner.computePlanBounds(List.of(), 5, 6, new int[]{1, 1}));
   }

   @Test
   void rotateBlockDataFacingFollowsTheRotationTable() {
      assertEquals("facing=north", BlueprintPlanner.rotateBlockDataFacing("facing=south", BlockFace.NORTH));
      assertEquals("facing=south", BlueprintPlanner.rotateBlockDataFacing("facing=north", BlockFace.NORTH));
      assertEquals("facing=west", BlueprintPlanner.rotateBlockDataFacing("facing=north", BlockFace.EAST));
      assertEquals("facing=east", BlueprintPlanner.rotateBlockDataFacing("facing=south", BlockFace.EAST));
      assertEquals("facing=south", BlueprintPlanner.rotateBlockDataFacing("facing=west", BlockFace.EAST));
      assertEquals("facing=west", BlueprintPlanner.rotateBlockDataFacing("facing=south", BlockFace.WEST));
      assertEquals("facing=up", BlueprintPlanner.rotateBlockDataFacing("facing=up", BlockFace.EAST));
   }

   @Test
   void rotateBlockDataFacingPreservesOtherPropertiesAndOrder() {
      assertEquals("half=top,facing=west,open=true", BlueprintPlanner.rotateBlockDataFacing("half=top,facing=east,open=true", BlockFace.NORTH));
      assertEquals("waterlogged=false,facing=north", BlueprintPlanner.rotateBlockDataFacing("waterlogged=false,facing=east", BlockFace.EAST));
   }

   @Test
   void rotateBlockDataFacingPassesThroughNullAndFacinglessData() {
      assertNull(BlueprintPlanner.rotateBlockDataFacing(null, BlockFace.EAST));
      assertEquals("half=bottom", BlueprintPlanner.rotateBlockDataFacing("half=bottom", BlockFace.WEST));
      assertEquals("", BlueprintPlanner.rotateBlockDataFacing("", BlockFace.NORTH));
   }

   @Test
   void rotateBlockDataFacingIsCyclic() {
      for (String data : List.of("facing=north", "half=top,facing=south", "facing=east", "facing=west")) {
         assertEquals(data, BlueprintPlanner.rotateBlockDataFacing(BlueprintPlanner.rotateBlockDataFacing(data, BlockFace.EAST), BlockFace.WEST));
         assertEquals(data, BlueprintPlanner.rotateBlockDataFacing(BlueprintPlanner.rotateBlockDataFacing(data, BlockFace.NORTH), BlockFace.NORTH));

         String four = data;
         for (int i = 0; i < 4; i++) {
            four = BlueprintPlanner.rotateBlockDataFacing(four, BlockFace.EAST);
         }

         assertEquals(data, four);
      }
   }
}
