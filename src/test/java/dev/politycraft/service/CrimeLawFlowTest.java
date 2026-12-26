package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.OffenseType;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class CrimeLawFlowTest {
   private static final long POLITY = 11L;
   private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000c4");

   private static WantedLedger ledger() {
      return new WantedLedger((p, u, until) -> {}, (p, u) -> {}, (p, u, o, c) -> {}, (p, u) -> {});
   }

   @Test
   void offenseTableIsCompleteAndFlagsAreConsistent() {
      Set<OffenseType> immediate = Set.of(
         OffenseType.INVOLUNTARY_MANSLAUGHTER, OffenseType.MANSLAUGHTER, OffenseType.JAILBREAK, OffenseType.CHRONICLE_THEFT, OffenseType.REGICIDE
      );
      Set<OffenseType> lethal = Set.of(
         OffenseType.ASSAULT,
         OffenseType.ASSAULT_LEADER,
         OffenseType.CARAVAN_THEFT,
         OffenseType.ARSON,
         OffenseType.JAILBREAK,
         OffenseType.MANSLAUGHTER,
         OffenseType.CHRONICLE_THEFT,
         OffenseType.REGICIDE
      );
      assertEquals(immediate, Set.of(OffenseType.values()).stream().filter(OffenseType::requiresImmediateJail).collect(Collectors.toSet()));
      assertEquals(lethal, Set.of(OffenseType.values()).stream().filter(o -> !o.arrestable()).collect(Collectors.toSet()));

      for (OffenseType type : OffenseType.values()) {
         assertTrue(type.heat() >= 1 && type.heat() <= 8, type.name() + " heat");
         assertTrue(type.defaultSeconds() >= 60L, type.name() + " defaultSeconds");
         assertTrue(type.jailSeconds() > 0L, type.name() + " jailSeconds");
         assertEquals(!type.requiresImmediateJail(), type.isReparable(), type.name() + " reparable");
      }
   }

   @Test
   void wantedLedgerHeatDrivesArrestVersusLethalDecision() {
      WantedLedger wanted = ledger();
      for (int i = 0; i < 4; i++) {
         wanted.recordOffense(POLITY, PLAYER, OffenseType.LOITERING, 1_000L, 1_000L);
      }

      int heat = wanted.totalHeat(POLITY, PLAYER);
      assertEquals(4, heat);
      assertTrue(CrimeResponse.decideArrest(true, false, wanted.hasLethalOffense(POLITY, PLAYER), false, heat, 5));
      wanted.recordOffense(POLITY, PLAYER, OffenseType.CURFEW_BREAK, 1_000L, 1_000L);
      heat = wanted.totalHeat(POLITY, PLAYER);
      assertEquals(5, heat);
      assertFalse(CrimeResponse.decideArrest(true, false, wanted.hasLethalOffense(POLITY, PLAYER), false, heat, 5));
   }

   @Test
   void arrestDecisionHonoursLethalChargesEscapesAndInvoluntaryManslaughter() {
      assertFalse(CrimeResponse.decideArrest(false, false, false, false, 1, 5));
      assertFalse(CrimeResponse.decideArrest(true, true, false, false, 1, 5));
      assertFalse(CrimeResponse.decideArrest(true, false, true, false, 1, 5));
      assertTrue(CrimeResponse.decideArrest(true, false, false, true, 99, 5));
      assertTrue(CrimeResponse.decideArrest(true, false, false, false, 0, 1));
      assertFalse(CrimeResponse.decideArrest(true, false, false, false, 1, 1));
      assertTrue(CrimeResponse.decideArrest(true, false, false, false, 0, 0));
      assertTrue(CrimeResponse.decideArrest(true, false, false, false, 0, 1));
   }

   @Test
   void sentenceScalesWithHeatAndHeaviestChargeAndDoublesOnEscape() {
      assertEquals(25L, JailService.sentenceSeconds(25L, 0, 15L, false));
      assertEquals(65L, JailService.sentenceSeconds(25L, 4, 15L, false));
      assertEquals(300L, JailService.sentenceSeconds(25L, 0, 300L, false));
      assertEquals(130L, JailService.sentenceSeconds(25L, 4, 15L, true));
      assertEquals(900L, JailService.sentenceSeconds(25L, 200, 15L, true));
      assertEquals(10L, JailService.sentenceSeconds(1L, 0, 0L, false));
   }

   @Test
   void bailCostClampsBetweenFourAndThirtyTwoEmeralds() {
      assertEquals(4, JailService.bailCostForSeconds(0L));
      assertEquals(4, JailService.bailCostForSeconds(1L));
      assertEquals(4, JailService.bailCostForSeconds(-50L));
      assertEquals(6, JailService.bailCostForSeconds(30L));
      assertEquals(32, JailService.bailCostForSeconds(160L));
      assertEquals(32, JailService.bailCostForSeconds(3600L));
   }

   @Test
   void bailIsRefusedForSeriousChargeSummaries() {
      assertTrue(JailService.isBailableCharges(null));
      assertTrue(JailService.isBailableCharges("Petty Theft x1"));
      assertTrue(JailService.isBailableCharges("Robbery x2 · Curfew Break x1"));
      assertFalse(JailService.isBailableCharges("Regicide x1"));
      assertFalse(JailService.isBailableCharges("Involuntary Manslaughter x1"));
      assertFalse(JailService.isBailableCharges("Arson x1"));
      assertFalse(JailService.isBailableCharges("Escaped Convict · Jailbreak x1"));
   }

   @Test
   void reparationPlanMapsHeaviestChargeToMaterialAndIsNullForSeriousCrime() {
      Map<OffenseType, Integer> charges = new EnumMap<>(OffenseType.class);
      assertNull(CrimeResponse.baseReparations(charges));
      assertNull(CrimeResponse.baseReparations(null));
      charges.put(OffenseType.LOITERING, 1);
      assertEquals(Material.BREAD, CrimeResponse.baseReparations(charges).material());
      assertEquals(6, CrimeResponse.baseReparations(charges).amount());
      charges.put(OffenseType.VANDALISM, 1);
      assertEquals(Material.COBBLESTONE, CrimeResponse.baseReparations(charges).material());
      assertEquals(24, CrimeResponse.baseReparations(charges).amount());
      charges.put(OffenseType.ROBBERY, 1);
      assertEquals(Material.EMERALD, CrimeResponse.baseReparations(charges).material());
      assertEquals(7, CrimeResponse.baseReparations(charges).amount());
      charges.put(OffenseType.ASSAULT, 1);
      assertEquals(Material.IRON_INGOT, CrimeResponse.baseReparations(charges).material());
      assertEquals(16, CrimeResponse.baseReparations(charges).amount());

      Map<OffenseType, Integer> banner = new EnumMap<>(OffenseType.class);
      banner.put(OffenseType.BANNER_THEFT, 1);
      assertEquals(Material.OAK_LOG, CrimeResponse.baseReparations(banner).material());
      assertEquals(20, CrimeResponse.baseReparations(banner).amount());

      Map<OffenseType, Integer> flood = new EnumMap<>(OffenseType.class);
      flood.put(OffenseType.LOITERING, 20);
      assertEquals(24, CrimeResponse.baseReparations(flood).amount());

      Map<OffenseType, Integer> serious = new EnumMap<>(OffenseType.class);
      serious.put(OffenseType.LOITERING, 1);
      serious.put(OffenseType.MANSLAUGHTER, 1);
      assertNull(CrimeResponse.baseReparations(serious));
      Map<OffenseType, Integer> arson = new EnumMap<>(OffenseType.class);
      arson.put(OffenseType.ARSON, 1);
      assertEquals(Material.OAK_LOG, CrimeResponse.baseReparations(arson).material());
      assertEquals(24, CrimeResponse.baseReparations(arson).amount());
   }

   @Test
   void curfewWindowRunsFrom14000To22000DayTicks() {
      assertFalse(CrimeResponse.isCurfewTick(13_999L));
      assertTrue(CrimeResponse.isCurfewTick(14_000L));
      assertTrue(CrimeResponse.isCurfewTick(18_000L));
      assertTrue(CrimeResponse.isCurfewTick(22_000L));
      assertFalse(CrimeResponse.isCurfewTick(22_001L));
      assertTrue(CrimeResponse.isCurfewTick(24_000L + 14_500L));
      assertFalse(CrimeResponse.isCurfewTick(6_000L));
   }

   @Test
   void crimePressureFeedsApprovalDeltaAndCallsForReport() {
      int calm = PoliticsService.calculateApprovalDelta(20, 60, 10, 0, 100L, 5, false, false, false, false, false);
      int oneCrime = PoliticsService.calculateApprovalDelta(20, 60, 10, 1, 100L, 5, false, false, false, false, false);
      int manyCrimes = PoliticsService.calculateApprovalDelta(20, 60, 10, 9, 100L, 5, false, false, false, false, false);
      assertEquals(2, calm);
      assertEquals(1, oneCrime);
      assertEquals(-1, manyCrimes);
   }

   @Test
   void standingCrimeDecaysOnePerStepAndZeroDecayIsSafe() {
      assertEquals(3, StandingLedger.decayedCrime(3, 0L, 86_400_000L));
      assertEquals(3, StandingLedger.decayedCrime(3, 86_399_999L, 86_400_000L));
      assertEquals(2, StandingLedger.decayedCrime(3, 86_400_000L, 86_400_000L));
      assertEquals(0, StandingLedger.decayedCrime(3, 999_000_000L, 86_400_000L));
      assertEquals(0, StandingLedger.decayedCrime(-5, 10L, 1_000L));
      assertEquals(3, StandingLedger.decayedCrime(3, 500L, 0L));
      assertEquals(0, StandingLedger.decayedCrime(0, 500L, 0L));
      assertEquals(4, StandingLedger.decayedCrime(4, -500L, 86_400_000L));
   }
}
