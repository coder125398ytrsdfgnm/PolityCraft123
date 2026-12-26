package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MillRationUnitsTest {
   @Test
   void flourCoversTheRationNeedAndIsConsumed() {
      int[] s = {0, 3, 0};
      assertEquals(1, MillService.consumeRationUnits(s, 1));
      assertArrayEquals(new int[]{0, 2, 0}, s);
   }

   @Test
   void grainCoversTheRationNeedAndIsConsumed() {
      int[] s = {4, 0, 0};
      assertEquals(2, MillService.consumeRationUnits(s, 2));
      assertArrayEquals(new int[]{2, 0, 0}, s);
   }

   @Test
   void breadIsTakenInPairsFirstAndCoversTwoUnitsEach() {
      int[] s = {0, 0, 3};
      assertEquals(3, MillService.consumeRationUnits(s, 3));
      assertArrayEquals(new int[]{0, 0, 1}, s);
   }

   @Test
   void partialStockReportsOnlyWhatItCovered() {
      int[] s = {1, 0, 1};
      assertEquals(3, MillService.consumeRationUnits(s, 5));
      assertArrayEquals(new int[]{0, 0, 0}, s);
      assertEquals(0, MillService.consumeRationUnits(new int[]{0, 0, 0}, 2));
      assertEquals(0, MillService.consumeRationUnits(s, 0));
   }
}
