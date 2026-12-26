package dev.politycraft.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SettlementStateTest {
   @Test
   void initialStateStartsWithNoStock() {
      SettlementState s = SettlementState.initial(3L, 1_000L, 7_200_000L);
      assertEquals(3L, s.polityId());
      assertEquals(0, s.wood());
      assertEquals(0, s.food());
      assertEquals(0, s.stone());
      assertEquals(0, s.iron());
      assertEquals(Government.COUNCIL, s.government());
      assertEquals(Faction.CIVIC_COUNCIL, s.rulingFaction());
      assertEquals(1_000L, s.lastElectionAt());
      assertEquals(7_201_000L, s.nextElectionAt());
   }

   @Test
   void changeResourceAddsAndNeverDropsBelowZero() {
      SettlementState s = SettlementState.initial(1L, 0L, 1_000L);
      assertEquals(s.wood() + 5, s.changeResource("wood", 5).wood());
      assertEquals(0, s.changeResource("wood", -10_000).wood());
      assertEquals(s.food() + 3, s.changeResource("food", 3).food());
      assertEquals(0, s.changeResource("food", -10_000).food());
      assertEquals(s.stone() + 2, s.changeResource("stone", 2).stone());
      assertEquals(0, s.changeResource("stone", -10_000).stone());
      assertEquals(s.iron() + 1, s.changeResource("iron", 1).iron());
      assertEquals(0, s.changeResource("iron", -10_000).iron());
   }

   @Test
   void changeResourceLeavesEveryOtherStockAlone() {
      SettlementState s = SettlementState.initial(1L, 0L, 1_000L);
      SettlementState changed = s.changeResource("food", 7);
      assertEquals(s.wood(), changed.wood());
      assertEquals(s.stone(), changed.stone());
      assertEquals(s.iron(), changed.iron());
      assertEquals(s.stability(), changed.stability());
      assertEquals(s.approval(), changed.approval());
   }

   @Test
   void unknownResourceIsRejected() {
      SettlementState s = SettlementState.initial(1L, 0L, 1_000L);
      assertThrows(IllegalArgumentException.class, () -> s.resource("diamonds"));
      assertThrows(IllegalArgumentException.class, () -> s.changeResource("diamonds", 1));
   }

   @Test
   void stabilityAndApprovalClampToZeroThroughHundred() {
      SettlementState s = SettlementState.initial(1L, 0L, 1_000L);
      assertEquals(100, s.withStability(500, 0).stability());
      assertEquals(0, s.withStability(-500, 0).stability());
      assertEquals(100, s.withStability(0, 500).unrest());
      assertEquals(0, s.withStability(0, -500).unrest());
      assertEquals(100, s.withApproval(999).approval());
      assertEquals(0, s.withApproval(-999).approval());
   }

   @Test
   void politicsUpdateClampsTaxRateToForty() {
      SettlementState s = SettlementState.initial(1L, 0L, 1_000L);
      SettlementState taxed = s.withPolitics(50, 10, Government.MONARCHY, Faction.IRON_WARDENS, 900, 5L, 6L, 7L);
      assertEquals(40, taxed.taxRate());
      assertEquals(Government.MONARCHY, taxed.government());
      assertEquals(Faction.IRON_WARDENS, taxed.rulingFaction());
      assertEquals(5L, taxed.lastPoliticalEvent());
      assertEquals(6L, taxed.lastElectionAt());
      assertEquals(7L, taxed.nextElectionAt());
      assertEquals(0, s.withPolitics(50, 10, Government.MONARCHY, Faction.IRON_WARDENS, -5, 5L, 6L, 7L).taxRate());
   }
}
