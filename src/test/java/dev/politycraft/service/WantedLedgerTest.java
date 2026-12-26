package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.OffenseType;
import dev.politycraft.model.WantedEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WantedLedgerTest {
   private static final long POLITY = 7L;
   private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000042");

   private final List<String> saved = new ArrayList<>();
   private final List<String> deleted = new ArrayList<>();
   private final WantedLedger ledger = new WantedLedger(
      (polityId, playerId, until) -> this.saved.add("save:" + polityId + ":" + until),
      (polityId, playerId) -> this.deleted.add("delete:" + polityId),
      (polityId, playerId, offense, count) -> this.saved.add("charge:" + offense.name() + ":" + count),
      (polityId, playerId) -> this.deleted.add("deleteCharges:" + polityId)
   );

   @Test
   void markWantsPlayerUntilExpiry() {
      assertTrue(this.ledger.mark(POLITY, PLAYER, 1_000L, 5_000L));
      assertTrue(this.ledger.isWanted(POLITY, PLAYER, 5_999L));
      assertFalse(this.ledger.isWanted(POLITY, PLAYER, 6_000L));
      assertEquals(4_000L, this.ledger.remainingMillis(POLITY, PLAYER, 2_000L));
      assertEquals(0L, this.ledger.remainingMillis(POLITY, PLAYER, 99_000L));
   }

   @Test
   void unknownPlayerIsNeverWanted() {
      assertFalse(this.ledger.isWanted(POLITY, PLAYER, 0L));
      assertEquals(0L, this.ledger.remainingMillis(POLITY, PLAYER, 0L));
   }

   @Test
   void remarkExtendsButNeverShortensTheWantedWindow() {
      this.ledger.mark(POLITY, PLAYER, 1_000L, 5_000L);
      assertFalse(this.ledger.mark(POLITY, PLAYER, 2_000L, 1_000L));
      assertTrue(this.ledger.isWanted(POLITY, PLAYER, 5_999L));
      assertFalse(this.ledger.isWanted(POLITY, PLAYER, 6_000L));
      assertFalse(this.ledger.mark(POLITY, PLAYER, 2_000L, 9_000L));
      assertTrue(this.ledger.isWanted(POLITY, PLAYER, 10_999L));
      assertFalse(this.ledger.isWanted(POLITY, PLAYER, 11_000L));
   }

   @Test
   void recordOffenseAccumulatesChargesAndHeat() {
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.LOITERING, 1_000L, 1_000L);
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.LOITERING, 1_000L, 1_000L);
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.ROBBERY, 1_000L, 1_000L);
      assertEquals(2, this.ledger.chargesOf(POLITY, PLAYER).get(OffenseType.LOITERING));
      assertEquals(1, this.ledger.chargesOf(POLITY, PLAYER).get(OffenseType.ROBBERY));
      assertEquals(OffenseType.LOITERING.heat() * 2 + OffenseType.ROBBERY.heat(), this.ledger.totalHeat(POLITY, PLAYER));
      assertTrue(this.saved.contains("charge:LOITERING:2"));
   }

   @Test
   void offenseWindowUsesTheLongerOfCallerAndOffenseDefaults() {
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.ROBBERY, 10_000L, 1_000L);
      long expected = 10_000L + OffenseType.ROBBERY.defaultSeconds() * 1000L;
      assertTrue(this.ledger.isWanted(POLITY, PLAYER, expected - 1L));
      assertFalse(this.ledger.isWanted(POLITY, PLAYER, expected));
   }

   @Test
   void lethalOffenseIsAnyNonArrestableCharge() {
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.LOITERING, 0L, 1_000L);
      assertFalse(this.ledger.hasLethalOffense(POLITY, PLAYER));
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.ARSON, 0L, 1_000L);
      assertTrue(this.ledger.hasLethalOffense(POLITY, PLAYER));
   }

   @Test
   void chargesOfReturnsAnIsolatedCopy() {
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.TRESPASS, 0L, 1_000L);
      this.ledger.chargesOf(POLITY, PLAYER).clear();
      assertEquals(1, this.ledger.chargesOf(POLITY, PLAYER).get(OffenseType.TRESPASS));
   }

   @Test
   void compactSummaryOrdersByHeatAndCapsAtThreeCharges() {
      assertEquals("Wanted", this.ledger.compactSummary(POLITY, PLAYER));
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.LOITERING, 0L, 1_000L);
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.ROBBERY, 0L, 1_000L);
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.ARSON, 0L, 1_000L);
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.REGICIDE, 0L, 1_000L);
      String summary = this.ledger.compactSummary(POLITY, PLAYER);
      assertEquals("Regicide x1 · Arson x1 · Robbery x1", summary);
   }

   @Test
   void clearExpiredRemovesOnlyLapsedEntries() {
      UUID other = UUID.fromString("00000000-0000-0000-0000-000000000099");
      this.ledger.mark(POLITY, PLAYER, 1_000L, 1_000L);
      this.ledger.mark(POLITY, other, 1_000L, 50_000L);
      List<WantedEntry> cleared = this.ledger.clearExpired(5_000L);
      assertEquals(1, cleared.size());
      assertEquals(PLAYER, cleared.get(0).playerId());
      assertFalse(this.ledger.isWanted(POLITY, PLAYER, 5_000L));
      assertTrue(this.ledger.isWanted(POLITY, other, 5_000L));
      assertTrue(this.ledger.clearExpired(5_000L).isEmpty());
   }

   @Test
   void clearForgetsChargesForOnePlayerAndReportsWhetherItRemoved() {
      this.ledger.recordOffense(POLITY, PLAYER, OffenseType.PETTY_THEFT, 0L, 1_000L);
      assertTrue(this.ledger.clear(POLITY, PLAYER));
      assertFalse(this.ledger.clear(POLITY, PLAYER));
      assertFalse(this.ledger.isWanted(POLITY, PLAYER, 0L));
      assertTrue(this.ledger.chargesOf(POLITY, PLAYER).isEmpty());
   }
}
