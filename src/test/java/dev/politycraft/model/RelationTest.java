package dev.politycraft.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.service.RelationsLedger;
import org.junit.jupiter.api.Test;

class RelationTest {
   @Test
   void pairIsStoredInAscendingPolityOrder() {
      Relation r = new Relation(9L, 4L, 0, 0, false);
      assertEquals(4L, r.firstPolityId());
      assertEquals(9L, r.secondPolityId());
   }

   @Test
   void trustIsClampedToTheHundredScale() {
      assertEquals(100, new Relation(1L, 2L, 500, 0, false).trust());
      assertEquals(-100, new Relation(1L, 2L, -500, 0, false).trust());
      assertEquals(30, new Relation(1L, 2L, 30, 0, false).trust());
   }

   @Test
   void stateFollowsWarTrustAndHostilityThresholds() {
      assertEquals("WAR", new Relation(1L, 2L, 90, 0, true).state());
      assertEquals("ALLIED", new Relation(1L, 2L, 60, 0, false).state());
      assertEquals("TRADING", new Relation(1L, 2L, 30, 0, false).state());
      assertEquals("NEUTRAL", new Relation(1L, 2L, 29, 0, false).state());
      assertEquals("NEUTRAL", new Relation(1L, 2L, -39, 0, false).state());
      assertEquals("HOSTILE", new Relation(1L, 2L, -40, 0, false).state());
   }

   @Test
   void fiveArgumentConstructorHasNoPeaceCooldown() {
      assertEquals(0L, new Relation(1L, 2L, 0, 0, false).peaceCooldownUntil());
   }

   @Test
   void relationsLedgerPurePathsWorkWithoutAStore() {
      RelationsLedger ledger = new RelationsLedger(null);
      assertThrows(IllegalArgumentException.class, () -> ledger.get(3L, 3L));
      assertTrue(ledger.between(1L, 2L).isEmpty());
      assertTrue(!ledger.isAtWar(1L, 2L));

      Relation offered = ledger.tradeOffer(2L, 5L, 16);
      assertEquals(2, offered.trust());
      assertEquals(16, offered.tradeVolume());
      assertEquals("NEUTRAL", ledger.get(5L, 2L).state());
      assertEquals(6, ledger.tradeOffer(2L, 5L, 48).trust());
      assertTrue(ledger.canDeclareWar(1L, 2L, System.currentTimeMillis()));

      ledger.load(new Relation(1L, 2L, 50, 0, true));
      assertTrue(ledger.isAtWar(2L, 1L));
      assertThrows(IllegalStateException.class, () -> ledger.tradeOffer(1L, 2L, 8));
   }
}
