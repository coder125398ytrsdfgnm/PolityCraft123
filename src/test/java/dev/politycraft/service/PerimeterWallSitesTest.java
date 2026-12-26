package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.BuildFootprint;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PerimeterWallSitesTest {
   private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-000000000001");
   private static final int[] BOUNDS = new int[]{0, 0, 32, 32};
   private static final int[][] EDGES = new int[][]{{0, 0, 32, 0}, {0, 32, 32, 32}, {0, 1, 0, 31}, {32, 1, 32, 31}};
   private static final int[][] CORNERS = new int[][]{{0, 0}, {32, 0}, {32, 32}, {0, 32}};

   private static BuildFootprint fp(long id, String blueprint, int minX, int minZ, int maxX, int maxZ) {
      return new BuildFootprint(id, 1L, WORLD, blueprint, minX, minZ, maxX, maxZ, 64, false);
   }

   @Test
   void noWallMeansNoGateSlotAndNoCorner() {
      List<BuildFootprint> none = List.of();
      assertFalse(PerimeterWallSites.hasGateSlot(none, EDGES));
      assertFalse(PerimeterWallSites.hasWallCorner(none, CORNERS));
      assertFalse(PerimeterWallSites.wallAtCorner(none, 0, 0));
   }

   @Test
   void gateSlotNeedsARealWallOnThatEdge() {
      List<BuildFootprint> topWall = List.of(fp(1L, "palisade", 0, 0, 32, 0));
      assertTrue(PerimeterWallSites.hasGateSlot(topWall, EDGES));
      assertFalse(PerimeterWallSites.hasGateSlot(topWall, new int[][]{{0, 32, 32, 32}}));
      assertFalse(PerimeterWallSites.wallAtCorner(topWall, 0, 32));
   }

   @Test
   void gateSlotNeedsAnEdgeLongEnoughForTheGatePlan() {
      List<BuildFootprint> shortWall = List.of(fp(1L, "stone-wall", 0, 0, 12, 0));
      assertFalse(PerimeterWallSites.hasGateSlot(shortWall, new int[][]{{0, 0, 12, 0}}));
      assertFalse(PerimeterWallSites.hasGateSlot(shortWall, new int[][]{{0, 0, 14, 0}}));
      List<BuildFootprint> exactWall = List.of(fp(2L, "stone-wall", 0, 0, 14, 0));
      assertTrue(PerimeterWallSites.hasGateSlot(exactWall, new int[][]{{0, 0, 14, 0}}));
   }

   @Test
   void nonWallFootprintsNeverGrantAGateOrCorner() {
      List<BuildFootprint> houses = List.of(fp(1L, "house", 0, 0, 32, 0), fp(2L, "watchtower", 0, 0, 6, 6), fp(3L, "road-segment", 0, 0, 32, 0));
      assertFalse(PerimeterWallSites.hasGateSlot(houses, EDGES));
      assertFalse(PerimeterWallSites.hasWallCorner(houses, CORNERS));
   }

   @Test
   void wallCornerOnlyAtWallEnds() {
      List<BuildFootprint> topWall = List.of(fp(1L, "stone-wall", 0, 0, 32, 0));
      assertTrue(PerimeterWallSites.wallAtCorner(topWall, 0, 0));
      assertTrue(PerimeterWallSites.wallAtCorner(topWall, 32, 0));
      assertFalse(PerimeterWallSites.wallAtCorner(topWall, 32, 32));
      assertFalse(PerimeterWallSites.wallAtCorner(topWall, 0, 32));
      assertFalse(PerimeterWallSites.hasWallCorner(topWall, new int[][]{{32, 32}, {0, 32}}));
      assertTrue(PerimeterWallSites.hasWallCorner(topWall, CORNERS));
   }
}
