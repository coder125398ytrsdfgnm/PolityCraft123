package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EconomyChainTest {
   @Test
   void treasuryIsClampedBetweenZeroAndOneHundredThousand() {
      assertEquals(0L, EconomyService.clampTreasury(-5L));
      assertEquals(0L, EconomyService.clampTreasury(0L));
      assertEquals(42L, EconomyService.clampTreasury(42L));
      assertEquals(100000L, EconomyService.clampTreasury(100000L));
      assertEquals(100000L, EconomyService.clampTreasury(250000L));
   }

   @Test
   void taxRevenueFollowsTheWorkerTierTradeFormula() {
      assertEquals(8L, EconomyService.calculateTaxRevenue(10, 10, 0, 0, 0));
      assertEquals(100L, EconomyService.calculateTaxRevenue(120, 10, 0, 0, 0));
      assertEquals(13L, EconomyService.calculateTaxRevenue(10, 10, 2, 1, 0));
      assertEquals(0L, EconomyService.calculateTaxRevenue(0, 10, 0, 0, 0));
      assertEquals(
         EconomyService.calculateTaxRevenue(5, 12, 0, 0, 140),
         EconomyService.calculateTaxRevenue(5, 12, 0, 0, 100000)
      );
      assertEquals(0L, EconomyService.calculateTaxRevenue(-4, 12, 0, 0, 0));
      assertTrue(EconomyService.calculateTaxRevenue(20, 16, 0, 0, 0) > EconomyService.calculateTaxRevenue(20, 10, 0, 0, 0));
   }

   @Test
   void guardUpkeepChargesDoubleForGolems() {
      assertEquals(0L, EconomyService.calculateGuardUpkeep(0, 0));
      assertEquals(11L, EconomyService.calculateGuardUpkeep(4, 3));
      assertEquals(0L, EconomyService.calculateGuardUpkeep(-3, -2));
   }

   @Test
   void buyBatchGrowsWithStockAndNeverDropsBelowOne() {
      for (String resource : new String[] {"food", "wood", "stone", "iron", "misc", null}) {
         for (boolean megalomaniac : new boolean[] {false, true}) {
            int prev = 0;
            for (int stock = 0; stock <= 120; stock += 5) {
               int batch = EconomyService.dynamicBuyBatch(resource, stock, megalomaniac);
               assertTrue(batch >= 1, resource + " stock " + stock);
               assertTrue(batch >= prev, resource + " monotonic at stock " + stock);
               prev = batch;
            }
         }
      }
      assertEquals(5, EconomyService.dynamicBuyBatch("food", 0, false));
      assertEquals(1, EconomyService.dynamicBuyBatch("iron", 0, false));
      assertEquals(11, EconomyService.dynamicBuyBatch("food", 70, false));
      assertEquals(12, EconomyService.dynamicBuyBatch("food", 70, true));
      assertEquals(6, EconomyService.dynamicBuyBatch(null, 30, false));
   }

   @Test
   void sellBatchDropsWhenStockIsLowAndRisesWhenStockIsHigh() {
      assertEquals(7, EconomyService.dynamicSellBatch("food", 0));
      assertEquals(10, EconomyService.dynamicSellBatch("food", 40));
      assertEquals(14, EconomyService.dynamicSellBatch("food", 90));
      assertEquals(2, EconomyService.dynamicSellBatch("iron", 0));
      assertEquals(8, EconomyService.dynamicSellBatch(null, 40));
      assertTrue(EconomyService.dynamicSellBatch("stone", 100) >= EconomyService.dynamicSellBatch("stone", 10));
   }

   @Test
   void storageClampDeltaKeepsCountsInsideTheCap() {
      assertEquals(0, StorageService.clampDelta(0, -5, 100));
      assertEquals(15, StorageService.clampDelta(10, 5, 100));
      assertEquals(100, StorageService.clampDelta(50, 70, 100));
      assertEquals(0, StorageService.clampDelta(10, -10, 100));
   }

   @Test
   void millChainCapsAndMarketResourceListAreFixed() {
      assertEquals(480, MillService.GRAIN_CAP);
      assertEquals(240, MillService.FLOUR_CAP);
      assertEquals(240, MillService.BREAD_CAP);
      assertEquals(4, MarketService.RESOURCES.size());
      assertEquals(0, MarketService.RESOURCES.indexOf("food"));
   }

   @Test
   void contractCodecRoundTripsAndRejectsExpiredOrMalformedRows() {
      long now = 1_000_000L;
      EconomyService.SupplyContract contract = new EconomyService.SupplyContract("food", 12, 5, 4, now + 600_000L);
      String encoded = EconomyService.encodeContract(contract);
      assertEquals("food,12,5,4,1600000", encoded);
      assertEquals(contract, EconomyService.decodeContract(encoded, now));
      assertNull(EconomyService.decodeContract(encoded, now + 600_000L));
      assertNull(EconomyService.decodeContract("food,12", now));
      assertNull(EconomyService.decodeContract("food,12,0,4," + (now + 1), now));
      assertNull(EconomyService.decodeContract("food,12,13,4," + (now + 1), now));
      assertNull(EconomyService.decodeContract("food,x,5,4," + (now + 1), now));
      assertNull(EconomyService.decodeContract(null, now));
   }
}
