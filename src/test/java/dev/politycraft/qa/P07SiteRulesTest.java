package dev.politycraft.qa;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.BuildFootprint;
import dev.politycraft.service.PerimeterWallSites;
import dev.politycraft.service.TownPlanner;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class P07SiteRulesTest {
   private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-0000000000A7");
   private static final int[][] EDGES = new int[][]{{0, 0, 32, 0}, {0, 32, 32, 32}, {0, 1, 0, 31}, {32, 1, 32, 31}};
   private static final int[][] CORNERS = new int[][]{{0, 0}, {32, 0}, {32, 32}, {0, 32}};

   private static BuildFootprint fp(long id, String blueprint, int minX, int minZ, int maxX, int maxZ) {
      return new BuildFootprint(id, 1L, WORLD, blueprint, minX, minZ, maxX, maxZ, 64, true);
   }

   private static List<String> homes() {
      return List.of("house", "cottage", "longhouse", "manor", "townhouse", "market-stall", "farm-plot", "granary", "well-fountain");
   }

   @Test
   void noWallMeansNoGatehouseSite() {
      List<BuildFootprint> village = homes().stream().map(bp -> fp(1L, bp, 0, 0, 32, 0)).toList();
      assertFalse(PerimeterWallSites.hasGateSlot(village, EDGES));
      assertFalse(PerimeterWallSites.hasWallCorner(village, CORNERS));
   }

   @Test
   void gatehouseSiteNeedsABuiltWallOnThatEdge() {
      List<BuildFootprint> partial = List.of(fp(1L, "house", 0, 0, 32, 0), fp(2L, "stone-wall", 0, 32, 32, 32));
      assertFalse(PerimeterWallSites.hasGateSlot(partial, new int[][]{{0, 0, 32, 0}}));
      assertTrue(PerimeterWallSites.hasGateSlot(partial, EDGES));
      assertFalse(PerimeterWallSites.hasGateSlot(List.of(fp(3L, "watchtower", 0, 0, 32, 0)), EDGES));
   }

   @Test
   void flatWorldIsNeverAMountainStair() {
      int[] flat = new int[25];
      Arrays.fill(flat, 64);
      assertFalse(TownPlanner.isMountainProfile(flat, new int[]{64, 64}));
      int[] twoHigh = new int[25];
      Arrays.fill(twoHigh, 64);
      twoHigh[10] = 65;
      twoHigh[11] = 66;
      assertFalse(TownPlanner.isMountainProfile(twoHigh, new int[]{64, 64}));
   }

   @Test
   void realClimbIsAMountainStair() {
      int[] climb = new int[]{62, 62, 63, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72};
      assertTrue(TownPlanner.isMountainProfile(climb, new int[]{72, 71}));
   }
}
