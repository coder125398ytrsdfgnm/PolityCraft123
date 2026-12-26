package dev.politycraft.qa;

import dev.politycraft.service.WallAltitude;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class P06WallAltitudeTest {
   @Test
   void flatGroundGivesAFlatWallAtRequestedHeight() {
      int[] ground = new int[]{64, 64, 64, 64, 64, 64, 64};
      for (int top : WallAltitude.profile(ground, 1)) {
         assertEquals(65, top);
      }
      for (int top : WallAltitude.profile(ground, 2)) {
         assertEquals(66, top);
      }
   }

   @Test
   void emptyProfileIsEmpty() {
      assertEquals(0, WallAltitude.profile(new int[0], 1).length);
      assertEquals(0, WallAltitude.profile(null, 1).length);
   }

   @Test
   void wallNeverSinksIntoTheGround() {
      int[][] cases = {
         {64, 70, 58, 64, 64, 59, 64, 66, 64},
         {60, 61, 62, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72},
         {64, 64, 64, 64, 40, 64, 64, 64, 64},
         {64, 64, 64, 64, 64, 92, 64, 64, 64, 64}
      };
      for (int[] ground : cases) {
         int[] top = WallAltitude.profile(ground, 1);
         for (int i = 0; i < ground.length; i++) {
            assertTrue(top[i] >= ground[i] + 1, "column " + i);
         }
      }
   }

   @Test
   void singleSpikeDoesNotLiftTheWholeWall() {
      int[] ground = new int[]{64, 65, 64, 65, 64, 92, 64, 65, 64, 65};
      int[] top = WallAltitude.profile(ground, 1);
      assertEquals(ground[5] + 1, top[5]);
      for (int i = 0; i < ground.length; i++) {
         if (i == 5) {
            continue;
         }
         assertTrue(top[i] <= 65 + WallAltitude.MAX_RISE, "column " + i + " = " + top[i]);
         assertTrue(top[i] - ground[i] <= WallAltitude.MAX_ABOVE_LOCAL - 1, "column " + i + " = " + top[i]);
      }
      assertEquals(65, top[0] <= 66 ? 65 : top[0]);
      assertTrue(top[9] <= 66, "column 9 = " + top[9]);
   }

   @Test
   void trenchIsBoundedAboveAndStaysAboveItsOwnGround() {
      int[] ground = new int[]{64, 64, 64, 64, 40, 64, 64, 64, 64};
      int[] top = WallAltitude.profile(ground, 1);
      assertTrue(top[4] >= ground[4] + 1);
      for (int i = 0; i < ground.length; i++) {
         assertTrue(top[i] >= ground[i] + 1, "column " + i);
         assertTrue(top[i] <= 64 + WallAltitude.MAX_RISE, "column " + i + " = " + top[i]);
      }
      assertEquals(65, top[0]);
      assertEquals(65, top[8]);
   }

   @Test
   void wallStaysWithinTheLocalBandOnGentleTerrain() {
      int[] ground = new int[]{64, 64, 65, 66, 65, 64, 64, 63, 64, 65, 64, 64};
      int[] top = WallAltitude.profile(ground, 1);
      boolean[] breaks = WallAltitude.breaks(ground, 64);
      for (int i = 0; i < ground.length; i++) {
         assertFalse(breaks[i], "column " + i);
         assertTrue(top[i] >= ground[i] + 1);
         assertTrue(top[i] <= ground[i] + WallAltitude.MAX_ABOVE_LOCAL - 1, "column " + i + " = " + top[i]);
         assertTrue(top[i] <= 64 + WallAltitude.MAX_RISE);
      }
   }

   @Test
   void neighbouringColumnsStepByAtMostOneOnGentleTerrain() {
      int[] ground = new int[]{64, 64, 65, 66, 65, 64, 64, 63, 64, 65, 64, 64};
      int[] top = WallAltitude.profile(ground, 1);
      for (int i = 1; i < top.length; i++) {
         assertTrue(Math.abs(top[i] - top[i - 1]) <= 1, "step at " + i + ": " + top[i - 1] + " -> " + top[i]);
      }
   }

   @Test
   void risingSlopeIsFollowedWithoutLiftingTheLowEnd() {
      int[] rising = new int[]{60, 61, 62, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72};
      int[] top = WallAltitude.profile(rising, 1);
      for (int i = 0; i < rising.length; i++) {
         assertTrue(top[i] > rising[i], "column " + i);
      }
      assertTrue(top[0] < 70, "low end must not be lifted to the high end, got " + top[0]);
      assertTrue(top[top.length - 1] - top[0] <= rising[rising.length - 1] - rising[0] + 4);
   }

   @Test
   void breaksMarkTerrainDiscontinuities() {
      boolean[] br = WallAltitude.breaks(new int[]{64, 64, 64, 92, 64}, 64);
      assertTrue(br[3]);
      assertFalse(br[0]);
      assertTrue(br[4]);
      assertFalse(WallAltitude.breaks(new int[]{64, 65, 64}, 64)[1]);

      boolean[] step = WallAltitude.breaks(new int[]{64, 64, 70, 70}, 64);
      assertTrue(step[2]);
      assertTrue(step[1]);
   }

   @Test
   void foundationDepthIsClamped() {
      assertEquals(0, WallAltitude.clampFoundationDepth(-3));
      assertEquals(0, WallAltitude.clampFoundationDepth(0));
      assertEquals(4, WallAltitude.clampFoundationDepth(9));
      assertEquals(2, WallAltitude.clampFoundationDepth(2));
   }

   @Test
   void medianIsTheSortedMiddleValue() {
      assertEquals(64, WallAltitude.median(new int[]{70, 64, 58}));
      assertEquals(64, WallAltitude.median(new int[]{64}));
      assertEquals(5, WallAltitude.median(new int[]{9, 1, 5, 3, 7}));
   }
}
