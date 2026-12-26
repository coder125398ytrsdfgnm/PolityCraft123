package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TownPlannerMountainTest {
   private static int[] axis(int... heights) {
      return heights;
   }

   private static int[] flank(int a, int b) {
      return new int[]{a, b};
   }

   @Test
   void superflatIsNotAMountain() {
      int[] axis = new int[25];
      java.util.Arrays.fill(axis, 64);
      assertFalse(TownPlanner.isMountainProfile(axis, flank(64, 64)));
   }

   @Test
   void fourBlockBumpIsNotAMountain() {
      int[] axis = axis(63, 63, 63, 64, 65, 66, 67, 68, 68, 67, 66, 65, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64);
      assertFalse(TownPlanner.isMountainProfile(axis, flank(68, 68)));
   }

   @Test
   void gentleHillIsNotAMountain() {
      int[] axis = axis(60, 60, 60, 60, 61, 61, 61, 62, 62, 62, 62, 63, 63, 63, 63, 63, 64, 64, 64, 64, 64, 64, 64, 64, 64);
      assertFalse(TownPlanner.isMountainProfile(axis, flank(64, 64)));
   }

   @Test
   void realMountainClimbIsAccepted() {
      int[] axis = axis(62, 62, 63, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72);
      assertTrue(TownPlanner.isMountainProfile(axis, flank(72, 71)));
   }

   @Test
   void descendingMountainIsAccepted() {
      int[] axis = axis(72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 71, 70, 69, 68, 67, 66, 65, 64, 63, 63, 62, 62);
      assertTrue(TownPlanner.isMountainProfile(axis, flank(72, 72)));
   }

   @Test
   void narrowRidgeFailsFlankTest() {
      int[] axis = axis(62, 62, 63, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72, 72);
      assertFalse(TownPlanner.isMountainProfile(axis, flank(64, 72)));
   }

   @Test
   void riseBrokenByDeepDipIsRejected() {
      int[] axis = axis(62, 62, 63, 64, 65, 66, 67, 70, 66, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64);
      assertFalse(TownPlanner.isMountainProfile(axis, flank(64, 64)));
   }

   @Test
   void shortProfileIsRejected() {
      assertFalse(TownPlanner.isMountainProfile(new int[]{60, 70}, flank(70, 70)));
   }
}
