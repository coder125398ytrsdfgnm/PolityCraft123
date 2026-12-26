package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.politycraft.model.BlockTask;
import dev.politycraft.model.Government;
import dev.politycraft.model.SettlementTier;
import dev.politycraft.model.StructureKind;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;

class PlannerPureHelpersTest {
   @Test
   void rotateBlockDataFacingRotatesFacingToken() {
      assertEquals("facing=north,part=head", BlueprintPlanner.rotateBlockDataFacing("facing=south,part=head", BlockFace.NORTH));
      assertEquals("facing=east", BlueprintPlanner.rotateBlockDataFacing("facing=south", BlockFace.EAST));
      assertEquals("facing=east", BlueprintPlanner.rotateBlockDataFacing("facing=north", BlockFace.WEST));
      assertEquals("facing=south", BlueprintPlanner.rotateBlockDataFacing("facing=south", BlockFace.SOUTH));
      assertEquals("part=head", BlueprintPlanner.rotateBlockDataFacing("part=head", BlockFace.NORTH));
      assertNull(BlueprintPlanner.rotateBlockDataFacing(null, BlockFace.NORTH));
   }

   @Test
   void computePlanBoundsUsesSolidTaskExtents() {
      List<BlockTask> plan = List.of(
         new BlockTask(10, 64, 20, Material.OAK_PLANKS, null, StructureKind.BUILDING),
         new BlockTask(14, 64, 18, Material.OAK_PLANKS, null, StructureKind.BUILDING),
         new BlockTask(99, 64, 99, Material.AIR, null, StructureKind.BUILDING)
      );

      assertArrayEquals(new int[]{10, 18, 14, 20}, BlueprintPlanner.computePlanBounds(plan, 0, 0, new int[]{3, 3}));
   }

   @Test
   void computePlanBoundsFallsBackToHalfExtentsWhenNoSolidTasks() {
      List<BlockTask> airOnly = List.of(new BlockTask(0, 64, 0, Material.AIR, null, StructureKind.BUILDING));

      assertArrayEquals(new int[]{97, 97, 103, 103}, BlueprintPlanner.computePlanBounds(airOnly, 100, 100, new int[]{3, 3}));
      assertArrayEquals(new int[]{97, 97, 103, 103}, BlueprintPlanner.computePlanBounds(List.of(), 100, 100, new int[]{3, 3}));
   }

   @Test
   void leaderTitleMatchesTierAndGovernment() {
      assertEquals("Reeve", SettlementTier.VILLAGE.leaderTitle(Government.COUNCIL));
      assertEquals("High Marshal", SettlementTier.CITY.leaderTitle(Government.WARLORD));
      assertEquals("High Pontiff", SettlementTier.KINGDOM.leaderTitle(Government.THEOCRACY));
      assertEquals("Burgomaster", SettlementTier.TOWN.leaderTitle(Government.MERCHANT_GUILD));
   }
}
