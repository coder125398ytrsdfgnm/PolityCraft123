package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.Faction;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.RulerTrait;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VillagerRulesTest {

   private static Leadership leader(RulerTrait... traits) {
      return new Leadership(1L, UUID.randomUUID(), "Test", Faction.CIVIC_COUNCIL, 0L, 0L, List.of(traits));
   }

   @Test
   void roleTypeRoundTripAndFlags() {
      for (RoleType role : RoleType.values()) {
         assertEquals(role, RoleType.fromId(role.id()));
      }
      assertNull(RoleType.fromId("unknown"));
      assertNull(RoleType.fromId(null));
   }

   @Test
   void combatAndProducerRoles() {
      assertTrue(RoleType.MILITIA.isCombat());
      assertTrue(RoleType.GUARD.isCombat());
      assertTrue(RoleType.HORSE_GUARD.isCombat());
      assertFalse(RoleType.BUILDER.isCombat());
      assertTrue(RoleType.FARMER.isProducer());
      assertTrue(RoleType.LUMBERJACK.isProducer());
      assertTrue(RoleType.MINER.isProducer());
      assertTrue(RoleType.SMITH.isProducer());
      assertFalse(RoleType.HAULER.isProducer());
      assertFalse(RoleType.BUILDER.isProducer());
   }

   @Test
   void quotasEmptyTownIsEmpty() {
      assertTrue(RoleAllocator.computeQuotas(0, 0, 0, 0, 0, 0, 0, false, true).isEmpty());
   }

   @Test
   void quotasSingleResidentIsMagistrateOnly() {
      Map<RoleType, Integer> q = RoleAllocator.computeQuotas(1, 0, 0, 0, 0, 0, 0, false, true);
      assertEquals(Map.of(RoleType.MAGISTRATE, 1), q);
   }

   @Test
   void quotasTwoResidentsProduceInsteadOfIdleBuilder() {
      Map<RoleType, Integer> q = RoleAllocator.computeQuotas(2, 0, 0, 0, 0, 0, 0, false, true);
      assertEquals(1, q.get(RoleType.MAGISTRATE));
      assertEquals(1, q.get(RoleType.FARMER));
      assertEquals(null, q.get(RoleType.BUILDER));
      assertEquals(2, q.values().stream().mapToInt(Integer::intValue).sum());
   }

   @Test
   void quotasAlwaysSumToResidents() {
      for (int pop = 1; pop <= 40; pop++) {
         for (boolean atWar : new boolean[]{false, true}) {
            for (boolean tradeOpen : new boolean[]{false, true}) {
               Map<RoleType, Integer> q = RoleAllocator.computeQuotas(pop, 0, 0, 0, 0, 2, 1, atWar, tradeOpen);
               int sum = q.values().stream().mapToInt(Integer::intValue).sum();
               assertEquals(pop, sum, "pop=" + pop + " war=" + atWar + " trade=" + tradeOpen);
               assertEquals(1, q.getOrDefault(RoleType.MAGISTRATE, 0), "pop=" + pop);
            }
         }
      }
   }

   @Test
   void quotasStockDrivesSpecialists() {
      Map<RoleType, Integer> dry = RoleAllocator.computeQuotas(10, 100, 100, 100, 100, 0, 0, false, true);
      assertEquals(0, dry.getOrDefault(RoleType.MINER, 0));
      assertEquals(0, dry.getOrDefault(RoleType.SMITH, 0));
      assertEquals(0, dry.getOrDefault(RoleType.LUMBERJACK, 0));
      assertTrue(dry.getOrDefault(RoleType.HAULER, 0) >= 1);

      Map<RoleType, Integer> bare = RoleAllocator.computeQuotas(10, 0, 0, 0, 0, 0, 0, false, true);
      assertTrue(bare.getOrDefault(RoleType.LUMBERJACK, 0) >= 1);
      assertTrue(bare.getOrDefault(RoleType.MINER, 0) >= 1);
   }

   @Test
   void quotasWarAddsMilitiaAndSuppressesCouriers() {
      Map<RoleType, Integer> peace = RoleAllocator.computeQuotas(12, 100, 100, 100, 100, 0, 0, false, true);
      Map<RoleType, Integer> war = RoleAllocator.computeQuotas(12, 100, 100, 100, 100, 0, 0, true, true);
      assertTrue(war.getOrDefault(RoleType.MILITIA, 0) > peace.getOrDefault(RoleType.MILITIA, 0));
      assertTrue(peace.getOrDefault(RoleType.COURIER, 0) >= 1);
      assertEquals(0, war.getOrDefault(RoleType.COURIER, 0));
   }

   @Test
   void quotasBuilderTraitRaisesBuildersAtScale() {
      Map<RoleType, Integer> plain = RoleAllocator.computeQuotas(10, 100, 100, 100, 100, 1, 0, false, true);
      Map<RoleType, Integer> fast = RoleAllocator.computeQuotas(10, 100, 100, 100, 100, 1, 0, false, true, leader(RulerTrait.FAST_BUILDER));
      assertEquals(2, plain.get(RoleType.BUILDER));
      assertEquals(3, fast.get(RoleType.BUILDER));
   }

   @Test
   void quotasIdleSmallTownKeepsNoBuilderUntilEightResidents() {
      Map<RoleType, Integer> small = RoleAllocator.computeQuotas(6, 100, 100, 100, 100, 0, 0, false, true);
      assertEquals(null, small.get(RoleType.BUILDER));

      Map<RoleType, Integer> large = RoleAllocator.computeQuotas(8, 100, 100, 100, 100, 0, 0, false, true);
      assertEquals(1, large.get(RoleType.BUILDER));

      Map<RoleType, Integer> working = RoleAllocator.computeQuotas(6, 100, 100, 100, 100, 1, 0, false, true);
      assertEquals(1, working.get(RoleType.BUILDER));
   }

   @Test
   void migrantGates() {
      assertFalse(MigrationService.canAcceptMigrant(4, 10, 100, 100, false, true));
      assertFalse(MigrationService.canAcceptMigrant(4, 10, 100, 100, true, false));
      assertFalse(MigrationService.canAcceptMigrant(10, 10, 100, 100, false, false));
      assertFalse(MigrationService.canAcceptMigrant(4, 10, 100, 15, false, false));
      assertTrue(MigrationService.canAcceptMigrant(2, 10, 0, 25, false, false));
      assertFalse(MigrationService.canAcceptMigrant(2, 10, 0, 24, false, false));
      assertTrue(MigrationService.canAcceptMigrant(4, 10, 2, 20, false, false));
      assertFalse(MigrationService.canAcceptMigrant(4, 10, 1, 20, false, false));
      assertTrue(MigrationService.canAcceptMigrant(5, 10, 4, 28, false, false));
      assertFalse(MigrationService.canAcceptMigrant(5, 10, 3, 28, false, false));
      assertFalse(MigrationService.canAcceptMigrant(5, 10, 4, 27, false, false));
   }

   @Test
   void breedGates() {
      assertFalse(MigrationService.canBreed(2, 10, 100, 100, false, true));
      assertFalse(MigrationService.canBreed(2, 10, 100, 100, true, false));
      assertFalse(MigrationService.canBreed(1, 10, 100, 100, false, false));
      assertFalse(MigrationService.canBreed(10, 10, 100, 100, false, false));
      assertFalse(MigrationService.canBreed(4, 10, 100, 16, false, false));
      assertTrue(MigrationService.canBreed(4, 10, 4, 22, false, false));
      assertFalse(MigrationService.canBreed(4, 10, 3, 22, false, false));
      assertTrue(MigrationService.canBreed(5, 10, 6, 30, false, false));
      assertFalse(MigrationService.canBreed(5, 10, 6, 29, false, false));
   }

   @Test
   void breedChildCapAndAdultFloor() {
      assertFalse(MigrationService.canBreed(1, 5, 10, 6, 30, false, false));
      assertTrue(MigrationService.canBreed(2, 0, 10, 6, 30, false, false));
      assertTrue(MigrationService.canBreed(2, 1, 10, 6, 30, false, false));
      assertFalse(MigrationService.canBreed(2, 2, 10, 6, 30, false, false));
      assertTrue(MigrationService.canBreed(4, 2, 10, 6, 30, false, false));
      assertFalse(MigrationService.canBreed(4, 3, 10, 6, 30, false, false));
   }

   @Test
   void hazardHelpers() {
      assertTrue(VillagerBehaviorService.shouldEscapeEnclosedPit(60, 64, true));
      assertFalse(VillagerBehaviorService.shouldEscapeEnclosedPit(63, 64, true));
      assertFalse(VillagerBehaviorService.shouldEscapeEnclosedPit(60, 64, false));
   }

   @Test
   void threatResponseRange() {
      assertTrue(VillagerBehaviorService.shouldRespondToMonster(true, 100.0));
      assertFalse(VillagerBehaviorService.shouldRespondToMonster(true, 100.01));
      assertFalse(VillagerBehaviorService.shouldRespondToMonster(false, 1.0));
   }

   @Test
   void escapeDigGates() {
      assertTrue(VillagerBehaviorService.shouldAttemptEscapeDig(true, true, false, true, 0, 3));
      assertFalse(VillagerBehaviorService.shouldAttemptEscapeDig(false, true, false, true, 0, 3));
      assertFalse(VillagerBehaviorService.shouldAttemptEscapeDig(true, false, false, true, 0, 3));
      assertFalse(VillagerBehaviorService.shouldAttemptEscapeDig(true, true, true, true, 0, 3));
      assertFalse(VillagerBehaviorService.shouldAttemptEscapeDig(true, true, false, false, 0, 3));
      assertFalse(VillagerBehaviorService.shouldAttemptEscapeDig(true, true, false, true, 3, 3));
      assertTrue(VillagerBehaviorService.shouldAttemptEscapeDig(true, true, false, true, 1, 3, 0, 1));
      assertFalse(VillagerBehaviorService.shouldAttemptEscapeDig(true, true, false, true, 1, 3, 1, 1));
   }

   @Test
   void hazardHelpersNotNull() {
      assertNotNull(RoleType.fromId("magistrate"));
   }
}
