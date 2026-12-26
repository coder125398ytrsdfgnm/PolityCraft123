package dev.politycraft.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class StrataBridgeTest {
   @Test
   void farmBlueprintsAreClassifiedAsFarmland() {
      assertEquals('F', StrataBridge.claimKind("farm-plot"));
      assertEquals('F', StrataBridge.claimKind("apiary-garden"));
   }

   @Test
   void nonFarmBlueprintsAreStructures() {
      assertEquals('S', StrataBridge.claimKind("cottage"));
      assertEquals('S', StrataBridge.claimKind("market"));
      assertEquals('S', StrataBridge.claimKind("gatehouse"));
      assertEquals('S', StrataBridge.claimKind(null));
      assertEquals('S', StrataBridge.claimKind("wheat-field"));
   }

   @Test
   void tokenReplacesWhitespaceAndFallsBackForBlank() {
      assertEquals("White_Ford", StrataBridge.token("  White Ford  "));
      assertEquals("White_Ford_keep", StrataBridge.token("White   Ford\tkeep"));
      assertEquals("unknown", StrataBridge.token(null));
      assertEquals("unknown", StrataBridge.token("   "));
   }
}
