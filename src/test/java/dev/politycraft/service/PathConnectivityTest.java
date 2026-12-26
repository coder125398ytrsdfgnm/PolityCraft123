package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PathConnectivityTest {
   private static int[] c(int x, int z) {
      return new int[]{x, z};
   }

   @Test
   void straightAndBentChainsAreContinuous() {
      assertTrue(PathConnectivity.isContinuous(List.of(c(0, 0), c(1, 0), c(2, 0), c(2, 1))));
      assertFalse(PathConnectivity.isContinuous(List.of()));
      assertFalse(PathConnectivity.isContinuous(List.of(c(0, 0), c(2, 0))));
      assertFalse(PathConnectivity.isContinuous(List.of(c(0, 0), c(1, 1))));
      assertFalse(PathConnectivity.isContinuous(List.of(c(0, 0), c(0, 0))));
   }

   @Test
   void connectorNeedsContinuousLaidChainFromDoorToNetwork() {
      List<int[]> cells = List.of(c(10, 0), c(9, 0), c(8, 0), c(7, 0));
      boolean[] all = new boolean[]{true, true, true, true};
      assertTrue(PathConnectivity.connects(cells, all, 10, 0, 6, 0));
      assertTrue(PathConnectivity.connects(cells, all, 10, 0, 5, 0));
      assertFalse(PathConnectivity.connects(cells, all, 10, 0, 4, 0));
      assertFalse(PathConnectivity.connects(cells, all, 11, 0, 6, 0));
   }

   @Test
   void shortStubOrGapIsNotAConnection() {
      List<int[]> stub = List.of(c(10, 0), c(9, 0), c(8, 0));
      boolean[] laid = new boolean[]{true, true, true};
      assertFalse(PathConnectivity.connects(stub, laid, 10, 0, 5, 0));
      List<int[]> gapped = List.of(c(10, 0), c(9, 0), c(8, 0), c(7, 0));
      assertFalse(PathConnectivity.connects(gapped, new boolean[]{true, true, false, true}, 10, 0, 6, 0));
      assertEquals(2, PathConnectivity.firstUnlaid(gapped, new boolean[]{true, true, false, true}));
      assertEquals(-1, PathConnectivity.firstUnlaid(stub, laid));
   }

   @Test
   void laidPrefixStopsAtFirstSkippedCellOrBreak() {
      List<int[]> cells = List.of(c(0, 0), c(1, 0), c(2, 0), c(3, 0));
      assertEquals(2, PathConnectivity.laidPrefix(cells, new boolean[]{true, true, false, true}).size());
      assertEquals(1, PathConnectivity.laidPrefix(List.of(c(0, 0), c(2, 0), c(3, 0)), new boolean[]{true, true, true}).size());
      assertEquals(0, PathConnectivity.laidPrefix(cells, new boolean[]{false, true, true, true}).size());
   }

   @Test
   void bfsChainReachesGoalOnlyThroughChainCells() {
      List<int[]> bent = List.of(c(0, 0), c(1, 0), c(1, 1), c(1, 2));
      assertTrue(PathConnectivity.chainReaches(bent, 0, 0, 1, 3, 1));
      assertFalse(PathConnectivity.chainReaches(bent, 0, 0, 3, 0, 0));
      List<int[]> split = List.of(c(0, 0), c(1, 0), c(3, 0), c(4, 0));
      assertFalse(PathConnectivity.chainReaches(split, 0, 0, 4, 0, 0));
      assertTrue(PathConnectivity.chainReaches(split, 3, 0, 4, 0, 0));
      assertFalse(PathConnectivity.chainReaches(List.of(c(0, 0), c(1, 0)), 5, 5, 1, 0, 0));
   }

   @Test
   void connectsUsesBfsFromDoorStartNotJustEndpoints() {
      List<int[]> bent = List.of(c(10, 0), c(9, 0), c(9, 1), c(9, 2));
      boolean[] laid = new boolean[]{true, true, true, true};
      assertTrue(PathConnectivity.connects(bent, laid, 10, 0, 9, 3));
      assertFalse(PathConnectivity.connects(bent, laid, 10, 0, 6, 0));
   }

   @Test
   void chainExemptSkipsHubsSpansAndWalls() {
      assertTrue(PathConnectivity.chainExempt("town-square"));
      assertTrue(PathConnectivity.chainExempt("gatehouse"));
      assertTrue(PathConnectivity.chainExempt("mountain-stair"));
      assertTrue(PathConnectivity.chainExempt("road-segment"));
      assertTrue(PathConnectivity.chainExempt("palisade"));
      assertFalse(PathConnectivity.chainExempt("house"));
      assertFalse(PathConnectivity.chainExempt("market-stall"));
      assertFalse(PathConnectivity.chainExempt("chapel"));
   }

   @Test
   void touchRadiusIsManhattanTwo() {
      assertTrue(PathConnectivity.touches(0, 0, 2, 0, PathConnectivity.TOUCH_RADIUS));
      assertTrue(PathConnectivity.touches(0, 0, 1, 1, PathConnectivity.TOUCH_RADIUS));
      assertFalse(PathConnectivity.touches(0, 0, 2, 1, PathConnectivity.TOUCH_RADIUS));
   }
}
