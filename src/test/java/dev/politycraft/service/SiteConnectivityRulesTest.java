package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SiteConnectivityRulesTest {
   @Test
   void pathMustReachGoalWithinOneBlock() {
      assertTrue(TownPlanner.pathReachesGoal(10, 10, 10, 10));
      assertTrue(TownPlanner.pathReachesGoal(11, 10, 10, 10));
      assertFalse(TownPlanner.pathReachesGoal(12, 10, 10, 10));
      assertFalse(TownPlanner.pathReachesGoal(13, 10, 10, 10));
   }

   @Test
   void pendingQueueKeepsEveryBuildingAndRetriesAllEachPass() {
      List<int[]> remembered = new ArrayList<>();
      for (int i = 0; i < 40; i++) {
         remembered.add(new int[]{i * 10, 0, 1, 0});
      }

      List<int[]> merged = PendingPathQueue.merge(remembered, List.of(new int[]{5, 5, 2, 0}, new int[]{10, 0, 1, 0}));
      assertEquals(41, merged.size());

      int[] attempts = new int[1];
      List<int[]> survivors = PendingPathQueue.retryAll(
         merged,
         entry -> entry[0] != 999,
         entry -> {
            attempts[0]++;
            return entry[0] == 10;
         }
      );
      assertEquals(41, attempts[0]);
      assertEquals(40, survivors.size());
      for (int[] survivor : survivors) {
         assertEquals(1, survivor[3]);
         assertTrue(survivor[0] != 10);
      }
   }

   @Test
   void pendingQueueSurvivesRestartByReDerivation() {
      List<int[]> beforeRestart = PendingPathQueue.merge(List.of(new int[]{20, 20, 0, 3}), List.of(new int[]{20, 20, 0, 0}, new int[]{40, 40, 1, 0}));
      assertEquals(2, beforeRestart.size());
      List<int[]> afterRestart = PendingPathQueue.merge(List.of(), List.of(new int[]{40, 40, 1, 0}));
      assertEquals(1, afterRestart.size());
      assertEquals(40, afterRestart.get(0)[0]);
      assertEquals(1, afterRestart.get(0)[2]);
      List<int[]> merged = PendingPathQueue.merge(beforeRestart, List.of(new int[]{40, 40, 1, 0}));
      assertEquals(2, merged.size());
   }

   @Test
   void chainRingSurroundsTheFootprintAtPaddingOne() {
      int[][] ring = TownPlanner.ringCells(0, 0, 2, 2, 1);
      assertEquals(16, ring.length);
      for (int[] cell : ring) {
         assertTrue(cell[0] < 0 || cell[0] > 2 || cell[1] < 0 || cell[1] > 2);
         assertTrue(cell[0] >= -1 && cell[0] <= 3 && cell[1] >= -1 && cell[1] <= 3);
      }
   }

   @Test
   void contiguousPathFromFrontToTargetConnects() {
      List<int[]> path = List.of(new int[]{5, 2}, new int[]{6, 2}, new int[]{7, 2}, new int[]{8, 2});
      boolean[] laid = new boolean[]{true, true, true, true};
      assertTrue(PathConnectivity.connects(path, laid, 5, 2, 9, 2));
      assertFalse(PathConnectivity.connects(path, new boolean[]{true, false, true, true}, 5, 2, 9, 2));
      assertFalse(PathConnectivity.connects(path, laid, 5, 2, 12, 2));
   }

   @Test
   void pathCellsWithAGapAreNotContiguous() {
      assertTrue(TownPlanner.pathCellsAreContiguous(List.of(new int[]{0, 0}, new int[]{1, 0}, new int[]{2, 0})));
      assertFalse(TownPlanner.pathCellsAreContiguous(List.of(new int[]{0, 0}, new int[]{1, 0}, new int[]{8, 0})));
      assertFalse(TownPlanner.pathCellsAreContiguous(List.of(new int[]{0, 0}, new int[]{1, 1})));
      assertFalse(TownPlanner.pathCellsAreContiguous(List.of()));
      assertFalse(TownPlanner.pathCellsAreContiguous(null));
   }

   @Test
   void roadSegmentNeedsARoadNeighbour() {
      assertFalse(TownPlanner.roadSegmentTouchesRoad(10, 10, 10, 10));
      assertTrue(TownPlanner.roadSegmentTouchesRoad(10, 10, 12, 10));
      assertTrue(TownPlanner.roadSegmentTouchesRoad(10, 10, 10, 8));
      assertFalse(TownPlanner.roadSegmentTouchesRoad(10, 10, 13, 10));
      assertFalse(TownPlanner.roadSegmentTouchesRoad(10, 10, 12, 13));
   }

   @Test
   void frontCellIsOneBlockOutsideTheFrontEdge() {
      assertEquals(5, TownPlanner.footprintEdgeOutside(0, 0, 4, 4, 2, 2, 1, 0)[0]);
      assertEquals(2, TownPlanner.footprintEdgeOutside(0, 0, 4, 4, 2, 2, 1, 0)[1]);
      assertEquals(-1, TownPlanner.footprintEdgeOutside(0, 0, 4, 4, 2, 2, -1, 0)[0]);
      assertEquals(5, TownPlanner.footprintEdgeOutside(0, 0, 4, 4, 2, 2, 0, 1)[1]);
      assertEquals(-1, TownPlanner.footprintEdgeOutside(0, 0, 4, 4, 2, 2, 0, -1)[1]);
      int[] clamped = TownPlanner.footprintEdgeOutside(0, 0, 4, 4, 2, 2, 1, 0);
      assertTrue(clamped[1] >= -1 && clamped[1] <= 5);
   }

   @Test
   void targetEdgeIsTheNearestCellJustOutsideTheFootprint() {
      int[] east = TownPlanner.footprintNearEdge(0, 0, 4, 4, 10, 2);
      assertEquals(5, east[0]);
      assertEquals(2, east[1]);
      int[] corner = TownPlanner.footprintNearEdge(0, 0, 4, 4, -6, -3);
      assertEquals(-1, corner[0]);
      assertEquals(-1, corner[1]);
      int[] south = TownPlanner.footprintNearEdge(0, 0, 4, 4, 2, 10);
      assertEquals(2, south[0]);
      assertEquals(5, south[1]);
      int[] inside = TownPlanner.footprintNearEdge(0, 0, 4, 4, 2, 2);
      assertTrue(inside[0] < 0 || inside[0] > 4 || inside[1] < 0 || inside[1] > 4);
   }
}
