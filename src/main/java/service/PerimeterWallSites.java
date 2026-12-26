package dev.politycraft.service;

import dev.politycraft.model.BuildFootprint;
import java.util.List;

public final class PerimeterWallSites {
   public static final int MIN_GATE_EDGE_LENGTH = 14;

   private PerimeterWallSites() {
   }

   public static boolean isWall(BuildFootprint fp) {
      return fp.blueprint().equals("palisade") || fp.blueprint().equals("stone-wall");
   }

   public static boolean hasWallOnEdge(List<BuildFootprint> footprints, int minX, int minZ, int maxX, int maxZ) {
      for (BuildFootprint fp : footprints) {
         if (isWall(fp) && fp.minX() == minX && fp.maxX() == maxX && fp.minZ() == minZ && fp.maxZ() == maxZ) {
            return true;
         }
      }

      return false;
   }

   public static boolean hasGateSlot(List<BuildFootprint> footprints, int[][] edges) {
      for (int[] edge : edges) {
         int len = Math.max(edge[2] - edge[0], edge[3] - edge[1]);
         if (len >= MIN_GATE_EDGE_LENGTH
            && hasWallOnEdge(footprints, Math.min(edge[0], edge[2]), Math.min(edge[1], edge[3]), Math.max(edge[0], edge[2]), Math.max(edge[1], edge[3]))) {
            return true;
         }
      }

      return false;
   }

   public static BuildFootprint gateAnchorAt(List<BuildFootprint> footprints, int centerX, int centerZ, boolean passageAlongX) {
      if (footprints == null) {
         return null;
      }

      for (BuildFootprint fp : footprints) {
         if (!isWall(fp)) {
            continue;
         }

         int spanX = fp.maxX() - fp.minX();
         int spanZ = fp.maxZ() - fp.minZ();
         if (Math.max(spanX, spanZ) < MIN_GATE_EDGE_LENGTH) {
            continue;
         }

         boolean wallAlongX = spanX >= spanZ;
         if (wallAlongX == passageAlongX) {
            continue;
         }

         if (fp.centerX() == centerX && fp.centerZ() == centerZ) {
            return fp;
         }
      }

      return null;
   }

   public static boolean wallAtCorner(List<BuildFootprint> footprints, int x, int z) {
      for (BuildFootprint fp : footprints) {
         if (isWall(fp) && fp.containsXZ(x, z, 0)) {
            return true;
         }
      }

      return false;
   }

   public static boolean hasWallCorner(List<BuildFootprint> footprints, int[][] corners) {
      for (int[] corner : corners) {
         if (wallAtCorner(footprints, corner[0], corner[1])) {
            return true;
         }
      }

      return false;
   }
}
