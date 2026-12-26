package dev.politycraft.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PathConnectivity {
   public static final int MAX_LEG = 48;
   public static final int MAX_EXPANSIONS = 220;
   public static final int TOUCH_RADIUS = 2;
   private static final int[][] STEPS = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

   private PathConnectivity() {
   }

   public static boolean isContinuous(List<int[]> cells) {
      if (cells == null || cells.isEmpty()) {
         return false;
      }

      for (int i = 1; i < cells.size(); i++) {
         int[] a = cells.get(i - 1);
         int[] b = cells.get(i);
         if (a == null || b == null || a.length < 2 || b.length < 2) {
            return false;
         }

         if (Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) != 1) {
            return false;
         }
      }

      return true;
   }

   public static int firstUnlaid(List<int[]> cells, boolean[] laid) {
      if (cells == null || laid == null) {
         return 0;
      }

      int n = Math.min(cells.size(), laid.length);
      for (int i = 0; i < n; i++) {
         if (!laid[i]) {
            return i;
         }
      }

      return n < cells.size() ? n : -1;
   }

   public static boolean touches(int x, int z, int targetX, int targetZ, int radius) {
      return Math.abs(targetX - x) + Math.abs(targetZ - z) <= radius;
   }

   public static boolean connects(List<int[]> cells, boolean[] laid, int startX, int startZ, int goalX, int goalZ) {
      if (!isContinuous(cells) || laid == null || laid.length != cells.size()) {
         return false;
      }

      if (firstUnlaid(cells, laid) != -1) {
         return false;
      }

      int[] first = cells.get(0);
      return first[0] == startX && first[1] == startZ && chainReaches(cells, startX, startZ, goalX, goalZ, TOUCH_RADIUS);
   }

   public static boolean chainReaches(List<int[]> chain, int startX, int startZ, int goalX, int goalZ, int radius) {
      if (chain == null || chain.isEmpty()) {
         return false;
      }

      Map<Long, int[]> byCell = new HashMap<>();
      for (int[] cell : chain) {
         if (cell != null && cell.length >= 2) {
            byCell.put(pack(cell[0], cell[1]), cell);
         }
      }

      long startKey = pack(startX, startZ);
      if (!byCell.containsKey(startKey)) {
         return false;
      }

      Set<Long> seen = new HashSet<>();
      Deque<Long> queue = new ArrayDeque<>();
      seen.add(startKey);
      queue.add(startKey);

      while (!queue.isEmpty()) {
         long key = queue.poll();
         int[] cur = byCell.get(key);
         if (touches(cur[0], cur[1], goalX, goalZ, radius)) {
            return true;
         }

         for (int[] d : STEPS) {
            long next = pack(cur[0] + d[0], cur[1] + d[1]);
            if (byCell.containsKey(next) && seen.add(next)) {
               queue.add(next);
            }
         }
      }

      return false;
   }

   public static boolean chainExempt(String blueprint) {
      return switch (blueprint) {
         case "road-segment", "paved-road", "street-lamp", "border-post", "palisade", "stone-wall", "watchtower",
               "timber-bridge", "stone-bridge", "sky-bridge", "mountain-stair", "aqueduct", "dock-pier", "fisher-hut",
               "town-square", "grand-plaza", "town-entrance", "gatehouse", "town-gate-keep", "notice-kiosk", "guild-hall" -> true;
         default -> false;
      };
   }

   private static long pack(int x, int z) {
      return (long)x << 32 | z & 4294967295L;
   }

   public static List<int[]> laidPrefix(List<int[]> cells, boolean[] laid) {
      List<int[]> out = new ArrayList<>();
      if (cells == null || laid == null) {
         return out;
      }

      int n = Math.min(cells.size(), laid.length);

      for (int i = 0; i < n; i++) {
         if (!laid[i]) {
            break;
         }

         if (i > 0) {
            int[] a = cells.get(i - 1);
            int[] b = cells.get(i);
            if (Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) != 1) {
               break;
            }
         }

         out.add(cells.get(i));
      }

      return out;
   }
}
