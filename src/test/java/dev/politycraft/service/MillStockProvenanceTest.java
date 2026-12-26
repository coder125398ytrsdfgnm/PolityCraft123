package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MillStockProvenanceTest {
   @Test
   void emptyGranaryStaysEmptyWithMillAndBakery() {
      int[] s = {0, 0, 0};
      assertFalse(MillService.tickStock(s, 3, 3));
      assertArrayEquals(new int[]{0, 0, 0}, s);
   }

   @Test
   void noBuildingsConvertNothing() {
      int[] s = {10, 5, 4};
      assertFalse(MillService.tickStock(s, 0, 0));
      assertArrayEquals(new int[]{10, 5, 4}, s);
   }

   @Test
   void millConsumesTwoGrainPerFlour() {
      int[] s = {10, 0, 0};
      assertTrue(MillService.tickStock(s, 1, 0));
      assertArrayEquals(new int[]{8, 1, 0}, s);
   }

   @Test
   void millTierBoundsFlourPerTick() {
      int[] s = {10, 0, 0};
      assertTrue(MillService.tickStock(s, 3, 0));
      assertArrayEquals(new int[]{4, 3, 0}, s);
   }

   @Test
   void millStopsWithOneGrainLeft() {
      int[] s = {5, 0, 0};
      assertTrue(MillService.tickStock(s, 4, 0));
      assertArrayEquals(new int[]{1, 2, 0}, s);
   }

   @Test
   void bakeryConsumesOneFlourPerBread() {
      int[] s = {0, 3, 0};
      assertTrue(MillService.tickStock(s, 0, 2));
      assertArrayEquals(new int[]{0, 1, 2}, s);
   }

   @Test
   void bakeryCannotBakeWithoutFlour() {
      int[] s = {6, 0, 0};
      assertFalse(MillService.tickStock(s, 0, 2));
      assertArrayEquals(new int[]{6, 0, 0}, s);
   }

   @Test
   void bakeryStopsAtBreadCap() {
      int[] s = {0, 5, MillService.BREAD_CAP};
      assertFalse(MillService.tickStock(s, 0, 1));
      assertArrayEquals(new int[]{0, 5, MillService.BREAD_CAP}, s);
   }

   @Test
   void millStopsAtFlourCap() {
      int[] s = {10, MillService.FLOUR_CAP, 0};
      assertFalse(MillService.tickStock(s, 2, 0));
      assertArrayEquals(new int[]{10, MillService.FLOUR_CAP, 0}, s);
   }

   @Test
   void millThenBakeryRunInOneTick() {
      int[] s = {4, 0, 0};
      assertTrue(MillService.tickStock(s, 2, 1));
      assertArrayEquals(new int[]{0, 1, 1}, s);
   }

   @Test
   void everyFloorOfTheChainIsCoveredByRealInput() {
      int[] s = {3, 1, 0};
      assertTrue(MillService.tickStock(s, 5, 5));
      assertArrayEquals(new int[]{1, 0, 2}, s);
   }
}
