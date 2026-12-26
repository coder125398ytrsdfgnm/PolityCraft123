package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NameCatalogTest {
   @Test
   void pickVillageNameIsDeterministicForTheSameSeed() {
      assertEquals(NameCatalog.pickVillageName(7, null), NameCatalog.pickVillageName(7, Set.of()));
      assertEquals(NameCatalog.pickVillageName(0, null), NameCatalog.pickVillageName(0, null));
      assertNotNull(NameCatalog.pickVillageName(-3, null));
      assertFalse(NameCatalog.pickVillageName(123, null).isBlank());
   }

   @Test
   void pickVillageNameAvoidsATakenNameAndIsCaseInsensitive() {
      String base = NameCatalog.pickVillageName(0, null);
      String alternative = NameCatalog.pickVillageName(0, Set.of(base.toLowerCase()));
      assertNotEquals(base, alternative);
      assertFalse(alternative.equalsIgnoreCase(base));
   }

   @Test
   void personNamesAreDeterministicForTheSameUuid() {
      UUID id = UUID.fromString("6f1d2c34-5a6b-4c7d-8e9f-0a1b2c3d4e5f");
      assertEquals(NameCatalog.pickFirstName(id), NameCatalog.pickFirstName(id));
      assertEquals(NameCatalog.pickLastName(id), NameCatalog.pickLastName(id));
      assertFalse(NameCatalog.pickFirstName(id).isBlank());
      assertFalse(NameCatalog.pickLastName(id).isBlank());
      assertFalse(NameCatalog.pickFirstName(null).isBlank());
      assertFalse(NameCatalog.pickLastName(null).isBlank());
   }

   @Test
   void composeNameTrimsAndFallsBackOnBlankParts() {
      assertEquals("Ada Smith", NameCatalog.composeName("  Ada ", " Smith "));
      String onlyFirst = NameCatalog.composeName("Ada", " ");
      assertTrue(onlyFirst.startsWith("Ada "));
      String onlyLast = NameCatalog.composeName(null, "Smith");
      assertTrue(onlyLast.endsWith(" Smith"));
      assertEquals(NameCatalog.composeName(null, null), NameCatalog.composeName("", ""));
      assertFalse(NameCatalog.composeName(null, null).isBlank());
   }

   @Test
   void extractLastNameReadsTheTrailingWord() {
      assertEquals("Smith", NameCatalog.extractLastName("Ada Smith"));
      assertEquals("Smith", NameCatalog.extractLastName("  Ada   Maria  Smith "));
      assertEquals("Ada", NameCatalog.extractLastName("Ada"));
      assertEquals("", NameCatalog.extractLastName(null));
      assertEquals("", NameCatalog.extractLastName("   "));
   }

   @Test
   void replaceLastNameKeepsGivenNamesAndHandlesMissingInput() {
      assertEquals("Ada Jones", NameCatalog.replaceLastName("Ada Smith", "Jones"));
      assertEquals("Ada Maria Jones", NameCatalog.replaceLastName("Ada Maria Smith", "Jones"));
      assertEquals("Ada Jones", NameCatalog.replaceLastName("Ada", "Jones"));
      String fromNull = NameCatalog.replaceLastName(null, " Jones ");
      assertTrue(fromNull.endsWith(" Jones"));
      assertFalse(fromNull.startsWith(" "));
      assertEquals("Ada Smith", NameCatalog.replaceLastName("  Ada Smith ", "  "));
      assertEquals("", NameCatalog.replaceLastName(null, ""));
   }

   @Test
   void leaderNamePrefixesTheTitleAndVillagerNameDoesNot() {
      UUID id = UUID.fromString("0d1e2f30-4152-6374-8596-a7b8c9d0e1f2");
      assertTrue(NameCatalog.pickLeaderName("Mayor", id).startsWith("Mayor "));
      assertEquals(NameCatalog.pickVillagerName(id), NameCatalog.pickLeaderName(null, id));
      assertEquals(NameCatalog.pickVillagerName(id), NameCatalog.pickLeaderName("  ", id));
   }

   @Test
   void legacyHexNamesAreDetected() {
      assertTrue(NameCatalog.isLegacyHexName(null));
      assertTrue(NameCatalog.isLegacyHexName("  "));
      assertTrue(NameCatalog.isLegacyHexName("Council"));
      assertTrue(NameCatalog.isLegacyHexName("Villager a1b2"));
      assertFalse(NameCatalog.isLegacyHexName("Ada Smith"));
      assertFalse(NameCatalog.isLegacyHexName("Brinewell"));
   }
}
