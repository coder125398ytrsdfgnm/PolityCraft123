package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.EventRecord;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChronicleEventRulesTest {
   @Test
   void famineFiresOnceWhenFoodFallsShort() {
      assertEquals("FAMINE", VillageSimulation.crisisEvent(false, true));
      assertNull(VillageSimulation.crisisEvent(true, true));
   }

   @Test
   void famineEndsWhenTheSettlementFeedsItselfAgain() {
      assertEquals("FAMINE_ENDED", VillageSimulation.crisisEvent(true, false));
      assertNull(VillageSimulation.crisisEvent(false, false));
   }

   @Test
   void heavyTaxStartsAtEighteenPercent() {
      assertFalse(VillageSimulation.heavyTaxEvent(17));
      assertTrue(VillageSimulation.heavyTaxEvent(18));
      assertTrue(VillageSimulation.heavyTaxEvent(40));
   }

   @Test
   void prosperityPeakNeedsHighOrderAndApproval() {
      assertTrue(VillageSimulation.prosperityPeakEvent(90, 80));
      assertFalse(VillageSimulation.prosperityPeakEvent(89, 80));
      assertFalse(VillageSimulation.prosperityPeakEvent(90, 79));
   }

   @Test
   void famineEventsSurviveChronicleFiltering() {
      List<EventRecord> raw = List.of(
         new EventRecord(1L, 7L, "FAMINE", "food 2/6", 1000L),
         new EventRecord(2L, 7L, "FAMINE_ENDED", "food 9/6", 2000L),
         new EventRecord(3L, 7L, "BUILD_START", "house", 3000L)
      );
      List<EventRecord> kept = ChronicleService.filterHistoricalEvents(raw);
      assertEquals(2, kept.size());
      assertEquals("FAMINE", kept.get(0).code());
      assertEquals("FAMINE_ENDED", kept.get(1).code());
   }
}
