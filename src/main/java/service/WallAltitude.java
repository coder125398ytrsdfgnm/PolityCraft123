package dev.politycraft.service;

import java.util.Arrays;

public final class WallAltitude {
   public static final int MAX_RISE = 6;
   public static final int MAX_ABOVE_LOCAL = 4;
   public static final int MAX_DEVIATION = 3;
   public static final int MAX_STEP = 2;
   public static final int MAX_FOUNDATION = 4;

   private WallAltitude() {
   }

   public static int[] profile(int[] groundY, int minAbove) {
      return profile(groundY, median(groundY), MAX_RISE, minAbove, 1);
   }

   public static int[] profile(int[] groundY, int maxRise, int minAbove) {
      return profile(groundY, median(groundY), maxRise, minAbove, 1);
   }

   public static int[] profile(int[] groundY, int baseY, int maxRise, int minAbove) {
      return profile(groundY, baseY, maxRise, minAbove, 1);
   }

   public static int[] profile(int[] groundY, int baseY, int maxRise, int minAbove, int crown) {
      int n = groundY == null ? 0 : groundY.length;
      int[] top = new int[n];
      if (n == 0) {
         return top;
      }

      boolean[] br = breaks(groundY, baseY);
      int above = Math.max(1, minAbove);
      int ceiling = baseY + Math.max(0, maxRise);
      int headroom = MAX_ABOVE_LOCAL - Math.max(1, Math.min(crown, 3));
      int[] lo = new int[n];
      int[] hi = new int[n];

      for (int i = 0; i < n; i++) {
         if (br[i]) {
            top[i] = groundY[i] + 1;
            continue;
         }

         lo[i] = groundY[i] + above;
         hi[i] = Math.max(lo[i], Math.min(groundY[i] + headroom, ceiling));
         top[i] = Math.max(lo[i], Math.min(hi[i], baseY + above));
      }

      for (int i = 1; i < n; i++) {
         if (!br[i] && !br[i - 1]) {
            top[i] = limit(top[i], top[i - 1], lo[i], hi[i]);
         }
      }

      for (int i = n - 2; i >= 0; i--) {
         if (!br[i] && !br[i + 1]) {
            top[i] = limit(top[i], top[i + 1], lo[i], hi[i]);
         }
      }

      return top;
   }

   public static boolean[] breaks(int[] groundY) {
      return breaks(groundY, median(groundY));
   }

   public static boolean[] breaks(int[] groundY, int baseY) {
      int n = groundY == null ? 0 : groundY.length;
      boolean[] br = new boolean[n];

      for (int i = 0; i < n; i++) {
         if (Math.abs(groundY[i] - baseY) > MAX_DEVIATION) {
            br[i] = true;
         }
      }

      for (int i = 1; i < n; i++) {
         if (Math.abs(groundY[i] - groundY[i - 1]) > MAX_STEP) {
            br[i] = true;
            br[i - 1] = true;
         }
      }

      return br;
   }

   private static int limit(int current, int neighbour, int lo, int hi) {
      int l = Math.max(lo, neighbour - 1);
      int h = Math.min(hi, neighbour + 1);
      if (l <= h) {
         return Math.max(l, Math.min(h, current));
      }

      return lo > neighbour + 1 ? lo : hi;
   }

   public static int clampFoundationDepth(int depth) {
      return Math.max(0, Math.min(depth, MAX_FOUNDATION));
   }

   public static int median(int[] ys) {
      if (ys == null || ys.length == 0) {
         return 0;
      }

      int[] copy = ys.clone();
      Arrays.sort(copy);
      return copy[copy.length / 2];
   }
}
