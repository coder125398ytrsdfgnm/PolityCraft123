package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.politycraft.model.BuildFootprint;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GateSiteTest {
   private static final UUID WORLD = UUID.fromString("065bf262-56c1-44d2-b5de-a63d538965e4");

   private static BuildFootprint fp(long id, String blueprint, int minX, int minZ, int maxX, int maxZ) {
      return new BuildFootprint(id, 1L, WORLD, blueprint, minX, minZ, maxX, maxZ, 38, true);
   }

   @Test
   void openFieldHasNoGateAnchor() {
      assertNull(PerimeterWallSites.gateAnchorAt(List.of(), 4991, 3120, false));
      List<BuildFootprint> noWalls = List.of(fp(1, "cottage", 4980, 3110, 4990, 3120), fp(2, "market-stall", 5000, 3110, 5006, 3116));
      assertNull(PerimeterWallSites.gateAnchorAt(noWalls, 4991, 3120, false));
   }

   @Test
   void wallRunMidpointAcceptsCrossingPassage() {
      BuildFootprint northWall = fp(1, "palisade", 4944, 3120, 5039, 3120);
      assertNotNull(PerimeterWallSites.gateAnchorAt(List.of(northWall), 4991, 3120, false));
      BuildFootprint eastWall = fp(2, "palisade", 4639, 3041, 4639, 3118);
      assertNotNull(PerimeterWallSites.gateAnchorAt(List.of(eastWall), 4639, 3079, true));
      BuildFootprint stoneWall = fp(3, "stone-wall", 0, 0, 40, 0);
      assertEquals(3L, PerimeterWallSites.gateAnchorAt(List.of(stoneWall), 20, 0, false).id());
   }

   @Test
   void wallRunRejectsParallelPassage() {
      BuildFootprint northWall = fp(1, "palisade", 4944, 3120, 5039, 3120);
      assertNull(PerimeterWallSites.gateAnchorAt(List.of(northWall), 4991, 3120, true));
      BuildFootprint eastWall = fp(2, "palisade", 4639, 3041, 4639, 3118);
      assertNull(PerimeterWallSites.gateAnchorAt(List.of(eastWall), 4639, 3079, false));
   }

   @Test
   void gateMustSitOnWallMidpoint() {
      BuildFootprint northWall = fp(1, "palisade", 4944, 3120, 5039, 3120);
      assertNull(PerimeterWallSites.gateAnchorAt(List.of(northWall), 4980, 3120, false));
      assertNull(PerimeterWallSites.gateAnchorAt(List.of(northWall), 4991, 3126, false));
   }

   @Test
   void shortWallHasNoGateSlot() {
      BuildFootprint stub = fp(1, "palisade", 10, 0, 20, 0);
      assertNull(PerimeterWallSites.gateAnchorAt(List.of(stub), 15, 0, false));
   }

   @Test
   void baselineMaltbyGatehouseWasRotatedAgainstItsWall() {
      BuildFootprint eastWall = fp(65, "palisade", 4639, 3041, 4639, 3118);
      assertNull(PerimeterWallSites.gateAnchorAt(List.of(eastWall), 4639, 3079, false));
      assertNotNull(PerimeterWallSites.gateAnchorAt(List.of(eastWall), 4639, 3079, true));
   }
}
