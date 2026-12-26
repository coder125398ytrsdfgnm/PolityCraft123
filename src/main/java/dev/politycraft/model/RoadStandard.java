package dev.politycraft.model;

import org.bukkit.Material;

public final class RoadStandard {
   public static final SettlementTier MODERNIZATION_MIN_TIER = SettlementTier.TOWN;
   public static final long MODERNIZATION_COIN_COST_PER_TILE = 2L;
   public static final int MAX_STEP_RISE = 1;

   private RoadStandard() {
   }

   public static Material dirtSurface() {
      return Material.DIRT_PATH;
   }

   public static Material stoneSurface() {
      return Material.STONE_BRICKS;
   }

   public static boolean tierAllowsModernization(SettlementTier tier) {
      return tier != null && tier.level() >= MODERNIZATION_MIN_TIER.level();
   }

   public static long modernizationCost(int tiles) {
      return Math.max(0, tiles) * MODERNIZATION_COIN_COST_PER_TILE;
   }

   public static int affordableTiles(long treasury) {
      return treasury <= 0L ? 0 : (int)Math.min(Integer.MAX_VALUE, treasury / MODERNIZATION_COIN_COST_PER_TILE);
   }

   public static boolean canModernize(SettlementTier tier, long treasury, int tiles) {
      return tierAllowsModernization(tier) && tiles > 0 && treasury >= modernizationCost(tiles);
   }

   public static boolean isDirtRoad(Material material) {
      return material == Material.DIRT_PATH;
   }

   public static boolean isModernRoad(Material material) {
      return material == Material.STONE_BRICKS;
   }

   public static boolean isRoadSurface(Material material) {
      return isDirtRoad(material) || isModernRoad(material);
   }

   public static boolean stepIsSteep(int fromY, int toY) {
      return Math.abs(toY - fromY) > MAX_STEP_RISE;
   }

   public static boolean canModernizeTile(
      SettlementTier tier, long treasury, int tiles, boolean tileClean, boolean continuous, boolean stepOk
   ) {
      return tierAllowsModernization(tier) && canModernize(tier, treasury, tiles) && tileClean && continuous && stepOk;
   }

   public static boolean componentIsComplete(int componentSize, int eligibleInComponent) {
      return componentSize > 0 && eligibleInComponent == componentSize;
   }

   public static boolean canModernizeComponent(SettlementTier tier, long treasury, int componentSize, int eligibleInComponent) {
      return tierAllowsModernization(tier)
         && componentIsComplete(componentSize, eligibleInComponent)
         && treasury >= modernizationCost(componentSize);
   }

   public static boolean isContinuous(int roadNeighbours) {
      return roadNeighbours > 0;
   }

   public static boolean isBuildingFootprint(String blueprint) {
      return blueprint != null
         && !blueprint.equals("road-segment")
         && !blueprint.equals("paved-road")
         && !blueprint.equals("town-entrance")
         && !blueprint.equals("gatehouse")
         && !blueprint.equals("town-gate-keep");
   }

   public static boolean isCleanColumn(Material surface, Material above, boolean abovePassable, boolean aboveLiquid, boolean insideStructure) {
      if (!isDirtRoad(surface)) {
         return false;
      }

      if (insideStructure || aboveLiquid || !abovePassable) {
         return false;
      }

      return above == Material.AIR
         || above == Material.CAVE_AIR
         || above == Material.VOID_AIR
         || above == Material.SHORT_GRASS
         || above == Material.TALL_GRASS
         || above == Material.FERN
         || above == Material.LARGE_FERN;
   }
}
