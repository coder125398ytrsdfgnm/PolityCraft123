package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WallAltitudeTest {
   private static final int STONE_MIN_ABOVE = 2;

   private static void assertPerColumnRules(int[] ground) {
      int base = WallAltitude.median(ground);
      int[] top = WallAltitude.profile(ground, 6, STONE_MIN_ABOVE);
      boolean[] br = WallAltitude.breaks(ground);
      for (int i = 0; i < ground.length; i++) {
         if (Math.abs(ground[i] - base) > 3) {
            assertTrue(br[i], "column " + i + " ground " + ground[i] + " deviates from base " + base + " but is built");
         }
         if (br[i]) {
            assertEquals(ground[i] + 1, top[i], "broken column " + i + " must carry the no-column sentinel");
         } else {
            int above = top[i] - ground[i];
            assertTrue(above >= STONE_MIN_ABOVE && above <= 3, "stone column " + i + " top is " + above + " above ground, expected 2..3");
         }
      }
      for (int i = 1; i < ground.length; i++) {
         if (!br[i] && !br[i - 1]) {
            assertTrue(Math.abs(top[i] - top[i - 1]) <= 1, "step at " + i + ": " + top[i - 1] + "->" + top[i]);
         }
      }
   }

   @Test
   void flatGroundIsConstantTwoAboveGround() {
      int[] ground = new int[24];
      for (int i = 0; i < ground.length; i++) {
         ground[i] = 64;
      }
      int[] top = WallAltitude.profile(ground, 6, STONE_MIN_ABOVE);
      boolean[] br = WallAltitude.breaks(ground);
      for (int i = 0; i < ground.length; i++) {
         assertEquals(66, top[i]);
         assertEquals(false, br[i]);
      }
      assertPerColumnRules(ground);
   }

   @Test
   void dipGetsNoColumnAndBridgingIsRefused() {
      int[] ground = new int[24];
      for (int i = 0; i < ground.length; i++) {
         ground[i] = 64;
      }
      ground[10] = 60;
      ground[11] = 58;
      ground[12] = 59;
      ground[13] = 63;
      int base = WallAltitude.median(ground);
      assertEquals(64, base);
      int[] top = WallAltitude.profile(ground, 6, STONE_MIN_ABOVE);
      boolean[] br = WallAltitude.breaks(ground);
      for (int i = 0; i < ground.length; i++) {
         if (Math.abs(ground[i] - base) > 3) {
            assertTrue(br[i], "dip column " + i + " must not be built");
         }
      }
      assertTrue(br[11], "deepest dip column must be skipped");
      assertPerColumnRules(ground);
   }

   @Test
   void hillIsBuiltButNotBuried() {
      int[] ground = new int[24];
      for (int i = 0; i < ground.length; i++) {
         ground[i] = 64;
      }
      for (int i = 8; i < 16; i++) {
         ground[i] = 66;
      }
      assertEquals(64, WallAltitude.median(ground));
      int[] top = WallAltitude.profile(ground, 6, STONE_MIN_ABOVE);
      boolean[] br = WallAltitude.breaks(ground);
      for (int i = 8; i < 16; i++) {
         assertEquals(false, br[i], "gentle hill column " + i + " should be built");
         assertTrue(top[i] - ground[i] >= 2, "hill column " + i + " is buried: top-ground=" + (top[i] - ground[i]));
         assertTrue(top[i] - ground[i] <= 3, "hill column " + i + " climbs too high: top-ground=" + (top[i] - ground[i]));
      }
      assertPerColumnRules(ground);
   }

   @Test
   void tallHillIsNotClimbed() {
      int[] ground = new int[24];
      for (int i = 0; i < ground.length; i++) {
         ground[i] = 64;
      }
      for (int i = 8; i < 16; i++) {
         ground[i] = 72;
      }
      int base = WallAltitude.median(ground);
      assertEquals(64, base);
      int[] top = WallAltitude.profile(ground, 6, STONE_MIN_ABOVE);
      boolean[] br = WallAltitude.breaks(ground);
      for (int i = 8; i < 16; i++) {
         assertTrue(br[i], "tall hill column " + i + " must not be climbed");
         assertEquals(ground[i] + 1, top[i], "tall hill column " + i + " must carry the no-column sentinel");
      }
      assertPerColumnRules(ground);
   }

   @Test
   void cliffGetsNoColumnOnTheHighSide() {
      int[] ground = new int[24];
      for (int i = 0; i < 12; i++) {
         ground[i] = 64;
      }
      for (int i = 12; i < 24; i++) {
         ground[i] = 70;
      }
      int base = WallAltitude.median(ground);
      int[] top = WallAltitude.profile(ground, 6, STONE_MIN_ABOVE);
      boolean[] br = WallAltitude.breaks(ground);
      for (int i = 0; i < ground.length; i++) {
         if (Math.abs(ground[i] - base) > 3) {
            assertTrue(br[i], "cliff column " + i + " (ground " + ground[i] + ", base " + base + ") must not be built");
         }
      }
      assertPerColumnRules(ground);
   }

   @Test
   void gentleSlopeKeepsOneBlockSteps() {
      int[] ground = new int[24];
      for (int i = 0; i < ground.length; i++) {
         ground[i] = 64 + i / 8;
      }
      assertEquals(65, WallAltitude.median(ground));
      boolean[] br = WallAltitude.breaks(ground);
      for (int i = 0; i < ground.length; i++) {
         assertEquals(false, br[i], "gentle slope column " + i + " should be built");
      }
      assertPerColumnRules(ground);
   }

   @Test
   void foundationDepthIsCappedAtFour() {
      assertEquals(4, WallAltitude.MAX_FOUNDATION);
      assertEquals(0, WallAltitude.clampFoundationDepth(0));
      assertEquals(1, WallAltitude.clampFoundationDepth(1));
      assertEquals(4, WallAltitude.clampFoundationDepth(4));
      assertEquals(4, WallAltitude.clampFoundationDepth(9));
      assertEquals(0, WallAltitude.clampFoundationDepth(-3));
   }

   @Test
   void deviationThreeColumnIsBuiltWithStructuralTopInRange() {
      int[] ground = new int[24];
      for (int i = 0; i < ground.length; i++) {
         ground[i] = 64;
      }
      ground[10] = 65;
      ground[11] = 66;
      ground[12] = 67;
      ground[13] = 66;
      ground[14] = 65;
      int base = WallAltitude.median(ground);
      assertEquals(64, base);
      assertEquals(3, Math.abs(ground[12] - base));
      boolean[] br = WallAltitude.breaks(ground);
      assertEquals(false, br[12], "deviation-3 column must be built");
      int[] stoneTop = WallAltitude.profile(ground, 6, STONE_MIN_ABOVE);
      int stoneStructural = stoneTop[12] + (12 % 2 == 0 ? 1 : 0);
      assertTrue(stoneStructural - ground[12] >= 2 && stoneStructural - ground[12] <= 4,
         "stone structural top is " + (stoneStructural - ground[12]) + " above ground, expected 2..4");
      int[] palisadeTop = WallAltitude.profile(ground, 6, 1);
      int palisadeStructural = palisadeTop[12] + 1;
      assertTrue(palisadeStructural - ground[12] >= 2 && palisadeStructural - ground[12] <= 4,
         "palisade fence top is " + (palisadeStructural - ground[12]) + " above ground, expected 2..4");
      assertPerColumnRules(ground);
   }

   @Test
   void deviationFourColumnIsBreakSentinel() {
      int[] ground = new int[24];
      for (int i = 0; i < ground.length; i++) {
         ground[i] = 64;
      }
      ground[10] = 65;
      ground[11] = 66;
      ground[12] = 67;
      ground[13] = 68;
      ground[14] = 67;
      ground[15] = 66;
      ground[16] = 65;
      int base = WallAltitude.median(ground);
      assertEquals(64, base);
      assertEquals(4, Math.abs(ground[13] - base));
      boolean[] br = WallAltitude.breaks(ground);
      int[] top = WallAltitude.profile(ground, 6, STONE_MIN_ABOVE);
      assertTrue(br[13], "deviation-4 column must be a break");
      assertEquals(ground[13] + 1, top[13], "deviation-4 column must carry the sentinel");
      assertPerColumnRules(ground);
   }

   @Test
   void crownParameterKeepsStructuralTopWithinTwoToFour() {
      int[] ground = new int[24];
      for (int i = 0; i < ground.length; i++) {
         ground[i] = 64;
      }
      ground[7] = 65;
      ground[8] = 66;
      ground[9] = 66;
      ground[10] = 66;
      ground[11] = 66;
      ground[12] = 66;
      ground[13] = 65;
      int base = WallAltitude.median(ground);
      assertEquals(64, base);
      int[] plain = WallAltitude.profile(ground, base, 6, 2, 1);
      int[] stoneStandalone = WallAltitude.profile(ground, base, 6, 2, 2);
      int[] palisade = WallAltitude.profile(ground, base, 6, 1, 3);
      boolean[] br = WallAltitude.breaks(ground, base);
      for (int i = 0; i < ground.length; i++) {
         assertEquals(false, br[i], "column " + i + " should be built");
         int plainAbove = plain[i] - ground[i];
         assertTrue(plainAbove >= 2 && plainAbove <= 3, "crown 1 body is " + plainAbove + " above ground at " + i);
         int stoneStructural = stoneStandalone[i] + 1 - ground[i];
         assertTrue(stoneStructural >= 2 && stoneStructural <= 4, "crown 2 stone structural top is " + stoneStructural + " above ground at " + i);
         int palisadeStructural = palisade[i] + 1 - ground[i];
         assertTrue(palisadeStructural >= 2 && palisadeStructural <= 4, "crown 3 palisade fence top is " + palisadeStructural + " above ground at " + i);
      }
      for (int i = 1; i < ground.length; i++) {
         assertTrue(Math.abs(plain[i] - plain[i - 1]) <= 1);
         assertTrue(Math.abs(stoneStandalone[i] - stoneStandalone[i - 1]) <= 1);
         assertTrue(Math.abs(palisade[i] - palisade[i - 1]) <= 1);
      }
   }

   @Test
   void brokenColumnsCarrySentinelOnly() {
      int[] ground = { 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64, 64 };
      ground[9] = 70;
      int[] top = WallAltitude.profile(ground, 6, STONE_MIN_ABOVE);
      boolean[] br = WallAltitude.breaks(ground);
      assertTrue(br[9]);
      assertEquals(71, top[9]);
      for (int i = 0; i < ground.length; i++) {
         assertEquals(br[i], top[i] - ground[i] == 1, "sentinel iff broken at " + i);
      }
   }
}
