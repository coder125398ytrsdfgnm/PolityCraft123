package dev.politycraft.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class RoadStandardTest {
   @Test
   void tierGateAllowsOnlyTownAndAbove() {
      assertFalse(RoadStandard.tierAllowsModernization(SettlementTier.SETTLEMENT));
      assertFalse(RoadStandard.tierAllowsModernization(SettlementTier.HAMLET));
      assertFalse(RoadStandard.tierAllowsModernization(SettlementTier.VILLAGE));
      assertTrue(RoadStandard.tierAllowsModernization(SettlementTier.TOWN));
      assertTrue(RoadStandard.tierAllowsModernization(SettlementTier.CITY));
      assertTrue(RoadStandard.tierAllowsModernization(SettlementTier.KINGDOM));
      assertFalse(RoadStandard.tierAllowsModernization(null));
   }

   @Test
   void coinCostIsTwoPerTile() {
      assertEquals(2L, RoadStandard.MODERNIZATION_COIN_COST_PER_TILE);
      assertEquals(0L, RoadStandard.modernizationCost(0));
      assertEquals(2L, RoadStandard.modernizationCost(1));
      assertEquals(6L, RoadStandard.modernizationCost(3));
      assertEquals(20L, RoadStandard.modernizationCost(10));
      assertEquals(0L, RoadStandard.modernizationCost(-4));
   }

   @Test
   void affordableTilesDividesTreasuryByCostPerTile() {
      assertEquals(0, RoadStandard.affordableTiles(0L));
      assertEquals(0, RoadStandard.affordableTiles(-10L));
      assertEquals(0, RoadStandard.affordableTiles(1L));
      assertEquals(1, RoadStandard.affordableTiles(2L));
      assertEquals(1, RoadStandard.affordableTiles(3L));
      assertEquals(2, RoadStandard.affordableTiles(5L));
      assertEquals(3, RoadStandard.affordableTiles(6L));
   }

   @Test
   void canModernizeNeedsTierAndFunds() {
      assertTrue(RoadStandard.canModernize(SettlementTier.TOWN, 6L, 3));
      assertTrue(RoadStandard.canModernize(SettlementTier.CITY, 2L, 1));
      assertTrue(RoadStandard.canModernize(SettlementTier.KINGDOM, 100L, 5));
      assertFalse(RoadStandard.canModernize(SettlementTier.TOWN, 5L, 3));
      assertFalse(RoadStandard.canModernize(SettlementTier.TOWN, 0L, 1));
      assertFalse(RoadStandard.canModernize(SettlementTier.VILLAGE, 100L, 3));
      assertFalse(RoadStandard.canModernize(SettlementTier.HAMLET, 100L, 3));
      assertFalse(RoadStandard.canModernize(SettlementTier.SETTLEMENT, 100L, 3));
      assertFalse(RoadStandard.canModernize(SettlementTier.TOWN, 100L, 0));
      assertFalse(RoadStandard.canModernize(null, 100L, 3));
   }

   @Test
   void stepIsSteepOnlyAboveOneBlockRise() {
      assertFalse(RoadStandard.stepIsSteep(64, 64));
      assertFalse(RoadStandard.stepIsSteep(64, 65));
      assertFalse(RoadStandard.stepIsSteep(64, 63));
      assertTrue(RoadStandard.stepIsSteep(64, 66));
      assertTrue(RoadStandard.stepIsSteep(64, 62));
      assertTrue(RoadStandard.stepIsSteep(64, 70));
   }

   @Test
   void dirtRoadIsDirtPathOnly() {
      assertTrue(RoadStandard.isDirtRoad(Material.DIRT_PATH));
      assertFalse(RoadStandard.isDirtRoad(Material.STONE_BRICKS));
      assertFalse(RoadStandard.isDirtRoad(Material.DIRT));
      assertFalse(RoadStandard.isDirtRoad(Material.AIR));
      assertFalse(RoadStandard.isDirtRoad(null));
      assertTrue(RoadStandard.isModernRoad(Material.STONE_BRICKS));
      assertFalse(RoadStandard.isModernRoad(Material.DIRT_PATH));
      assertTrue(RoadStandard.isRoadSurface(Material.DIRT_PATH));
      assertTrue(RoadStandard.isRoadSurface(Material.STONE_BRICKS));
      assertFalse(RoadStandard.isRoadSurface(Material.GRASS_BLOCK));
   }

   @Test
   void cleanColumnAcceptsDirtWithAirOrGrassAbove() {
      assertTrue(RoadStandard.isCleanColumn(Material.DIRT_PATH, Material.AIR, true, false, false));
      assertTrue(RoadStandard.isCleanColumn(Material.DIRT_PATH, Material.SHORT_GRASS, true, false, false));
      assertTrue(RoadStandard.isCleanColumn(Material.DIRT_PATH, Material.TALL_GRASS, true, false, false));
   }

   @Test
   void cleanColumnRejectsBlockAbove() {
      assertFalse(RoadStandard.isCleanColumn(Material.DIRT_PATH, Material.STONE_BRICKS, false, false, false));
      assertFalse(RoadStandard.isCleanColumn(Material.DIRT_PATH, Material.STONE_BRICKS, true, false, false));
      assertFalse(RoadStandard.isCleanColumn(Material.DIRT_PATH, Material.OAK_PLANKS, true, false, false));
   }

   @Test
   void cleanColumnRejectsStructureAndLiquid() {
      assertFalse(RoadStandard.isCleanColumn(Material.DIRT_PATH, Material.AIR, true, false, true));
      assertFalse(RoadStandard.isCleanColumn(Material.DIRT_PATH, Material.WATER, true, true, false));
      assertFalse(RoadStandard.isCleanColumn(Material.DIRT_PATH, Material.WATER, false, true, false));
   }

   @Test
   void cleanColumnRejectsNonDirtSurface() {
      assertFalse(RoadStandard.isCleanColumn(Material.STONE_BRICKS, Material.AIR, true, false, false));
      assertFalse(RoadStandard.isCleanColumn(Material.GRASS_BLOCK, Material.AIR, true, false, false));
      assertFalse(RoadStandard.isCleanColumn(Material.AIR, Material.AIR, true, false, false));
   }

   @Test
   void continuityNeedsAtLeastOneRoadNeighbour() {
      assertFalse(RoadStandard.isContinuous(0));
      assertTrue(RoadStandard.isContinuous(1));
      assertTrue(RoadStandard.isContinuous(4));
   }

   @Test
   void buildingFootprintsExcludeRoadBlueprints() {
      assertTrue(RoadStandard.isBuildingFootprint("house"));
      assertTrue(RoadStandard.isBuildingFootprint("market-stall"));
      assertFalse(RoadStandard.isBuildingFootprint("road-segment"));
      assertFalse(RoadStandard.isBuildingFootprint("paved-road"));
      assertFalse(RoadStandard.isBuildingFootprint("town-entrance"));
      assertFalse(RoadStandard.isBuildingFootprint(null));
   }

   @Test
   void composedGateAcceptsCleanFlatContinuousTileAndRejectsEachFailure() {
      assertTrue(RoadStandard.canModernizeTile(SettlementTier.TOWN, 2L, 1, true, true, true));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.VILLAGE, 2L, 1, true, true, true));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.TOWN, 1L, 1, true, true, true));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.TOWN, 2L, 1, false, true, true));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.TOWN, 2L, 1, true, false, true));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.TOWN, 2L, 1, true, true, false));
   }

   @Test
   void componentCompletenessIsAllOrNothing() {
      assertFalse(RoadStandard.componentIsComplete(4, 3));
      assertTrue(RoadStandard.componentIsComplete(4, 4));
      assertFalse(RoadStandard.componentIsComplete(0, 0));
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.TOWN, 100L, 4, 3));
      assertTrue(RoadStandard.canModernizeComponent(SettlementTier.TOWN, 8L, 4, 4));
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.TOWN, 7L, 4, 4));
      assertFalse(RoadStandard.canModernizeComponent(SettlementTier.VILLAGE, 100L, 4, 4));
   }
}
