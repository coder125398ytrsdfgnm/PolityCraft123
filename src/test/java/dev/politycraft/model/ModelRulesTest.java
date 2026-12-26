package dev.politycraft.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ModelRulesTest {
   @Test
   void rulerTraitConflictsAreSymmetricForEveryPair() {
      for (RulerTrait a : RulerTrait.values()) {
         assertTrue(a.conflictsWith(null), a + " conflicts with null");
         for (RulerTrait b : RulerTrait.values()) {
            assertEquals(a.conflictsWith(b), b.conflictsWith(a), a + " vs " + b);
         }
      }
      assertTrue(RulerTrait.AUTHORITARIAN.conflictsWith(RulerTrait.KIND));
      assertTrue(RulerTrait.REFORMER.conflictsWith(RulerTrait.TRADITIONALIST));
      assertTrue(RulerTrait.TRADE_MEGALOMANIAC.conflictsWith(RulerTrait.FRUGAL));
      assertFalse(RulerTrait.FAST_BUILDER.conflictsWith(RulerTrait.ORGANIZER));
      assertFalse(RulerTrait.FAST_BUILDER.conflictsWith(RulerTrait.PIOUS));
   }

   @Test
   void rulerTraitCombinationsEnforceSizeUniquenessAndConflicts() {
      assertFalse(RulerTrait.isValidCombination(List.of()));
      assertFalse(RulerTrait.isValidCombination(null));
      assertTrue(RulerTrait.isValidCombination(List.of(RulerTrait.FAST_BUILDER, RulerTrait.ORGANIZER, RulerTrait.PIOUS)));
      assertFalse(RulerTrait.isValidCombination(List.of(RulerTrait.AUTHORITARIAN, RulerTrait.KIND)));
      assertFalse(RulerTrait.isValidCombination(List.of(RulerTrait.PIOUS, RulerTrait.PIOUS)));
      assertFalse(RulerTrait.isValidCombination(List.of(RulerTrait.FAST_BUILDER, RulerTrait.ORGANIZER, RulerTrait.PIOUS, RulerTrait.KIND)));
   }

   @Test
   void rulerTraitCsvRoundTripsAndDropsInvalidEntries() {
      assertEquals("TRADITIONALIST", RulerTrait.toCsv(null));
      assertEquals("TRADITIONALIST", RulerTrait.toCsv(List.of()));
      assertEquals("KIND,REFORMER", RulerTrait.toCsv(List.of(RulerTrait.KIND, RulerTrait.REFORMER)));
      assertEquals(List.of(RulerTrait.TRADITIONALIST), RulerTrait.parseCsv(null));
      assertEquals(List.of(RulerTrait.TRADITIONALIST), RulerTrait.parseCsv("  "));
      assertEquals(List.of(RulerTrait.KIND, RulerTrait.REFORMER), RulerTrait.parseCsv("kind, reformer, bogus"));
      assertEquals(List.of(RulerTrait.AUTHORITARIAN), RulerTrait.parseCsv("AUTHORITARIAN,KIND"));
      assertEquals(List.of(RulerTrait.PIOUS), RulerTrait.parseCsv("PIOUS,pious"));
      assertEquals(List.of(RulerTrait.FAST_BUILDER, RulerTrait.ORGANIZER, RulerTrait.PIOUS), RulerTrait.parseCsv(RulerTrait.toCsv(List.of(RulerTrait.FAST_BUILDER, RulerTrait.ORGANIZER, RulerTrait.PIOUS))));
   }

   @Test
   void rulerTraitRollIsDeterministicAndAlwaysValid() {
      for (Faction faction : Faction.values()) {
         for (long seed = -5; seed < 15; seed++) {
            List<RulerTrait> first = RulerTrait.rollTraits(seed, faction);
            List<RulerTrait> second = RulerTrait.rollTraits(seed, faction);
            assertEquals(first, second, faction + " seed " + seed);
            assertFalse(first.isEmpty());
            assertTrue(first.size() <= 3);
            assertTrue(RulerTrait.isValidCombination(first), faction + " seed " + seed + " -> " + first);
         }
      }
   }

   @Test
   void governmentFromStringFallsBackToCouncil() {
      assertEquals(Government.REPUBLIC, Government.fromString("republic"));
      assertEquals(Government.REPUBLIC, Government.fromString("  RepUblic "));
      assertEquals(Government.COUNCIL, Government.fromString("no-such-form"));
      assertEquals(Government.COUNCIL, Government.fromString(null));
      assertEquals(Government.COUNCIL, Government.fromString(" "));
      for (Government government : Government.values()) {
         assertEquals(government, Government.fromString(government.name()));
         assertFalse(government.displayName().isBlank(), government + " displayName");
      }
   }

   @Test
   void factionStateInitialWeightsAndDominance() {
      FactionState initial = FactionState.initial(7L);
      assertEquals(7L, initial.polityId());
      assertEquals(50, initial.weight(Faction.CIVIC_COUNCIL));
      assertEquals(30, initial.weight(Faction.MERCHANT_COMPACT));
      assertEquals(20, initial.weight(Faction.IRON_WARDENS));
      assertEquals(Faction.CIVIC_COUNCIL, initial.dominant());
      assertEquals("STANDARD", initial.taxLevel());
      assertTrue(initial.tradeOpen());
      assertEquals(Faction.MERCHANT_COMPACT, new FactionState(1L, 10, 50, 50, "LOW", false, "OFFENSIVE", "MILITARY").dominant());
      assertEquals(Faction.IRON_WARDENS, new FactionState(1L, 10, 10, 50, "LOW", false, "OFFENSIVE", "MILITARY").dominant());
   }

   @Test
   void factionStateNormalizedAlwaysSumsToOneHundredWithFloorFive() {
      FactionState base = FactionState.initial(1L);
      int[][] inputs = {{50, 30, 20}, {0, 0, 0}, {100, 1, 1}, {1, 1, 1000}, {1000, 1000, 1000}, {95, 3, 2}};
      for (int[] input : inputs) {
         FactionState normalized = base.normalized(input[0], input[1], input[2]);
         int sum = normalized.civicCouncil() + normalized.merchantCompact() + normalized.ironWardens();
         assertEquals(100, sum, input[0] + "/" + input[1] + "/" + input[2]);
         assertTrue(normalized.civicCouncil() >= 5, "civic floor");
         assertTrue(normalized.merchantCompact() >= 5, "merchant floor");
         assertTrue(normalized.ironWardens() >= 5, "wardens floor");
      }
      assertEquals(50, base.normalized(50, 30, 20).civicCouncil());
      assertEquals(30, base.normalized(50, 30, 20).merchantCompact());
      assertEquals(20, base.normalized(50, 30, 20).ironWardens());
   }

   @Test
   void factionStateTaxLevelThresholdsAndDecrees() {
      assertEquals("HIGH", FactionState.taxLevelFor(15));
      assertEquals("HIGH", FactionState.taxLevelFor(40));
      assertEquals("LOW", FactionState.taxLevelFor(7));
      assertEquals("LOW", FactionState.taxLevelFor(0));
      assertEquals("STANDARD", FactionState.taxLevelFor(8));
      assertEquals("STANDARD", FactionState.taxLevelFor(14));
      FactionState decreed = FactionState.initial(3L).withDecrees("HIGH", false, "OFFENSIVE", "MILITARY");
      assertEquals(50, decreed.civicCouncil());
      assertEquals(30, decreed.merchantCompact());
      assertEquals("HIGH", decreed.taxLevel());
      assertFalse(decreed.tradeOpen());
      assertEquals("OFFENSIVE", decreed.warPosture());
      assertEquals("MILITARY", decreed.buildFocus());
   }

   @Test
   void heraldryKeyNormalisationDefaultsToCross() {
      assertEquals("cross", Heraldry.normalizeKey(null));
      assertEquals("cross", Heraldry.normalizeKey("  "));
      assertEquals("creeper", Heraldry.normalizeKey("minecraft:creeper"));
      assertEquals("stripe", Heraldry.normalizeKey("  STRIPE "));
   }

   @Test
   void heraldryFromNamesAppliesFallbacksAndBuildsSignature() {
      Heraldry named = Heraldry.fromNames("red", null, "chest", "blue", "minecraft:creeper");
      assertEquals("RED", named.field().name());
      assertEquals("BLUE", named.charge().name());
      assertEquals("chest", named.trimPatternKey());
      assertEquals("creeper", named.patternKey());
      assertNotEquals(named.field(), named.trimColor());
      assertNotEquals(named.charge(), named.trimColor());
      assertEquals(named.field().name() + ":" + named.trimColor().name() + ":" + named.trimPatternKey() + ":" + named.charge().name() + ":" + named.patternKey(), named.signature());

      Heraldry shortForm = Heraldry.fromNames("nonsense", "blue", "stripe");
      assertEquals("BLUE", shortForm.field().name());
      assertEquals("BLUE", shortForm.charge().name());
      assertEquals("border", shortForm.trimPatternKey());
      assertEquals("stripe", shortForm.patternKey());
   }

   @Test
   void heraldryGenerationIsDeterministicAndRespectsUniqueness() {
      Heraldry first = Heraldry.generate(42L);
      assertEquals(first.signature(), Heraldry.generate(42L).signature());
      assertNotEquals(first.field(), first.trimColor());
      assertNotEquals(first.field(), first.charge());
      assertNotEquals(first.trimColor(), first.charge());
      Heraldry next = Heraldry.generateUnique(42L, Set.of(first.signature()));
      assertNotEquals(first.signature(), next.signature());
      assertTrue(Heraldry.generateUnique(42L, Set.of()).signature().equals(first.signature()));
   }

   @Test
   void heraldryCoupSwapsFieldAndCharge() {
      Heraldry origin = new Heraldry(org.bukkit.DyeColor.RED, org.bukkit.DyeColor.BLUE, "stripe");
      Heraldry swapped = origin.swappedForCoup();
      assertEquals(origin.charge(), swapped.field());
      assertEquals(origin.field(), swapped.trimColor());
      assertEquals(origin.trimColor(), swapped.charge());
      assertEquals(origin.trimPatternKey(), swapped.trimPatternKey());
      assertEquals(origin.patternKey(), swapped.patternKey());
   }

   @Test
   void containerRoleMarketResourceAndAcceptance() {
      assertFalse(ContainerRole.GRANARY.isMarket());
      assertTrue(ContainerRole.MARKET.isMarket());
      assertTrue(ContainerRole.MARKET_IRON.isMarket());
      assertNull(ContainerRole.MARKET.marketResource());
      assertEquals("food", ContainerRole.MARKET_FOOD.marketResource());
      assertEquals("wood", ContainerRole.MARKET_WOOD.marketResource());
      assertEquals("stone", ContainerRole.MARKET_STONE.marketResource());
      assertEquals("iron", ContainerRole.MARKET_IRON.marketResource());
      assertTrue(ContainerRole.GRANARY.accepts("food"));
      assertFalse(ContainerRole.GRANARY.accepts("wood"));
      assertTrue(ContainerRole.WAREHOUSE.accepts("iron"));
      assertTrue(ContainerRole.MARKET.accepts("anything"));
      assertTrue(ContainerRole.MARKET_STONE.accepts("stone"));
      assertFalse(ContainerRole.MARKET_STONE.accepts("wood"));
   }

   private static WarState war(int first, int second, int attacker, int defender) {
      return new WarState(first, second, attacker, defender, 0, 0, 0, 0, 0, 1L, 0L);
   }

   @Test
   void warStateOrdersPairAndSwapsCasualtiesWithIt() {
      WarState unordered = new WarState(5, 3, 5, 3, 0, 1, 2, 0, 0, 1L, 0L);
      assertEquals(3, unordered.firstPolityId());
      assertEquals(5, unordered.secondPolityId());
      assertEquals(2, unordered.firstCasualties());
      assertEquals(1, unordered.secondCasualties());
   }

   @Test
   void warStateScoreIsSignedByAttackerAndClamped() {
      WarState war = war(1, 2, 1, 2);
      assertEquals(10, war.addScore(1, 10).warScore());
      assertEquals(1, war.addScore(1, 10).leadingSide());
      assertEquals(-10, war.addScore(2, 10).warScore());
      assertEquals(2, war.addScore(2, 10).leadingSide());
      assertEquals(-4, war.addScore(2, 4).warScore());
      assertEquals(4, war.addScore(1, 4).warScore());
      assertEquals(-1L, war.addScore(1, 10).addScore(2, 10).leadingSide());
      assertEquals(200, war.addScore(1, 500).warScore());
      assertEquals(-200, war.addScore(2, 500).warScore());
      assertEquals(200, war.addScore(1, 195).addScore(1, 50).warScore());
      assertEquals(195, war.addScore(1, 195).warScore());
   }

   @Test
   void warStateCasualtiesBreachesAndLeadingSideFollowPolityIds() {
      WarState war = war(1, 2, 2, 1);
      WarState after = war.addCasualty(1).addCasualty(1).addCasualty(2).addBreach();
      assertEquals(2, after.firstCasualties());
      assertEquals(1, after.secondCasualties());
      assertEquals(1, after.breachedBlocks());
      assertEquals(0, after.warScore());
      assertEquals(-1L, after.leadingSide());
   }

   private static RulerTrait firstCompatibleWith(RulerTrait base) {
      for (RulerTrait candidate : RulerTrait.values()) {
         if (candidate != base && !base.conflictsWith(candidate)) {
            return candidate;
         }
      }
      throw new IllegalStateException("no compatible trait for " + base);
   }

   @Test
   void citizenTraitDeterministicBuckets() {
      assertEquals(CitizenTrait.LAWFUL, CitizenTrait.pickDeterministic(0L));
      assertEquals(CitizenTrait.LAWFUL, CitizenTrait.pickDeterministic(3L));
      assertEquals(CitizenTrait.SHREWD, CitizenTrait.pickDeterministic(4L));
      assertEquals(CitizenTrait.SHREWD, CitizenTrait.pickDeterministic(6L));
      assertEquals(CitizenTrait.HOTHEAD, CitizenTrait.pickDeterministic(7L));
      assertEquals(CitizenTrait.HOTHEAD, CitizenTrait.pickDeterministic(8L));
      assertEquals(CitizenTrait.RECKLESS, CitizenTrait.pickDeterministic(9L));
      assertEquals(CitizenTrait.RECKLESS, CitizenTrait.pickDeterministic(-1L));
   }

   @Test
   void citizenTraitParsingGrudgeAndManslaughterRules() {
      assertEquals(CitizenTrait.HOTHEAD, CitizenTrait.fromString(" hothead "));
      assertNull(CitizenTrait.fromString("bogus"));
      assertNull(CitizenTrait.fromString(null));
      assertEquals(0, CitizenTrait.LAWFUL.grudgeAfterSentence(9, 5));
      assertEquals(6, CitizenTrait.RECKLESS.grudgeAfterSentence(3, 2));
      assertEquals(5, CitizenTrait.RECKLESS.grudgeAfterSentence(3, 1));
      assertEquals(10, CitizenTrait.RECKLESS.grudgeAfterSentence(9, 3));
      assertEquals(1, CitizenTrait.HOTHEAD.grudgeAfterSentence(0, 0));
      assertTrue(CitizenTrait.RECKLESS.allowsManslaughter(4));
      assertFalse(CitizenTrait.RECKLESS.allowsManslaughter(3));
      assertTrue(CitizenTrait.HOTHEAD.allowsManslaughter(4));
      assertFalse(CitizenTrait.HOTHEAD.allowsManslaughter(3));
      assertFalse(CitizenTrait.SHREWD.allowsManslaughter(10));
   }

   @Test
   void structureKindFlagsMatchTheirDefaults() {
      for (StructureKind kind : StructureKind.values()) {
         assertTrue(kind.defaultIntegrity() > 0, kind + " integrity");
         assertTrue(kind.repairPriority() > 0, kind + " priority");
      }
      assertTrue(StructureKind.WALL.isDefensive());
      assertTrue(StructureKind.GATE.isDefensive());
      assertTrue(StructureKind.TOWER.isDefensive());
      assertFalse(StructureKind.HOUSE.isDefensive());
      assertTrue(StructureKind.GATE.isBreachable());
      assertTrue(StructureKind.WALL.isBreachable());
      assertFalse(StructureKind.BANNER.isBreachable());
      assertEquals(8, StructureKind.WALL.repairPriority());
      assertEquals(2, StructureKind.ROAD.repairPriority());
   }

   @Test
   void enumLookupsRoundTripIds() {
      for (RoleType role : RoleType.values()) {
         assertEquals(role, RoleType.fromId(role.id()));
         assertFalse(role.label().isBlank());
      }
      assertNull(RoleType.fromId("no-such-role"));
      assertTrue(RoleType.GUARD.isCombat());
      assertTrue(RoleType.MILITIA.isCombat());
      assertTrue(RoleType.HORSE_GUARD.isCombat());
      assertFalse(RoleType.FARMER.isCombat());
      assertTrue(RoleType.FARMER.isProducer());
      assertTrue(RoleType.MINER.isProducer());
      assertFalse(RoleType.GUARD.isProducer());
   }
}
