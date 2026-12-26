package dev.politycraft.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.Faction;
import dev.politycraft.model.Government;
import dev.politycraft.model.Heraldry;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.Polity;
import dev.politycraft.model.SettlementState;
import java.io.File;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.DyeColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PolityStorePersistenceTest {
   private static final Logger LOG = Logger.getLogger("PolityStorePersistenceTest");
   private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-00000000a001");
   private static final UUID FOUNDER = UUID.fromString("00000000-0000-0000-0000-00000000b001");
   private static final UUID LEADER = UUID.fromString("00000000-0000-0000-0000-00000000c001");
   private static final Heraldry HERALDRY = new Heraldry(DyeColor.BLUE, DyeColor.WHITE, "border", DyeColor.YELLOW, "cross");

   @Test
   void createSeedsPolityClaimsSettlementAndFactionRows(@TempDir File dir) throws Exception {
      try (PolityStore store = new PolityStore(new File(dir, "polities.db"), LOG)) {
         Polity created = store.create("Amberfield", WORLD, 10, -4, 2, FOUNDER, HERALDRY, 3_600_000L);
         assertTrue(created.id() > 0L);
         assertEquals("Amberfield", created.name());
         assertEquals(0L, created.treasury());

         List<Polity> polities = store.loadPolities();
         assertEquals(1, polities.size());
         assertEquals("Amberfield", polities.get(0).name());

         List<PolityStore.ChunkClaimRow> claims = store.loadChunks();
         assertEquals(25, claims.size());
         assertTrue(claims.stream().anyMatch(row -> row.chunkX() == 10 && row.chunkZ() == -4 && row.isCapital()));
         assertTrue(claims.stream().allMatch(row -> row.polityId() == created.id()));

         assertEquals(1, store.loadSettlementStates().size());
         assertEquals(0, store.loadSettlementStates().get(0).wood());
         assertEquals(0, store.loadSettlementStates().get(0).food());
         assertEquals(0, store.loadSettlementStates().get(0).stone());
         assertEquals(0, store.loadSettlementStates().get(0).iron());
         assertEquals(1, store.loadFactionStates().size());
      }
   }

   @Test
   void secondCreateOverAClaimedCenterChunkIsRejected(@TempDir File dir) throws Exception {
      try (PolityStore store = new PolityStore(new File(dir, "polities.db"), LOG)) {
         store.create("Amberfield", WORLD, 10, -4, 2, FOUNDER, HERALDRY, 3_600_000L);
         assertThrows(
            SQLException.class,
            () -> store.create("Rival", WORLD, 12, -2, 1, FOUNDER, HERALDRY, 3_600_000L)
         );
         assertEquals(1, store.loadPolities().size());
         assertEquals(25, store.loadChunks().size());
      }
   }

   @Test
   void settlementStateSurvivesAsyncWriterDrainAndReopen(@TempDir File dir) throws Exception {
      File db = new File(dir, "polities.db");
      long polityId;
      try (PolityStore store = new PolityStore(db, LOG)) {
         polityId = store.create("Brinewell", WORLD, 0, 0, 1, FOUNDER, HERALDRY, 3_600_000L).id();
         SettlementState state = new SettlementState(
            polityId, 52, 11, 7, 3, 84, 12, 15, Government.REPUBLIC, Faction.IRON_WARDENS, 111L, 222L, 333L, 61, 444L
         );
         store.saveSettlementState(state);
      }

      try (PolityStore reopened = new PolityStore(db, LOG)) {
         List<SettlementState> states = reopened.loadSettlementStates();
         assertEquals(1, states.size());
         SettlementState loaded = states.get(0);
         assertEquals(52, loaded.wood());
         assertEquals(11, loaded.food());
         assertEquals(7, loaded.stone());
         assertEquals(3, loaded.iron());
         assertEquals(84, loaded.stability());
         assertEquals(12, loaded.unrest());
         assertEquals(15, loaded.taxRate());
         assertEquals(Government.REPUBLIC, loaded.government());
         assertEquals(Faction.IRON_WARDENS, loaded.rulingFaction());
         assertEquals(61, loaded.approval());
         assertEquals(444L, loaded.demoteWarningAt());
      }
   }

   @Test
   void runtimeStateEventLogLeadershipAndRuinedFlagPersist(@TempDir File dir) throws Exception {
      File db = new File(dir, "polities.db");
      long polityId;
      try (PolityStore store = new PolityStore(db, LOG)) {
         polityId = store.create("Maltby", WORLD, 3, 3, 1, FOUNDER, HERALDRY, 3_600_000L).id();
         store.saveRuntimeState("industry", Map.of("7", "12,34"));
         store.logEvent(polityId, "TEST_EVENT", "payload text");
         store.saveLeadership(new Leadership(polityId, LEADER, "Reeve Test", Faction.CIVIC_COUNCIL, 10L, 20L));
         store.setPolityRuined(polityId, true);
      }

      try (PolityStore reopened = new PolityStore(db, LOG)) {
         assertEquals(Map.of("7", "12,34"), reopened.loadRuntimeState("industry"));
         assertTrue(reopened.loadEvents(polityId, 10).stream().anyMatch(event -> "TEST_EVENT".equals(event.code())));
         List<Leadership> leaders = reopened.loadLeadership();
         assertEquals(1, leaders.size());
         assertEquals(LEADER, leaders.get(0).leaderId());
         assertEquals("Reeve Test", leaders.get(0).leaderName());
         assertEquals(20L, leaders.get(0).termEndsAt());
         Set<Long> ruined = reopened.loadRuinedPolityIds();
         assertTrue(ruined.contains(polityId));
         assertFalse(reopened.loadRuinedPolityIds().isEmpty());
      }
   }
}
