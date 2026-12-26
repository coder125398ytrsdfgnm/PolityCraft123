package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.HomeRecord;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BedClaimRulesTest {
   private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
   private static final UUID OTHER_WORLD = UUID.fromString("00000000-0000-0000-0000-0000000000bb");

   private static HomeRecord home(long id, UUID worldId, int minX, int minZ, int maxX, int maxZ, int baseY) {
      return new HomeRecord(id, 7L, worldId, minX, minZ, maxX, maxZ, baseY, minX, baseY, minZ, maxX, baseY, maxZ, null, false);
   }

   @Test
   void twoBedsInsideTheSameHouseShareABuilding() {
      HomeRecord a = home(1L, WORLD, 0, 0, 6, 6, 64);
      HomeRecord b = home(2L, WORLD, 0, 0, 6, 6, 65);
      assertTrue(VanillaVillageScanner.sameBuilding(a, b));
   }

   @Test
   void adjacentHouseFootprintsWithinOneBlockShareABuilding() {
      HomeRecord a = home(1L, WORLD, 0, 0, 6, 6, 64);
      HomeRecord b = home(2L, WORLD, 7, 0, 13, 6, 64);
      assertTrue(VanillaVillageScanner.sameBuilding(a, b));
      HomeRecord oneBlockGap = home(3L, WORLD, 8, 0, 14, 6, 64);
      assertTrue(VanillaVillageScanner.sameBuilding(a, oneBlockGap));
      HomeRecord far = home(4L, WORLD, 9, 0, 15, 6, 64);
      assertFalse(VanillaVillageScanner.sameBuilding(a, far));
   }

   @Test
   void differentWorldOrHeightAboveFourDoesNotShareABuilding() {
      HomeRecord a = home(1L, WORLD, 0, 0, 6, 6, 64);
      HomeRecord otherWorld = home(2L, OTHER_WORLD, 0, 0, 6, 6, 64);
      HomeRecord higher = home(3L, WORLD, 0, 0, 6, 6, 69);
      HomeRecord fourHigher = home(4L, WORLD, 0, 0, 6, 6, 68);
      assertFalse(VanillaVillageScanner.sameBuilding(a, otherWorld));
      assertFalse(VanillaVillageScanner.sameBuilding(a, higher));
      assertTrue(VanillaVillageScanner.sameBuilding(a, fourHigher));
   }

   @Test
   void nullHomesNeverShareABuilding() {
      HomeRecord a = home(1L, WORLD, 0, 0, 6, 6, 64);
      assertFalse(VanillaVillageScanner.sameBuilding(a, null));
      assertFalse(VanillaVillageScanner.sameBuilding(null, a));
      assertFalse(VanillaVillageScanner.sameBuilding(null, null));
   }
}
