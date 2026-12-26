package dev.politycraft.service;

import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.HomeRecord;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoadStandard;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.BlockFace;

public final class TownPlanner {
   private TownPlanner() {
   }

   public static TownPlanner.District districtOf(String blueprint) {
      return switch (blueprint) {
         case "notice-kiosk", "town-square", "well-fountain", "grand-plaza", "town-hall", "council-hall", "senate-chamber", "palace-keep", "leader-house", "leader-villa", "leader-estate", "courthouse", "magistrate-office", "archive-hall", "library", "grand-library", "treasury-hall", "cathedral", "chapel", "clock-tower", "memorial-obelisk" -> TownPlanner.District.CIVIC_CORE;
         case "market-stall", "trade-hall", "guild-hall", "builders-hq", "bakery", "apothecary", "bathhouse" -> TownPlanner.District.MARKET_CRAFT;
         case "cottage", "house", "longhouse", "townhouse", "manor", "tavern-inn", "herbal-conservatory" -> TownPlanner.District.RESIDENTIAL;
         case "farm-plot", "granary", "granary-mill", "windmill", "apiary-garden", "stable-post" -> TownPlanner.District.AGRICULTURAL;
         case "lumberyard", "mine-shaft", "mason-yard", "smithy", "blacksmith-yard", "warehouse", "jail-house", "barracks", "training-yard" -> TownPlanner.District.INDUSTRIAL;
         case "palisade", "stone-wall", "gatehouse", "town-entrance", "town-gate-keep", "watchtower", "guard-post", "war-hq", "border-post" -> TownPlanner.District.DEFENSE;
         case "fisher-hut", "dock-pier" -> TownPlanner.District.WATERFRONT;
         case "timber-bridge", "stone-bridge", "sky-bridge", "aqueduct", "mountain-stair", "viewing-platform" -> TownPlanner.District.TERRAIN_SPAN;
         case "street-lamp", "road-segment", "paved-road" -> TownPlanner.District.UTILITY_DECOR;
         default -> TownPlanner.District.MARKET_CRAFT;
      };
   }

   public static int[] idealDistanceRange(String blueprint) {
      return switch (districtOf(blueprint)) {
         case CIVIC_CORE -> {
            switch (blueprint) {
               case "notice-kiosk":
               case "town-square":
               case "well-fountain":
                  yield new int[]{6, 16};
               case "memorial-obelisk":
               case "clock-tower":
               case "grand-plaza":
                  yield new int[]{9, 26};
               default:
                  yield new int[]{8, 28};
            }
         }
         case MARKET_CRAFT -> new int[]{9, 28};
         case RESIDENTIAL -> new int[]{11, 40};
         case AGRICULTURAL -> new int[]{16, 56};
         case INDUSTRIAL -> {
            switch (blueprint) {
               case "lumberyard":
               case "mine-shaft":
               case "mason-yard":
                  yield new int[]{18, 60};
               case "jail-house":
               case "barracks":
               case "training-yard":
                  yield new int[]{15, 46};
               default:
                  yield new int[]{14, 46};
            }
         }
         case DEFENSE -> {
            switch (blueprint) {
               case "border-post":
                  yield new int[]{28, 76};
               case "guard-post":
                  yield new int[]{12, 34};
               default:
                  yield new int[]{16, 56};
            }
         }
         case WATERFRONT -> new int[]{12, 68};
         case TERRAIN_SPAN -> new int[]{14, 68};
         case UTILITY_DECOR -> new int[]{5, 38};
      };
   }

   public static boolean isSpanBlueprint(String blueprint) {
      return switch (blueprint) {
         case "timber-bridge", "stone-bridge", "sky-bridge", "aqueduct", "mountain-stair" -> true;
         default -> false;
      };
   }

   public static double scoreSite(
      World world,
      Polity polity,
      Map<Long, ChunkSnapshot> cache,
      String blueprint,
      int x,
      int z,
      BlockFace facing,
      int centerX,
      int centerZ,
      List<BuildFootprint> footprints,
      List<HomeRecord> homes
   ) {
      TownPlanner.District dist = districtOf(blueprint);
      double dBell = Math.hypot(x - centerX, z - centerZ);
      int[] range = idealDistanceRange(blueprint);
      if (isSpanBlueprint(blueprint) && dBell < 14.0) {
         return Double.NEGATIVE_INFINITY;
      }

      if (blueprint.equals("border-post") && dBell < 28.0) {
         return Double.NEGATIVE_INFINITY;
      }

      if ((blueprint.equals("mine-shaft") || blueprint.equals("lumberyard") || blueprint.equals("mason-yard") || blueprint.equals("jail-house"))
         && dBell < 12.0) {
         return Double.NEGATIVE_INFINITY;
      }

      double score = 100.0;
      if (dBell < range[0]) {
         score -= (range[0] - dBell) * 6.0;
      } else if (dBell > range[1]) {
         score -= (dBell - range[1]) * 3.0;
      } else {
         double mid = (range[0] + range[1]) * 0.5;
         score += 20.0 - Math.abs(dBell - mid) * 0.6;
      }

      int sameDistrictClose = 0;
      int nearestBuildingDistSq = Integer.MAX_VALUE;

      for (BuildFootprint fp : footprints) {
         String fbp = fp.blueprint();
         if (!fbp.equals("palisade") && !fbp.equals("stone-wall") && !fbp.equals("road-segment") && !fbp.equals("paved-road") && !fbp.equals("street-lamp")) {
            int dx = fp.centerX() - x;
            int dz = fp.centerZ() - z;
            int dSq = dx * dx + dz * dz;
            if (dSq < nearestBuildingDistSq) {
               nearestBuildingDistSq = dSq;
            }

            TownPlanner.District otherDist = districtOf(fbp);
            if (fbp.equals(blueprint)) {
               if (blueprint.equals("border-post") && dSq < 576) {
                  return Double.NEGATIVE_INFINITY;
               }

               if (isSpanBlueprint(blueprint) && dSq < 324) {
                  return Double.NEGATIVE_INFINITY;
               }

               if (blueprint.equals("farm-plot") && dSq < 144) {
                  score += 8.0;
               } else if (dSq < 196) {
                  score -= 18.0;
               }
            } else if (otherDist == dist && dSq <= 484 && dSq >= 49) {
               sameDistrictClose++;
            }

            if (dist == TownPlanner.District.RESIDENTIAL
               && (
                  fbp.equals("mine-shaft")
                     || fbp.equals("lumberyard")
                     || fbp.equals("smithy")
                     || fbp.equals("blacksmith-yard")
                     || fbp.equals("jail-house")
                     || fbp.equals("mason-yard")
               )
               && dSq < 225) {
               score -= 28.0;
            }

            if ((
                  blueprint.equals("mine-shaft")
                     || blueprint.equals("lumberyard")
                     || blueprint.equals("smithy")
                     || blueprint.equals("blacksmith-yard")
                     || blueprint.equals("jail-house")
                     || blueprint.equals("mason-yard")
               )
               && otherDist == TownPlanner.District.RESIDENTIAL
               && dSq < 225) {
               score -= 28.0;
            }

            if (fbp.equals("town-square") || fbp.equals("grand-plaza")) {
               if (dist == TownPlanner.District.CIVIC_CORE && dSq >= 81 && dSq <= 400) {
                  score += 20.0;
               }

               if (dist == TownPlanner.District.MARKET_CRAFT && dSq >= 81 && dSq <= 324) {
                  score += 18.0;
               }

               if (isSpanBlueprint(blueprint) && dSq < 196) {
                  return Double.NEGATIVE_INFINITY;
               }
            }

            if (isSpanBlueprint(blueprint) && isSpanBlueprint(fbp) && dSq < 256) {
               return Double.NEGATIVE_INFINITY;
            }
         }
      }

      score += Math.min(3, sameDistrictClose) * 14.0;
      if (dist == TownPlanner.District.RESIDENTIAL && homes != null && !homes.isEmpty()) {
         int nearVanilla = 0;

         for (HomeRecord h : homes) {
            if (world.getUID().equals(h.worldId())) {
               int dx = h.centerX() - x;
               int dz = h.centerZ() - z;
               int dSq = dx * dx + dz * dz;
               if (dSq >= 64 && dSq <= 484) {
                  nearVanilla++;
               }
            }
         }

         score += Math.min(2, nearVanilla) * 14.0;
      }

      if (nearestBuildingDistSq != Integer.MAX_VALUE
         && dist != TownPlanner.District.DEFENSE
         && dist != TownPlanner.District.TERRAIN_SPAN
         && dist != TownPlanner.District.WATERFRONT) {
         double nearest = Math.sqrt(nearestBuildingDistSq);
         if (nearest >= 7.0 && nearest <= 18.0) {
            score += 12.0;
         } else if (nearest > 28.0) {
            score -= (nearest - 28.0) * 1.5;
         }
      }

      int minH = world.getMinHeight() + 1;
      int maxH = world.getMaxHeight() - 2;
      int cGy = snapGroundY(world, cache, x, z, minH, maxH, 64);
      int spreadRadius = 4;
      if (facing != null) {
         int[] half = BlueprintPlanner.footprintHalfExtents(blueprint, facing);
         spreadRadius = Math.max(4, Math.min(8, Math.max(half[0], half[1])));
      }

      int slopeSpread = localSlopeSpread(world, cache, x, z, spreadRadius, minH, maxH, cGy);
      if (!roadSiteMeetsTerrain(blueprint, slopeSpread, cGy, cGy, false)) {
         return Double.NEGATIVE_INFINITY;
      }

      if (!isSpanBlueprint(blueprint) && dist != TownPlanner.District.WATERFRONT) {
         score -= slopeSpread * 8.0;
      }

      if (facing != null && !isSpanBlueprint(blueprint)) {
         int frontX = x + facing.getModX() * 4;
         int frontZ = z + facing.getModZ() * 4;
         int frontY = snapGroundY(world, cache, frontX, frontZ, minH, maxH, cGy);
         int frontDrop = Math.abs(frontY - cGy);
         if (!roadSiteMeetsTerrain(blueprint, slopeSpread, cGy, frontY, true)) {
            return Double.NEGATIVE_INFINITY;
         }

         if (frontDrop >= 3) {
            score -= frontDrop * 3.0;
         }

         if (snapIsWater(world, cache, frontX, frontZ, minH, maxH)) {
            score -= 10.0;
         }
      }

      if (hasPathNearby(world, cache, x, z, 5, minH, maxH)) {
         score += dist != TownPlanner.District.MARKET_CRAFT && dist != TownPlanner.District.CIVIC_CORE ? 12.0 : 20.0;
      }

      if (blueprint.equals("lumberyard")) {
         score += countNearbyTrees(world, cache, x, z, 10, minH, maxH) * 6.0;
      } else if (blueprint.equals("farm-plot")) {
         score += countNearbyWater(world, cache, x, z, 12, minH, maxH) * 2.5;
      } else if (blueprint.equals("windmill") || blueprint.equals("viewing-platform")) {
         int bellGy = snapGroundY(world, cache, centerX, centerZ, minH, maxH, cGy);
         score += Math.max(-10.0, Math.min(20.0, (cGy - bellGy) * 4.0));
      } else if ((blueprint.equals("timber-bridge") || blueprint.equals("stone-bridge")) && snapIsWater(world, cache, x, z, minH, maxH)) {
         score += 35.0;
      }

      return score;
   }

   public static boolean hasValidBridgeCrossing(World world, Map<Long, ChunkSnapshot> cache, int cx, int cz, boolean eastWest, boolean skyBridge) {
      int minH = world.getMinHeight() + 1;
      int maxH = world.getMaxHeight() - 2;
      int maxReach = skyBridge ? 18 : 16;
      if (snapAt(world, cache, cx, cz) == null) {
         return false;
      }

      int centerGy = snapGroundY(world, cache, cx, cz, minH, maxH, 64);
      boolean centerWater = snapIsWater(world, cache, cx, cz, minH, maxH);
      int waterRun = centerWater ? 1 : 0;
      if (centerWater) {
         for (int d = -1; d >= -maxReach; d--) {
            int px = eastWest ? cx + d : cx;
            int pz = eastWest ? cz : cz + d;
            if (!snapIsWater(world, cache, px, pz, minH, maxH)) {
               break;
            }

            waterRun++;
         }

         for (int d = 1; d <= maxReach; d++) {
            int px = eastWest ? cx + d : cx;
            int pz = eastWest ? cz : cz + d;
            if (!snapIsWater(world, cache, px, pz, minH, maxH)) {
               break;
            }

            waterRun++;
         }
      }

      int bankAY = findSolidDryBank(world, cache, cx, cz, eastWest, -1, maxReach, minH, maxH);
      int bankBY = findSolidDryBank(world, cache, cx, cz, eastWest, 1, maxReach, minH, maxH);
      if (bankAY == Integer.MIN_VALUE || bankBY == Integer.MIN_VALUE) {
         return false;
      } else {
         return skyBridge
            ? waterRun >= 5 || bankAY - centerGy >= 3 && bankBY - centerGy >= 3
            : waterRun >= 3 || bankAY - centerGy >= 3 && bankBY - centerGy >= 3;
      }
   }

   public static boolean hasRealValley(World world, Map<Long, ChunkSnapshot> cache, int cx, int cz, boolean eastWest) {
      int minH = world.getMinHeight() + 1;
      int maxH = world.getMaxHeight() - 2;
      if (snapAt(world, cache, cx, cz) == null) {
         return false;
      } else {
         int centerGy = snapGroundY(world, cache, cx, cz, minH, maxH, 64);
         boolean centerWater = snapIsWater(world, cache, cx, cz, minH, maxH);
         int bankAY = findSolidDryBank(world, cache, cx, cz, eastWest, -1, 18, minH, maxH);
         int bankBY = findSolidDryBank(world, cache, cx, cz, eastWest, 1, 18, minH, maxH);
         if (bankAY == Integer.MIN_VALUE || bankBY == Integer.MIN_VALUE) {
            return false;
         } else {
            return centerWater
               ? bankAY >= centerGy && bankBY >= centerGy && Math.max(bankAY, bankBY) >= centerGy + 1
               : bankAY >= centerGy + 2 && bankBY >= centerGy + 2;
         }
      }
   }

   public static final int MOUNTAIN_SPAN = 12;
   public static final int MOUNTAIN_MIN_RISE = 8;
   public static final int MOUNTAIN_FLANK = 6;
   public static final int MOUNTAIN_FLANK_MIN_RISE = 5;

   public static boolean isMountainProfile(int[] axis, int[] flankHigh) {
      if (axis == null || axis.length < 2 * MOUNTAIN_SPAN + 1 || flankHigh == null || flankHigh.length < 2) {
         return false;
      }

      int lowIdx = axis[axis.length - 1] >= axis[0] ? 0 : axis.length - 1;
      int highIdx = axis.length - 1 - lowIdx;
      int low = axis[lowIdx];
      int high = axis[highIdx];
      if (high - low < MOUNTAIN_MIN_RISE) {
         return false;
      }

      int midIdx = axis.length / 2;
      int mid = axis[midIdx];
      if (mid - low < 2) {
         return false;
      }

      int step = lowIdx == 0 ? 1 : -1;
      for (int i = 1; i <= highIdx; i++) {
         int prev = axis[lowIdx + step * (i - 1)];
         int cur = axis[lowIdx + step * i];
         if (cur < prev - 1) {
            return false;
         }
      }

      return flankHigh[0] - low >= MOUNTAIN_FLANK_MIN_RISE && flankHigh[1] - low >= MOUNTAIN_FLANK_MIN_RISE;
   }

   public static boolean hasRealSlope(World world, Map<Long, ChunkSnapshot> cache, int cx, int cz, boolean eastWest) {
      int minH = world.getMinHeight() + 1;
      int maxH = world.getMaxHeight() - 2;
      if (snapAt(world, cache, cx, cz) == null) {
         return false;
      }

      int samples = 2 * MOUNTAIN_SPAN + 1;
      int[] axis = new int[samples];
      int prev = snapGroundY(world, cache, cx, cz, minH, maxH, 64);

      for (int i = 0; i < samples; i++) {
         int d = -MOUNTAIN_SPAN + i * 2;
         int px = eastWest ? cx + d : cx;
         int pz = eastWest ? cz : cz + d;
         if (snapAt(world, cache, px, pz) == null || snapIsWater(world, cache, px, pz, minH, maxH)) {
            return false;
         }

         int gy = snapGroundY(world, cache, px, pz, minH, maxH, prev);
         if (gy <= minH || gy >= maxH) {
            return false;
         }

         int lx = px & 15;
         int lz = pz & 15;
         ChunkSnapshot endSnap = snapAt(world, cache, px, pz);
         if (endSnap == null || !endSnap.getBlockType(lx, gy - 1, lz).isSolid()) {
            return false;
         }

         axis[i] = gy;
         prev = gy;
      }

      int highIsPos = axis[samples - 1] >= axis[0] ? 1 : -1;
      int highDist = highIsPos * MOUNTAIN_SPAN;
      int highX = eastWest ? cx + highDist : cx;
      int highZ = eastWest ? cz : cz + highDist;
      int[] flankHigh = new int[2];
      int side = 0;

      for (int off : new int[]{-MOUNTAIN_FLANK, MOUNTAIN_FLANK}) {
         int fx = eastWest ? highX : highX + off;
         int fz = eastWest ? highZ + off : highZ;
         if (snapAt(world, cache, fx, fz) == null || snapIsWater(world, cache, fx, fz, minH, maxH)) {
            return false;
         }

         flankHigh[side++] = snapGroundY(world, cache, fx, fz, minH, maxH, axis[samples - 1]);
      }

      return isMountainProfile(axis, flankHigh);
   }

   public static int findSolidDryBank(
      World world, Map<Long, ChunkSnapshot> cache, int cx, int cz, boolean eastWest, int dirSign, int maxReach, int minH, int maxH
   ) {
      int consecutive = 0;
      int firstY = Integer.MIN_VALUE;

      for (int step = 2; step <= maxReach; step++) {
         int d = step * dirSign;
         int px = eastWest ? cx + d : cx;
         int pz = eastWest ? cz : cz + d;
         ChunkSnapshot s = snapAt(world, cache, px, pz);
         if (s == null) {
            return Integer.MIN_VALUE;
         }

         int lx = px & 15;
         int lz = pz & 15;
         int topY = Math.max(minH, Math.min(maxH, s.getHighestBlockYAt(lx, lz)));
         Material top = s.getBlockType(lx, topY, lz);
         if (top != Material.WATER && top != Material.LAVA && top != Material.POWDER_SNOW) {
            int gy = ConstructionService.naturalGroundY(s, lx, lz, minH, maxH);
            if (s.getBlockType(lx, Math.max(minH - 1, gy - 1), lz).isSolid()) {
               if (consecutive == 0) {
                  firstY = gy;
               }

               if (++consecutive >= 2) {
                  return firstY;
               }
               continue;
            }
         }

         consecutive = 0;
         firstY = Integer.MIN_VALUE;
      }

      return Integer.MIN_VALUE;
   }

   public static boolean hasDeepShoreline(World world, Map<Long, ChunkSnapshot> cache, int x, int z, BlockFace facing) {
      int minH = world.getMinHeight() + 1;
      int maxH = world.getMaxHeight() - 2;
      int waterCount = 0;

      for (int step = 1; step <= 6; step++) {
         int px = x + facing.getModX() * step;
         int pz = z + facing.getModZ() * step;
         if (snapIsWater(world, cache, px, pz, minH, maxH)) {
            waterCount++;
         } else if (waterCount > 0) {
            break;
         }
      }

      return waterCount >= 4;
   }

   private static int localSlopeSpread(World world, Map<Long, ChunkSnapshot> cache, int x, int z, int r, int minH, int maxH, int fallback) {
      int min = fallback;
      int max = fallback;
      int[][] pts = new int[][]{{-r, 0}, {r, 0}, {0, -r}, {0, r}, {-r, -r}, {r, r}, {-r, r}, {r, -r}};

      for (int[] p : pts) {
         int gy = snapGroundY(world, cache, x + p[0], z + p[1], minH, maxH, fallback);
         min = Math.min(min, gy);
         max = Math.max(max, gy);
      }

      return max - min;
   }

   private static boolean hasPathNearby(World world, Map<Long, ChunkSnapshot> cache, int x, int z, int r, int minH, int maxH) {
      for (int dx = -r; dx <= r; dx += 2) {
         for (int dz = -r; dz <= r; dz += 2) {
            int px = x + dx;
            int pz = z + dz;
            ChunkSnapshot s = snapAt(world, cache, px, pz);
            if (s != null) {
               int lx = px & 15;
               int lz = pz & 15;
               int gy = ConstructionService.naturalGroundY(s, lx, lz, minH, maxH);
               Material top = s.getBlockType(lx, Math.max(minH, Math.min(maxH, gy)), lz);
               Material below = s.getBlockType(lx, Math.max(minH - 1, Math.min(maxH, gy - 1)), lz);
               if (isPathMat(top) || isPathMat(below)) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   public static boolean roadSiteMeetsTerrain(String blueprint, int slopeSpread, int centerY, int frontY, boolean hasFront) {
      if (!blueprint.equals("road-segment") && !blueprint.equals("paved-road")) {
         return true;
      }

      if (slopeSpread > RoadStandard.MAX_STEP_RISE) {
         return false;
      }

      return !hasFront || !RoadStandard.stepIsSteep(centerY, frontY);
   }

   static boolean isPathMat(Material m) {
      return RoadStandard.isRoadSurface(m);
   }

   private static int countNearbyTrees(World world, Map<Long, ChunkSnapshot> cache, int x, int z, int r, int minH, int maxH) {
      int logs = 0;

      for (int dx = -r; dx <= r; dx += 3) {
         for (int dz = -r; dz <= r; dz += 3) {
            int px = x + dx;
            int pz = z + dz;
            ChunkSnapshot s = snapAt(world, cache, px, pz);
            if (s != null) {
               int lx = px & 15;
               int lz = pz & 15;
               int gy = ConstructionService.naturalGroundY(s, lx, lz, minH, maxH);
               Material m = s.getBlockType(lx, Math.max(minH, Math.min(maxH, gy + 1)), lz);
               if (Tag.LOGS.isTagged(m)) {
                  logs++;
               }
            }
         }
      }

      return logs;
   }

   private static int countNearbyWater(World world, Map<Long, ChunkSnapshot> cache, int x, int z, int r, int minH, int maxH) {
      int water = 0;

      for (int dx = -r; dx <= r; dx += 3) {
         for (int dz = -r; dz <= r; dz += 3) {
            if (snapIsWater(world, cache, x + dx, z + dz, minH, maxH)) {
               water++;
            }
         }
      }

      return water;
   }

   private static ChunkSnapshot snapAt(World world, Map<Long, ChunkSnapshot> cache, int x, int z) {
      int cx = x >> 4;
      int cz = z >> 4;
      if (!world.isChunkLoaded(cx, cz)) {
         return null;
      }

      long ck = (long)cx << 32 | cz & 4294967295L;
      return cache.computeIfAbsent(ck, k -> world.getChunkAt(cx, cz).getChunkSnapshot(true, false, false));
   }

   private static int snapGroundY(World world, Map<Long, ChunkSnapshot> cache, int x, int z, int minH, int maxH, int fallback) {
      ChunkSnapshot s = snapAt(world, cache, x, z);
      return s == null ? fallback : ConstructionService.naturalGroundY(s, x & 15, z & 15, minH, maxH);
   }

   private static boolean snapIsWater(World world, Map<Long, ChunkSnapshot> cache, int x, int z, int minH, int maxH) {
      ChunkSnapshot s = snapAt(world, cache, x, z);
      if (s == null) {
         return false;
      }

      int hy = Math.max(minH, Math.min(maxH, s.getHighestBlockYAt(x & 15, z & 15)));
      return isWaterColumn(s, x & 15, z & 15, hy, minH);
   }

   public static boolean isWaterColumn(ChunkSnapshot snapshot, int lx, int lz, int topY, int minH) {
      int floorY = Math.max(minH, topY - 4);

      for (int y = topY; y >= floorY; y--) {
         Material m = snapshot.getBlockType(lx, y, lz);
         if (m == Material.WATER) {
            return true;
         }

         if (m.isSolid() && m != Material.ICE && m != Material.FROSTED_ICE) {
            return false;
         }
      }

      return false;
   }

   public static boolean pathReachesGoal(int x, int z, int goalX, int goalZ) {
      return PathConnectivity.touches(x, z, goalX, goalZ, 1);
   }

   public static boolean pathCellsAreContiguous(List<int[]> cells) {
      return PathConnectivity.isContinuous(cells);
   }

   public static boolean isPathGround(Material ground) {
      return ground != null && ConstructionService.isNaturalTerrain(ground);
   }

   public static int[][] ringCells(int minX, int minZ, int maxX, int maxZ, int pad) {
      int p = Math.max(0, pad);
      int x0 = minX - p;
      int z0 = minZ - p;
      int x1 = maxX + p;
      int z1 = maxZ + p;
      List<int[]> cells = new ArrayList<>();

      for (int x = x0; x <= x1; x++) {
         for (int z = z0; z <= z1; z++) {
            if (x == x0 || x == x1 || z == z0 || z == z1) {
               cells.add(new int[]{x, z});
            }
         }
      }

      return cells.toArray(new int[0][]);
   }

   public static boolean roadSegmentTouchesRoad(int centerX, int centerZ, int neighborX, int neighborZ) {
      if (centerX == neighborX && centerZ == neighborZ) {
         return false;
      }

      return Math.abs(centerX - neighborX) <= 2 && Math.abs(centerZ - neighborZ) <= 2;
   }

   public static int[] footprintEdgeOutside(int minX, int minZ, int maxX, int maxZ, int x, int z, BlockFace facing) {
      return footprintEdgeOutside(minX, minZ, maxX, maxZ, x, z, facing.getModX(), facing.getModZ());
   }

   public static int[] footprintEdgeOutside(int minX, int minZ, int maxX, int maxZ, int x, int z, int dirX, int dirZ) {
      int px = x;
      int pz = z;
      if (dirX > 0) {
         px = maxX + 1;
      } else if (dirX < 0) {
         px = minX - 1;
      } else if (dirZ > 0) {
         pz = maxZ + 1;
      } else if (dirZ < 0) {
         pz = minZ - 1;
      }

      px = Math.max(minX - 1, Math.min(maxX + 1, px));
      pz = Math.max(minZ - 1, Math.min(maxZ + 1, pz));
      return new int[]{px, pz};
   }

   public static int[] footprintNearEdge(int minX, int minZ, int maxX, int maxZ, int fromX, int fromZ) {
      int gx = Math.max(minX - 1, Math.min(maxX + 1, fromX));
      int gz = Math.max(minZ - 1, Math.min(maxZ + 1, fromZ));
      if (gx >= minX && gx <= maxX && gz >= minZ && gz <= maxZ) {
         int dMinX = Math.abs(fromX - (minX - 1));
         int dMaxX = Math.abs(fromX - (maxX + 1));
         int dMinZ = Math.abs(fromZ - (minZ - 1));
         int dMaxZ = Math.abs(fromZ - (maxZ + 1));
         int best = Math.min(Math.min(dMinX, dMaxX), Math.min(dMinZ, dMaxZ));
         if (best == dMinX) {
            gx = minX - 1;
         } else if (best == dMaxX) {
            gx = maxX + 1;
         } else if (best == dMinZ) {
            gz = minZ - 1;
         } else {
            gz = maxZ + 1;
         }
      }

      return new int[]{gx, gz};
   }

   public enum District {
      CIVIC_CORE,
      MARKET_CRAFT,
      RESIDENTIAL,
      AGRICULTURAL,
      INDUSTRIAL,
      DEFENSE,
      WATERFRONT,
      TERRAIN_SPAN,
      UTILITY_DECOR;
   }
}
