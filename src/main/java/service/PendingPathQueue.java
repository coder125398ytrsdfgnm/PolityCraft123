package dev.politycraft.service;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

public final class PendingPathQueue {
   private PendingPathQueue() {
   }

   public static boolean sameTarget(int[] a, int[] b) {
      return a != null && b != null && a.length >= 2 && b.length >= 2 && a[0] == b[0] && a[1] == b[1];
   }

   public static List<int[]> merge(List<int[]> remembered, List<int[]> derived) {
      List<int[]> merged = new ArrayList<>();
      if (remembered != null) {
         for (int[] r : remembered) {
            if (r != null && r.length >= 2) {
               merged.add(copy(r));
            }
         }
      }

      if (derived != null) {
         for (int[] d : derived) {
            if (d == null || d.length < 2) {
               continue;
            }

            boolean seen = false;
            for (int[] m : merged) {
               if (sameTarget(m, d)) {
                  seen = true;
                  break;
               }
            }

            if (!seen) {
               merged.add(copy(d));
            }
         }
      }

      return merged;
   }

   public static List<int[]> retryAll(List<int[]> queue, Predicate<int[]> stillExists, Predicate<int[]> tryConnect) {
      List<int[]> remaining = new ArrayList<>();
      if (queue == null) {
         return remaining;
      }

      for (int[] entry : queue) {
         if (entry == null || entry.length < 2) {
            continue;
         }

         if (!stillExists.test(entry)) {
            continue;
         }

         if (tryConnect.test(entry)) {
            continue;
         }

         int[] kept = copy(entry);
         kept[3] = kept[3] + 1;
         remaining.add(kept);
      }

      return remaining;
   }

   private static int[] copy(int[] entry) {
      int[] copy = new int[4];
      for (int i = 0; i < Math.min(4, entry.length); i++) {
         copy[i] = entry[i];
      }

      return copy;
   }
}
