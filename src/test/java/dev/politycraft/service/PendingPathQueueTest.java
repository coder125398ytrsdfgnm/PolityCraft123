package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PendingPathQueueTest {
   private static int[] e(int x, int z, int facing) {
      return new int[]{x, z, facing, 0};
   }

   @Test
   void convergeOnNormalSite() {
      List<int[]> queue = List.of(e(10, 20, 2));
      AtomicInteger calls = new AtomicInteger();
      List<int[]> first = PendingPathQueue.retryAll(queue, v -> true, v -> calls.incrementAndGet() >= 2);
      assertEquals(1, first.size());
      assertEquals(1, first.get(0)[3]);
      List<int[]> second = PendingPathQueue.retryAll(first, v -> true, v -> calls.incrementAndGet() >= 2);
      assertTrue(second.isEmpty());
      assertEquals(2, calls.get());
   }

   @Test
   void survivesRestartByReDerivation() {
      List<int[]> derivedFromFootprints = List.of(e(30, 40, 1));
      List<int[]> merged = PendingPathQueue.merge(List.of(), derivedFromFootprints);
      assertEquals(1, merged.size());
      assertTrue(PendingPathQueue.sameTarget(merged.get(0), e(30, 40, 1)));
      List<int[]> left = PendingPathQueue.retryAll(merged, v -> true, v -> true);
      assertTrue(left.isEmpty());
   }

   @Test
   void secondEntryIsStillTriedWhenFirstFails() {
      List<int[]> queue = List.of(e(1, 1, 0), e(2, 2, 0));
      List<int[]> left = PendingPathQueue.retryAll(queue, v -> true, v -> v[0] == 2);
      assertEquals(1, left.size());
      assertEquals(1, left.get(0)[0]);
      assertEquals(1, left.get(0)[3]);
   }

   @Test
   void mergeKeepsRememberedAttemptsAndAddsOnlyNewTargets() {
      List<int[]> remembered = new ArrayList<>();
      remembered.add(new int[]{5, 6, 3, 4});
      List<int[]> merged = PendingPathQueue.merge(remembered, List.of(e(5, 6, 0), e(7, 8, 0)));
      assertEquals(2, merged.size());
      assertEquals(4, merged.get(0)[3]);
      assertEquals(0, merged.get(1)[3]);
   }

   @Test
   void vanishedBuildingDropsOutWithoutBeingRetried() {
      List<int[]> queue = List.of(e(9, 9, 0));
      AtomicInteger calls = new AtomicInteger();
      List<int[]> left = PendingPathQueue.retryAll(queue, v -> false, v -> {
         calls.incrementAndGet();
         return true;
      });
      assertTrue(left.isEmpty());
      assertEquals(0, calls.get());
      assertFalse(PendingPathQueue.sameTarget(e(9, 9, 0), e(9, 10, 0)));
   }
}
