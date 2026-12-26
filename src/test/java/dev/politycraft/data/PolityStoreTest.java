package dev.politycraft.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.BlockTask;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.BuildJob;
import dev.politycraft.model.ContainerRole;
import dev.politycraft.model.ElectionRecord;
import dev.politycraft.model.Faction;
import dev.politycraft.model.FactionState;
import dev.politycraft.model.Government;
import dev.politycraft.model.Heraldry;
import dev.politycraft.model.HomeRecord;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.OffenseType;
import dev.politycraft.model.Polity;
import dev.politycraft.model.PolityContainer;
import dev.politycraft.model.PolitySign;
import dev.politycraft.model.Relation;
import dev.politycraft.model.RepairEntry;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.SettlementState;
import dev.politycraft.model.SettlementTier;
import dev.politycraft.model.SignRole;
import dev.politycraft.model.StructureBlock;
import dev.politycraft.model.StructureKind;
import dev.politycraft.model.TradeRoute;
import dev.politycraft.model.Treaty;
import dev.politycraft.model.WantedCharge;
import dev.politycraft.model.WantedEntry;
import dev.politycraft.model.WarState;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PolityStoreTest {
   private static final Logger LOG = Logger.getLogger("PolityStoreTest");
   private static final UUID WORLD = UUID.fromString("11111111-2222-3333-4444-555555555555");
   private static final UUID FOUNDER = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
   private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000042");
   private static final UUID VILLAGER = UUID.fromString("00000000-0000-0000-0000-000000000043");

   @TempDir
   Path dir;

   private PolityStore open() throws Exception {
      return new PolityStore(this.dir.resolve("polities.db").toFile(), LOG);
   }

   private Path db() {
      return this.dir.resolve("polities.db");
   }

   @Test
   void createdPolityAndItsDefaultsSurviveReopen() throws Exception {
      long id;
      Heraldry heraldry = Heraldry.generate(42L);

      try (PolityStore store = this.open()) {
         Polity created = store.create("Cobbleton", WORLD, 3, -2, 2, FOUNDER, heraldry, 7_200_000L);
         id = created.id();
         assertEquals(0L, created.treasury());
         assertEquals(SettlementTier.SETTLEMENT, created.tier());
      }

      try (PolityStore store = this.open()) {
         List<Polity> polities = store.loadPolities();
         assertEquals(1, polities.size());
         Polity p = polities.get(0);
         assertEquals(id, p.id());
         assertEquals("Cobbleton", p.name());
         assertEquals(WORLD, p.worldId());
         assertEquals(3, p.centerChunkX());
         assertEquals(-2, p.centerChunkZ());
         assertEquals(2, p.radiusChunks());
         assertEquals(FOUNDER, p.founderId());
         assertEquals(heraldry, p.heraldry());
         assertEquals(0L, p.treasury());
         assertEquals(SettlementTier.SETTLEMENT, p.tier());

         List<PolityStore.ChunkClaimRow> claims = store.loadChunks();
         assertEquals(25, claims.size());
         assertEquals(1, claims.stream().filter(PolityStore.ChunkClaimRow::isCapital).count());
         assertEquals(id, claims.stream().filter(PolityStore.ChunkClaimRow::isCapital).findFirst().orElseThrow().polityId());

         List<SettlementState> states = store.loadSettlementStates();
         assertEquals(1, states.size());
         SettlementState s = states.get(0);
         assertEquals(id, s.polityId());
         assertEquals(0, s.wood());
         assertEquals(0, s.food());
         assertEquals(0, s.stone());
         assertEquals(0, s.iron());
         assertEquals(78, s.stability());
         assertEquals(0, s.unrest());
         assertEquals(76, s.approval());
         assertEquals(Government.COUNCIL, s.government());
         assertEquals(Faction.CIVIC_COUNCIL, s.rulingFaction());

         List<FactionState> factions = store.loadFactionStates();
         assertEquals(1, factions.size());
         assertEquals(FactionState.initial(id), factions.get(0));
      }
   }

   @Test
   void polityMetaTreasuryTierAndRuinFlagSurviveReopen() throws Exception {
      long id;

      try (PolityStore store = this.open()) {
         Polity created = store.create("Ashford", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(7L), 7_200_000L);
         id = created.id();
         Heraldry next = Heraldry.generate(99L);
         Polity updated = new Polity(id, "Ashford", WORLD, 0, 0, 3, FOUNDER, next, 0L, SettlementTier.TOWN, created.createdAt());
         store.updatePolityMeta(updated);
         store.saveTreasury(id, 512L);
         store.setPolityRuined(id, true);
         assertTrue(store.loadRuinedPolityIds().contains(id));
      }

      try (PolityStore store = this.open()) {
         Polity p = store.loadPolities().get(0);
         assertEquals(SettlementTier.TOWN, p.tier());
         assertEquals(3, p.radiusChunks());
         assertEquals(512L, p.treasury());
         assertEquals(Heraldry.generate(99L), p.heraldry());
         assertTrue(store.loadRuinedPolityIds().contains(id));

         store.setPolityRuined(id, false);
      }

      try (PolityStore store = this.open()) {
         assertFalse(store.loadRuinedPolityIds().contains(id));
      }
   }

   @Test
   void asyncStateWritesAreFlushedOnClose() throws Exception {
      long id;

      try (PolityStore store = this.open()) {
         id = store.create("Flushford", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(3L), 1000L).id();
         SettlementState state = new SettlementState(
            id, 111, 222, 333, 44, 55, 6, 17, Government.REPUBLIC, Faction.MERCHANT_COMPACT, 10L, 20L, 30L, 61, 70L
         );
         store.saveSettlementState(state);
         store.saveStanding(id, PLAYER, 9, 1234L);
         store.saveWanted(id, PLAYER, 9999L);
         store.saveWantedCharge(id, PLAYER, OffenseType.ROBBERY, 2);
         store.logEvent(id, "TEST_EVENT", "payload");
         store.saveRuntimeState("w82", Map.of("k1", "v1"));
         store.saveFootprint(id, WORLD, "house-small", -3, -3, 3, 3, 64);
      }

      try (PolityStore store = this.open()) {
         SettlementState s = store.loadSettlementStates().get(0);
         assertEquals(111, s.wood());
         assertEquals(222, s.food());
         assertEquals(333, s.stone());
         assertEquals(44, s.iron());
         assertEquals(55, s.stability());
         assertEquals(6, s.unrest());
         assertEquals(17, s.taxRate());
         assertEquals(Government.REPUBLIC, s.government());
         assertEquals(Faction.MERCHANT_COMPACT, s.rulingFaction());
         assertEquals(10L, s.lastPoliticalEvent());
         assertEquals(20L, s.lastElectionAt());
         assertEquals(30L, s.nextElectionAt());
         assertEquals(61, s.approval());
         assertEquals(70L, s.demoteWarningAt());

         List<PolityStore.StandingRow> standing = store.loadStanding();
         assertEquals(1, standing.size());
         assertEquals(9, standing.get(0).crime());
         assertEquals(1234L, standing.get(0).updatedAt());

         assertTrue(store.loadWanted().stream().anyMatch(w -> w.polityId() == id && w.playerId().equals(PLAYER) && w.expiresAt() == 9999L));
         WantedCharge charge = store.loadWantedCharges().get(0);
         assertEquals(OffenseType.ROBBERY, charge.offense());
         assertEquals(2, charge.count());
         assertEquals(1, store.loadEvents(id, 10).size());
         assertEquals("TEST_EVENT", store.loadEvents(id, 10).get(0).code());
         assertEquals("v1", store.loadRuntimeState("w82").get("k1"));
         assertEquals(1, store.loadFootprints().size());
      }
   }

   @Test
   void leadershipRelationsTreatiesWarsAndTradeRoutesSurviveReopen() throws Exception {
      long a;
      long b;

      try (PolityStore store = this.open()) {
         a = store.create("Alpha", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(1L), 1000L).id();
         b = store.create("Beta", WORLD, 10, 10, 1, FOUNDER, Heraldry.generate(2L), 1000L).id();
         store.saveLeadership(new Leadership(a, PLAYER, "Mayor Ada", Faction.IRON_WARDENS, 100L, 500L, List.of(RulerTrait.AUTHORITARIAN, RulerTrait.REFORMER)));
         store.saveRelation(new Relation(a, b, 42, 77, false, 888L));
         store.saveTreaty(new Treaty(a, b, Treaty.TRADE_PACT, 10L, 999L));
         store.saveWar(new WarState(a, b, a, b, 33, 1, 2, 4, 1, 50L, 777L));
         TradeRoute route = store.createTradeRoute(a, b, "food", 12);
         store.saveTradeRoute(new TradeRoute(route.id(), a, b, "food", 12, false, VILLAGER, "DONE", 24, 321L));
         store.recordElection(new ElectionRecord(0L, a, 400L, Faction.MERCHANT_COMPACT, PLAYER, "Mayor Ada", 3, 9, 1, "election"));
      }

      try (PolityStore store = this.open()) {
         Leadership l = store.loadLeadership().get(0);
         assertEquals(a, l.polityId());
         assertEquals(PLAYER, l.leaderId());
         assertEquals("Mayor Ada", l.leaderName());
         assertEquals(Faction.IRON_WARDENS, l.faction());
         assertEquals(100L, l.changedAt());
         assertEquals(500L, l.termEndsAt());
         assertEquals(List.of(RulerTrait.AUTHORITARIAN, RulerTrait.REFORMER), l.traits());

         Relation r = store.loadRelations().get(0);
         assertEquals(new Relation(a, b, 42, 77, false, 888L), r);

         List<Treaty> treaties = store.loadTreaties();
         assertEquals(1, treaties.size());
         assertEquals(new Treaty(a, b, Treaty.TRADE_PACT, 10L, 999L), treaties.get(0));

         WarState war = store.loadWars().get(0);
         assertEquals(33, war.warScore());
         assertEquals(1, war.firstCasualties());
         assertEquals(2, war.secondCasualties());
         assertEquals(4, war.breachedBlocks());
         assertEquals(1, war.chunksAnnexed());
         assertEquals(50L, war.startedAt());
         assertEquals(777L, war.peaceCooldownUntil());

         TradeRoute route = store.loadTradeRoutes().get(0);
         assertEquals(a, route.sourcePolityId());
         assertEquals(b, route.targetPolityId());
         assertEquals("food", route.resource());
         assertEquals(12, route.batchSize());
         assertFalse(route.active());
         assertEquals(VILLAGER, route.courierId());
         assertEquals("DONE", route.state());
         assertEquals(24, route.completedVolume());
         assertEquals(321L, route.lastDispatchAt());

         List<ElectionRecord> elections = store.loadRecentElections(a, 5);
         assertEquals(1, elections.size());
         assertEquals(Faction.MERCHANT_COMPACT, elections.get(0).winningFaction());
         assertEquals("Mayor Ada", elections.get(0).leaderName());
         assertEquals("election", elections.get(0).cause());
      }
   }

   @Test
   void buildJobPlanAndMetaRoundTripThroughReopen() throws Exception {
      long id;
      long jobId;

      try (PolityStore store = this.open()) {
         id = store.create("Buildton", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(5L), 1000L).id();
         List<BlockTask> plan = List.of(
            new BlockTask(1, 64, 2, Material.STONE, null, StructureKind.BUILDING, ContainerRole.GRANARY, null),
            new BlockTask(2, 64, 2, Material.OAK_SIGN, "[facing=east]", StructureKind.BUILDING, null, SignRole.STRUCTURE_PLAQUE),
            new BlockTask(3, 65, 2, Material.OAK_PLANKS, null, null, null, null),
            new BlockTask(4, 64, 2, Material.AIR, null, null, null, null)
         );
         BuildJob job = store.createBuildJob(id, WORLD, "granary", StructureKind.BUILDING, 1, 64, 2, plan, "EAST", 9L);
         jobId = job.id();
         job = new BuildJob(jobId, id, WORLD, "granary", StructureKind.BUILDING, 1, 64, 2, plan, 0, job.createdAt(), "EAST", "site-sign", "scaffold-json", 9L);
         store.saveBuildMeta(job);
         store.saveBuildProgress(job);
      }

      try (PolityStore store = this.open()) {
         List<BuildJob> jobs = store.loadBuildJobs();
         assertEquals(1, jobs.size());
         BuildJob loaded = jobs.get(0);
         assertEquals(jobId, loaded.id());
         assertEquals("granary", loaded.blueprint());
         assertEquals(StructureKind.BUILDING, loaded.kind());
         assertEquals(1, loaded.siteX());
         assertEquals(64, loaded.siteY());
         assertEquals(2, loaded.siteZ());
         assertEquals("EAST", loaded.facing());
         assertEquals("site-sign", loaded.siteSign());
         assertEquals("scaffold-json", loaded.scaffolding());
         assertEquals(9L, loaded.upgradeFootprintId());
         assertEquals(4, loaded.plan().size());
         BlockTask first = loaded.plan().get(0);
         assertEquals(Material.STONE, first.material());
         assertEquals(ContainerRole.GRANARY, first.containerRole());
         BlockTask second = loaded.plan().get(1);
         assertEquals("[facing=east]", second.blockData());
         assertEquals(StructureKind.BUILDING, second.kind());
         assertEquals(SignRole.STRUCTURE_PLAQUE, second.signRole());
         assertNull(loaded.plan().get(3).kind());
      }
   }

   @Test
   void completedBuildJobBecomesStructuresContainersAndSigns() throws Exception {
      long id;
      List<BlockTask> plan = List.of(
         new BlockTask(1, 64, 2, Material.STONE, null, StructureKind.BUILDING, ContainerRole.GRANARY, null),
         new BlockTask(2, 64, 2, Material.OAK_SIGN, null, StructureKind.BUILDING, null, SignRole.STRUCTURE_PLAQUE),
         new BlockTask(3, 65, 2, Material.SCAFFOLDING, null, null, null, null)
      );

      try (PolityStore store = this.open()) {
         id = store.create("Completeton", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(6L), 1000L).id();
         BuildJob job = store.createBuildJob(id, WORLD, "granary", StructureKind.BUILDING, 1, 64, 2, plan, "SOUTH", null);
         BuildJob done = new BuildJob(job.id(), id, WORLD, "granary", StructureKind.BUILDING, 1, 64, 2, plan, plan.size(), job.createdAt(), "SOUTH", null, null, null);
         store.saveBuildProgress(done);
      }

      try (PolityStore store = this.open()) {
         assertEquals(0, store.loadBuildJobs().size());
         List<StructureBlock> structures = store.loadStructures(id);
         assertEquals(2, structures.size());
         assertTrue(structures.stream().anyMatch(b -> b.x() == 1 && b.material() == Material.STONE && b.kind() == StructureKind.BUILDING && !b.breached()));
         List<PolityContainer> containers = store.loadContainers();
         assertEquals(1, containers.size());
         assertEquals(ContainerRole.GRANARY, containers.get(0).role());
         assertNotNull(store.structureBlock(WORLD, 1, 64, 2));
         assertFalse(store.structuresInChunk(WORLD, 0, 0).isEmpty());
      }
   }

   @Test
   void structureBlocksBreachFlagAndRepairsSurviveReopen() throws Exception {
      long id;

      try (PolityStore store = this.open()) {
         id = store.create("Wallton", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(8L), 1000L).id();
         store.registerStructureBlock(new StructureBlock(id, WORLD, 5, 70, 6, Material.STONE_BRICKS, null, StructureKind.WALL, 11L, 8, false));
         store.markStructureBreached(WORLD, 5, 70, 6, true);
         store.saveRepair(new RepairEntry(WORLD, 5, 70, 6, id, Material.STONE_BRICKS, null, StructureKind.WALL, 100L, 200L, 3));
         store.saveContainer(new PolityContainer(WORLD, 4, 64, 4, id, ContainerRole.WAREHOUSE));
         store.saveSign(new PolitySign(WORLD, 7, 64, 7, id, SignRole.NOTICE_POLITICS, "politics"));
      }

      try (PolityStore store = this.open()) {
         StructureBlock cached = store.structureBlock(WORLD, 5, 70, 6);
         assertEquals(StructureKind.WALL, cached.kind());
         assertEquals(11L, cached.blueprintId());
         assertEquals(8, cached.maxIntegrity());
         assertTrue(cached.breached());
         assertTrue(store.loadStructures(id).get(0).breached());

         RepairEntry repair = store.loadRepairs().get(0);
         assertEquals(Material.STONE_BRICKS, repair.material());
         assertEquals(StructureKind.WALL, repair.kind());
         assertEquals(100L, repair.damagedAt());
         assertEquals(200L, repair.cooldownUntil());
         assertEquals(3, repair.priority());

         assertEquals(ContainerRole.WAREHOUSE, store.loadContainers().get(0).role());
         PolitySign sign = store.loadSigns().get(0);
         assertEquals(SignRole.NOTICE_POLITICS, sign.role());
         assertEquals("politics", sign.label());
      }
   }

   @Test
   void jailsHomesLecternsHistoryConvictsDiscoveriesAndFootprintsSurviveReopen() throws Exception {
      long id;
      long homeId;
      long footprintId;

      try (PolityStore store = this.open()) {
         id = store.create("Homestead", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(9L), 1000L).id();
         store.savePlayerJail(new PolityStore.SavedPlayerJailRow(PLAYER, id, WORLD, 1.5, 64.0, 2.5, 5000L, "ROBBERY:2", "backup-1"));
         store.saveNpcJail(new PolityStore.SavedNpcJailRow(VILLAGER, id, WORLD, 3.5, 64.0, 4.5, 6000L, OffenseType.PETTY_THEFT, "backup-2"));
         HomeRecord saved = store.saveCitizenHome(new HomeRecord(0L, id, WORLD, 0, 0, 6, 6, 64, 3, 65, 3, 2, 65, 2, PLAYER, true));
         homeId = saved.id();
         assertTrue(homeId > 0);
         store.updateHomeOwner(homeId, null);
         store.saveChronicleLectern(new PolityStore.ChronicleLecternRow(id, WORLD, 8, 64, 9, 3, 1500L));
         store.recordPopulationSnapshot(id, 1000L, 12, 4, 1, 2, 1);
         store.recordPopulationSnapshot(id, 2000L, 15, 5, 0, 2, 1);
         store.saveEscapedConvict(id, PLAYER, 3000L, "jumped");
         store.markDiscovered(PLAYER, id, 4000L);
         footprintId = store.saveFootprint(id, WORLD, "house-small", -3, -3, 3, 3, 64).id();
         store.updateFootprintTier(footprintId, 3);
         store.markFootprintCompleted(id, WORLD, 0, 0);
      }

      try (PolityStore store = this.open()) {
         PolityStore.SavedPlayerJailRow pj = store.loadPlayerJails().get(0);
         assertEquals(PLAYER, pj.playerId());
         assertEquals(1.5, pj.cellX());
         assertEquals("ROBBERY:2", pj.charges());
         assertEquals("backup-1", pj.pitBackup());
         assertEquals(5000L, pj.expiresAt());

         PolityStore.SavedNpcJailRow nj = store.loadNpcJails().get(0);
         assertEquals(VILLAGER, nj.villagerId());
         assertEquals(OffenseType.PETTY_THEFT, nj.offense());
         assertEquals("backup-2", nj.pitBackup());

         HomeRecord home = store.loadCitizenHomes().get(0);
         assertEquals(homeId, home.id());
         assertEquals(id, home.polityId());
         assertEquals(2, home.bedX());
         assertNull(home.ownerId());
         assertTrue(home.vanilla());

         PolityStore.ChronicleLecternRow lectern = store.loadChronicleLecterns().get(0);
         assertEquals(3, lectern.stolenCount());
         assertEquals(1500L, lectern.lastStolenAt());

         List<PolityStore.PopulationSnapshot> history = store.loadPopulationHistory(id, 10);
         assertEquals(2, history.size());
         assertEquals(15, store.peakPopulation(id));
         assertEquals(12, store.foundingPopulation(id));

         PolityStore.EscapedConvictRow convict = store.loadEscapedConvicts().get(0);
         assertEquals(PLAYER, convict.playerId());
         assertEquals("jumped", convict.reason());

         assertTrue(store.loadDiscoveries().contains(PLAYER + ":" + id));

         BuildFootprint footprint = store.loadFootprints().get(0);
         assertEquals(footprintId, footprint.id());
         assertEquals("house-small", footprint.blueprint());
         assertEquals(3, footprint.tier());
         assertTrue(footprint.completed());

         store.deletePlayerJail(PLAYER);
         store.deleteNpcJail(VILLAGER);
         store.deleteEscapedConvict(id, PLAYER);
         store.deleteCitizenHome(homeId);
         store.deleteFootprint(footprintId);
      }

      try (PolityStore store = this.open()) {
         assertTrue(store.loadPlayerJails().isEmpty());
         assertTrue(store.loadNpcJails().isEmpty());
         assertTrue(store.loadEscapedConvicts().isEmpty());
         assertTrue(store.loadCitizenHomes().isEmpty());
         assertTrue(store.loadFootprints().isEmpty());
      }
   }

   @Test
   void chunkReleaseAndRuntimeStateDeleteSurviveReopen() throws Exception {
      long id;

      try (PolityStore store = this.open()) {
         id = store.create("Releaseton", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(10L), 1000L).id();
         assertEquals(9, store.loadChunks().size());
         assertEquals(9, store.releaseClaims(id));
         store.saveRuntimeState("w82", Map.of("keep", "1", "drop", "2"));
         store.deleteRuntimeState("w82", List.of("drop"));
      }

      try (PolityStore store = this.open()) {
         assertEquals(0, store.loadChunks().size());
         Map<String, String> state = store.loadRuntimeState("w82");
         assertEquals("1", state.get("keep"));
         assertFalse(state.containsKey("drop"));
      }
   }

   @Test
   void partialBuildProgressIsPersistedAtEightBlockCheckpoints() throws Exception {
      long id;
      long jobId;
      List<BlockTask> plan = new java.util.ArrayList<>();

      for (int i = 0; i < 20; i++) {
         plan.add(new BlockTask(i, 64, 0, Material.STONE, null, StructureKind.BUILDING, null, null));
      }

      try (PolityStore store = this.open()) {
         id = store.create("Progressville", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(12L), 1000L).id();
         BuildJob job = store.createBuildJob(id, WORLD, "long-house", StructureKind.BUILDING, 0, 64, 0, plan, "SOUTH", null);
         jobId = job.id();
         store.saveBuildProgress(new BuildJob(jobId, id, WORLD, "long-house", StructureKind.BUILDING, 0, 64, 0, plan, 8, job.createdAt(), "SOUTH", null, null, null));
      }

      try (PolityStore store = this.open()) {
         List<BuildJob> jobs = store.loadBuildJobs();
         assertEquals(1, jobs.size());
         assertEquals(8, jobs.get(0).nextBlock());
         assertEquals(20, jobs.get(0).plan().size());
      }
   }

   @Test
   void legacySchemaVersionMigratesTierOnceAndIsStamped() throws Exception {
      try (PolityStore store = this.open()) {
         store.create("Oldtown", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(13L), 1000L);
      }

      try (Connection raw = DriverManager.getConnection("jdbc:sqlite:" + this.db().toAbsolutePath()); Statement st = raw.createStatement()) {
         st.execute("UPDATE polities SET tier = 1");
         st.execute("PRAGMA user_version = 0");
      }

      try (PolityStore store = this.open()) {
         assertEquals(SettlementTier.HAMLET, store.loadPolities().get(0).tier());
      }

      try (Connection raw = DriverManager.getConnection("jdbc:sqlite:" + this.db().toAbsolutePath()); Statement st = raw.createStatement()) {
         try (java.sql.ResultSet rs = st.executeQuery("PRAGMA user_version")) {
            assertTrue(rs.next());
            assertEquals(8, rs.getInt(1));
         }
      }

      try (PolityStore store = this.open()) {
         assertEquals(SettlementTier.HAMLET, store.loadPolities().get(0).tier());
      }
   }

   @Test
   void corruptRowsAreSkippedInsteadOfBreakingStartup() throws Exception {
      long id;

      try (PolityStore store = this.open()) {
         id = store.create("Robustton", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(11L), 1000L).id();
         store.saveLeadership(new Leadership(id, PLAYER, "Mayor Ok", Faction.CIVIC_COUNCIL, 1L, 2L, List.of(RulerTrait.KIND)));
         store.saveSign(new PolitySign(WORLD, 1, 64, 1, id, SignRole.NOTICE_BUILDS, "ok"));
         store.saveFootprint(id, WORLD, "granary", -2, -2, 2, 2, 64);
      }

      try (Connection raw = DriverManager.getConnection("jdbc:sqlite:" + this.db().toAbsolutePath()); Statement st = raw.createStatement()) {
         String w = WORLD.toString();
         st.execute("INSERT INTO leadership (polity_id, leader_id, leader_name, faction, changed_at, term_ends_at, traits) VALUES (999, 'not-a-uuid', 'Bad', 'CIVIC_COUNCIL', 1, 2, 'KIND')");
         st.execute("INSERT INTO polity_signs (world_id, block_x, block_y, block_z, polity_id, role, label) VALUES ('" + w + "', 2, 64, 2, " + id + ", 'NOT_A_ROLE', 'bad')");
         st.execute("INSERT INTO build_footprints (polity_id, world_id, blueprint, min_x, min_z, max_x, max_z, base_y) VALUES (" + id + ", 'not-a-uuid', 'bad', 0, 0, 1, 1, 64)");
         st.execute("INSERT INTO trade_routes (source_polity_id, target_polity_id, resource, batch_size, active, courier_id, state) VALUES (" + id + ", " + id + ", 'food', 1, 1, 'not-a-uuid', 'IDLE')");
         st.execute("INSERT INTO escaped_convicts (polity_id, player_id, escaped_at, reason) VALUES (" + id + ", 'not-a-uuid', 1, 'x')");
      }

      try (PolityStore store = this.open()) {
         List<Leadership> leaders = store.loadLeadership();
         assertEquals(1, leaders.size());
         assertEquals("Mayor Ok", leaders.get(0).leaderName());
         assertEquals(1, store.loadSigns().size());
         assertEquals("ok", store.loadSigns().get(0).label());
         assertEquals(1, store.loadFootprints().size());
         assertEquals("granary", store.loadFootprints().get(0).blueprint());
         assertTrue(store.loadEscapedConvicts().isEmpty());
      }
   }
}
