package dev.politycraft.data;

import dev.politycraft.model.BlockTask;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.BuildJob;
import dev.politycraft.model.ChunkPos;
import dev.politycraft.model.ContainerRole;
import dev.politycraft.model.ElectionRecord;
import dev.politycraft.model.EventRecord;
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
import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;

public final class PolityStore implements AutoCloseable {
   private final Logger logger;
   private final Connection connection;
   private final ExecutorService writer = Executors.newSingleThreadExecutor(runnable -> {
      Thread thread = new Thread(runnable, "PolityCraft-SQLite");
      thread.setDaemon(true);
      return thread;
   });
   private final Map<UUID, Map<Long, StructureBlock>> structureBlockCache = new ConcurrentHashMap<>();
   private final Map<UUID, Map<Long, Map<Long, StructureBlock>>> structureChunkCache = new ConcurrentHashMap<>();

   public PolityStore(JavaPlugin plugin) throws SQLException {
      this(new File(plugin.getDataFolder(), "polities.db"), plugin.getLogger());
   }

   PolityStore(File database, Logger logger) throws SQLException {
      this.logger = logger;
      File parent = database.getParentFile();
      if (parent != null && !parent.exists() && !parent.mkdirs()) {
         throw new IllegalStateException("Could not create plugin data directory: " + parent);
      }

      this.connection = DriverManager.getConnection("jdbc:sqlite:" + database.getAbsolutePath());
      this.initSchema();
      this.warmStructureCache();
   }

   private void initSchema() throws SQLException {
      try (Statement statement = this.connection.createStatement()) {
         statement.execute("PRAGMA journal_mode=WAL");
         statement.execute("PRAGMA synchronous=NORMAL");
         statement.execute("PRAGMA temp_store=MEMORY");
         statement.execute("PRAGMA cache_size=-16000");
         statement.execute("PRAGMA busy_timeout=5000");
         statement.execute("PRAGMA foreign_keys=ON");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS polities (\n    id INTEGER PRIMARY KEY AUTOINCREMENT,\n    name TEXT NOT NULL UNIQUE COLLATE NOCASE,\n    world_id TEXT NOT NULL,\n    center_chunk_x INTEGER NOT NULL,\n    center_chunk_z INTEGER NOT NULL,\n    radius_chunks INTEGER NOT NULL,\n    founder_id TEXT NOT NULL,\n    field_color TEXT NOT NULL,\n    trim_color TEXT NOT NULL DEFAULT '',\n    trim_pattern TEXT NOT NULL DEFAULT 'border',\n    charge_color TEXT NOT NULL,\n    pattern TEXT NOT NULL,\n    treasury INTEGER NOT NULL DEFAULT 0,\n    tier INTEGER NOT NULL DEFAULT 1,\n    created_at INTEGER NOT NULL\n)\n"
         );
         this.ensureColumn(statement, "polities", "trim_color", "TEXT NOT NULL DEFAULT ''");
         this.ensureColumn(statement, "polities", "trim_pattern", "TEXT NOT NULL DEFAULT 'border'");
         this.ensureColumn(statement, "polities", "tier", "INTEGER NOT NULL DEFAULT 1");
         this.ensureColumn(statement, "polities", "ruined", "INTEGER NOT NULL DEFAULT 0");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS polity_chunks (\n    world_id TEXT NOT NULL,\n    chunk_x INTEGER NOT NULL,\n    chunk_z INTEGER NOT NULL,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    is_capital INTEGER NOT NULL DEFAULT 0,\n    acquired_at INTEGER NOT NULL,\n    previous_owner_id INTEGER,\n    PRIMARY KEY (world_id, chunk_x, chunk_z)\n)\n"
         );
         statement.execute("CREATE INDEX IF NOT EXISTS idx_polity_chunks_polity ON polity_chunks(polity_id)");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS standing (\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    player_id TEXT NOT NULL,\n    crime INTEGER NOT NULL DEFAULT 0,\n    updated_at INTEGER NOT NULL,\n    PRIMARY KEY (polity_id, player_id)\n)\n"
         );
         WantedTable.create(this.connection);
         statement.execute(
            "CREATE TABLE IF NOT EXISTS settlement_state (\n    polity_id INTEGER PRIMARY KEY REFERENCES polities(id) ON DELETE CASCADE,\n    wood INTEGER NOT NULL DEFAULT 24,\n    food INTEGER NOT NULL DEFAULT 24,\n    stone INTEGER NOT NULL DEFAULT 16,\n    iron INTEGER NOT NULL DEFAULT 4,\n    stability INTEGER NOT NULL DEFAULT 75,\n    unrest INTEGER NOT NULL DEFAULT 0,\n    tax_rate INTEGER NOT NULL DEFAULT 10,\n    government TEXT NOT NULL DEFAULT 'COUNCIL',\n    ruling_faction TEXT NOT NULL DEFAULT 'CIVIC_COUNCIL',\n    last_political_event INTEGER NOT NULL DEFAULT 0,\n    last_election_at INTEGER NOT NULL DEFAULT 0,\n    next_election_at INTEGER NOT NULL DEFAULT 0\n)\n"
         );
         this.ensureColumn(statement, "settlement_state", "tax_rate", "INTEGER NOT NULL DEFAULT 10");
         this.ensureColumn(statement, "settlement_state", "ruling_faction", "TEXT NOT NULL DEFAULT 'CIVIC_COUNCIL'");
         this.ensureColumn(statement, "settlement_state", "last_election_at", "INTEGER NOT NULL DEFAULT 0");
         this.ensureColumn(statement, "settlement_state", "next_election_at", "INTEGER NOT NULL DEFAULT 0");
         this.ensureColumn(statement, "settlement_state", "approval", "INTEGER NOT NULL DEFAULT 72");
         this.ensureColumn(statement, "settlement_state", "demote_warning_at", "INTEGER NOT NULL DEFAULT 0");
         statement.execute(
            "INSERT OR IGNORE INTO settlement_state (polity_id, wood, food, stone, iron, stability, unrest, tax_rate, government, ruling_faction, approval)\n    SELECT id, 0, 0, 0, 0, 78, 0, 10, 'COUNCIL', 'CIVIC_COUNCIL', 76 FROM polities"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS faction_state (\n    polity_id INTEGER PRIMARY KEY REFERENCES polities(id) ON DELETE CASCADE,\n    civic_council INTEGER NOT NULL DEFAULT 50,\n    merchant_compact INTEGER NOT NULL DEFAULT 30,\n    iron_wardens INTEGER NOT NULL DEFAULT 20,\n    tax_level TEXT NOT NULL DEFAULT 'STANDARD',\n    trade_open INTEGER NOT NULL DEFAULT 1,\n    war_posture TEXT NOT NULL DEFAULT 'DEFENSIVE',\n    build_focus TEXT NOT NULL DEFAULT 'BALANCED'\n)\n"
         );
         statement.execute("INSERT OR IGNORE INTO faction_state (polity_id) SELECT id FROM polities");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS election_history (\n    id INTEGER PRIMARY KEY AUTOINCREMENT,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    elected_at INTEGER NOT NULL,\n    winning_faction TEXT NOT NULL,\n    leader_id TEXT NOT NULL,\n    leader_name TEXT NOT NULL,\n    civic_votes INTEGER NOT NULL,\n    merchant_votes INTEGER NOT NULL,\n    warden_votes INTEGER NOT NULL,\n    cause TEXT NOT NULL\n)\n"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS relations (\n    first_polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    second_polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    trust INTEGER NOT NULL DEFAULT 0,\n    trade_volume INTEGER NOT NULL DEFAULT 0,\n    at_war INTEGER NOT NULL DEFAULT 0,\n    peace_cooldown_until INTEGER NOT NULL DEFAULT 0,\n    PRIMARY KEY (first_polity_id, second_polity_id),\n    CHECK (first_polity_id < second_polity_id)\n)\n"
         );
         this.ensureColumn(statement, "relations", "peace_cooldown_until", "INTEGER NOT NULL DEFAULT 0");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS treaties (\n    first_polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    second_polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    kind TEXT NOT NULL,\n    formed_at INTEGER NOT NULL,\n    expires_at INTEGER NOT NULL,\n    PRIMARY KEY (first_polity_id, second_polity_id, kind),\n    CHECK (first_polity_id < second_polity_id)\n)\n"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS war_state (\n    first_polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    second_polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    attacker_id INTEGER NOT NULL,\n    defender_id INTEGER NOT NULL,\n    war_score INTEGER NOT NULL DEFAULT 0,\n    first_casualties INTEGER NOT NULL DEFAULT 0,\n    second_casualties INTEGER NOT NULL DEFAULT 0,\n    breached_blocks INTEGER NOT NULL DEFAULT 0,\n    chunks_annexed INTEGER NOT NULL DEFAULT 0,\n    started_at INTEGER NOT NULL,\n    peace_cooldown_until INTEGER NOT NULL DEFAULT 0,\n    PRIMARY KEY (first_polity_id, second_polity_id),\n    CHECK (first_polity_id < second_polity_id)\n)\n"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS trade_routes (\n    id INTEGER PRIMARY KEY AUTOINCREMENT,\n    source_polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    target_polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    resource TEXT NOT NULL,\n    batch_size INTEGER NOT NULL,\n    active INTEGER NOT NULL DEFAULT 1,\n    courier_id TEXT,\n    state TEXT NOT NULL DEFAULT 'IDLE',\n    completed_volume INTEGER NOT NULL DEFAULT 0,\n    last_dispatch_at INTEGER NOT NULL DEFAULT 0\n)\n"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS leadership (\n    polity_id INTEGER PRIMARY KEY REFERENCES polities(id) ON DELETE CASCADE,\n    leader_id TEXT NOT NULL,\n    leader_name TEXT NOT NULL,\n    faction TEXT NOT NULL DEFAULT 'CIVIC_COUNCIL',\n    changed_at INTEGER NOT NULL,\n    term_ends_at INTEGER NOT NULL DEFAULT 0\n)\n"
         );
         this.ensureColumn(statement, "leadership", "faction", "TEXT NOT NULL DEFAULT 'CIVIC_COUNCIL'");
         this.ensureColumn(statement, "leadership", "term_ends_at", "INTEGER NOT NULL DEFAULT 0");
         this.ensureColumn(statement, "leadership", "traits", "TEXT NOT NULL DEFAULT 'TRADITIONALIST'");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS build_jobs (\n    id INTEGER PRIMARY KEY AUTOINCREMENT,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    world_id TEXT NOT NULL,\n    blueprint TEXT NOT NULL,\n    structure_kind TEXT NOT NULL DEFAULT 'BUILDING',\n    site_x INTEGER NOT NULL,\n    site_y INTEGER NOT NULL,\n    site_z INTEGER NOT NULL,\n    plan TEXT NOT NULL,\n    next_block INTEGER NOT NULL DEFAULT 0,\n    created_at INTEGER NOT NULL\n)\n"
         );
         this.ensureColumn(statement, "build_jobs", "structure_kind", "TEXT NOT NULL DEFAULT 'BUILDING'");
         this.ensureColumn(statement, "build_jobs", "facing", "TEXT NOT NULL DEFAULT 'SOUTH'");
         this.ensureColumn(statement, "build_jobs", "site_sign", "TEXT");
         this.ensureColumn(statement, "build_jobs", "scaffolding", "TEXT");
         this.ensureColumn(statement, "build_jobs", "upgrade_footprint_id", "INTEGER");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS structure_blocks (\n    world_id TEXT NOT NULL,\n    block_x INTEGER NOT NULL,\n    block_y INTEGER NOT NULL,\n    block_z INTEGER NOT NULL,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    material TEXT NOT NULL,\n    block_data TEXT,\n    structure_kind TEXT NOT NULL DEFAULT 'BUILDING',\n    blueprint_id INTEGER NOT NULL DEFAULT 0,\n    max_integrity INTEGER NOT NULL DEFAULT 2,\n    breached INTEGER NOT NULL DEFAULT 0,\n    PRIMARY KEY (world_id, block_x, block_y, block_z)\n)\n"
         );
         this.ensureColumn(statement, "structure_blocks", "block_data", "TEXT");
         this.ensureColumn(statement, "structure_blocks", "structure_kind", "TEXT NOT NULL DEFAULT 'BUILDING'");
         this.ensureColumn(statement, "structure_blocks", "blueprint_id", "INTEGER NOT NULL DEFAULT 0");
         this.ensureColumn(statement, "structure_blocks", "max_integrity", "INTEGER NOT NULL DEFAULT 2");
         this.ensureColumn(statement, "structure_blocks", "breached", "INTEGER NOT NULL DEFAULT 0");
         statement.execute("CREATE INDEX IF NOT EXISTS idx_structures_polity ON structure_blocks(polity_id)");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS repair_queue (\n    world_id TEXT NOT NULL,\n    block_x INTEGER NOT NULL,\n    block_y INTEGER NOT NULL,\n    block_z INTEGER NOT NULL,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    material TEXT NOT NULL,\n    block_data TEXT,\n    structure_kind TEXT NOT NULL DEFAULT 'BUILDING',\n    damaged_at INTEGER NOT NULL,\n    cooldown_until INTEGER NOT NULL,\n    priority INTEGER NOT NULL DEFAULT 5,\n    PRIMARY KEY (world_id, block_x, block_y, block_z)\n)\n"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS polity_containers (\n    world_id TEXT NOT NULL,\n    block_x INTEGER NOT NULL,\n    block_y INTEGER NOT NULL,\n    block_z INTEGER NOT NULL,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    role TEXT NOT NULL,\n    PRIMARY KEY (world_id, block_x, block_y, block_z)\n)\n"
         );
         statement.execute("CREATE INDEX IF NOT EXISTS idx_containers_polity ON polity_containers(polity_id)");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS build_footprints (\n    id INTEGER PRIMARY KEY AUTOINCREMENT,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    world_id TEXT NOT NULL,\n    blueprint TEXT NOT NULL,\n    min_x INTEGER NOT NULL,\n    min_z INTEGER NOT NULL,\n    max_x INTEGER NOT NULL,\n    max_z INTEGER NOT NULL,\n    base_y INTEGER NOT NULL,\n    completed INTEGER NOT NULL DEFAULT 0,\n    tier INTEGER NOT NULL DEFAULT 1\n)\n"
         );
         this.ensureColumn(statement, "build_footprints", "tier", "INTEGER NOT NULL DEFAULT 1");
         statement.execute("CREATE INDEX IF NOT EXISTS idx_footprints_world ON build_footprints(world_id, polity_id)");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS polity_signs (\n    world_id TEXT NOT NULL,\n    block_x INTEGER NOT NULL,\n    block_y INTEGER NOT NULL,\n    block_z INTEGER NOT NULL,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    role TEXT NOT NULL,\n    label TEXT NOT NULL DEFAULT '',\n    PRIMARY KEY (world_id, block_x, block_y, block_z)\n)\n"
         );
         statement.execute("CREATE INDEX IF NOT EXISTS idx_signs_polity ON polity_signs(polity_id)");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS wanted_charges (\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    player_id TEXT NOT NULL,\n    offense TEXT NOT NULL,\n    count INTEGER NOT NULL DEFAULT 0,\n    PRIMARY KEY (polity_id, player_id, offense)\n)\n"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS player_jails (\n    player_id TEXT PRIMARY KEY,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    world_id TEXT NOT NULL,\n    cell_x REAL NOT NULL,\n    cell_y REAL NOT NULL,\n    cell_z REAL NOT NULL,\n    expires_at INTEGER NOT NULL,\n    charges TEXT NOT NULL DEFAULT '',\n    pit_backup TEXT NOT NULL DEFAULT ''\n)\n"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS npc_jails (\n    villager_id TEXT PRIMARY KEY,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    world_id TEXT NOT NULL,\n    cell_x REAL NOT NULL,\n    cell_y REAL NOT NULL,\n    cell_z REAL NOT NULL,\n    expires_at INTEGER NOT NULL,\n    offense TEXT NOT NULL,\n    pit_backup TEXT NOT NULL DEFAULT ''\n)\n"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS event_log (\n    id INTEGER PRIMARY KEY AUTOINCREMENT,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    code TEXT NOT NULL,\n    payload TEXT NOT NULL,\n    created_at INTEGER NOT NULL\n)\n"
         );
         statement.execute("CREATE INDEX IF NOT EXISTS idx_event_log_polity ON event_log(polity_id, created_at DESC)");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS player_discoveries (\n    player_id TEXT NOT NULL,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    discovered_at INTEGER NOT NULL,\n    PRIMARY KEY (player_id, polity_id)\n)\n"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS citizen_homes (\n    id INTEGER PRIMARY KEY AUTOINCREMENT,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    world_id TEXT NOT NULL,\n    min_x INTEGER NOT NULL,\n    min_z INTEGER NOT NULL,\n    max_x INTEGER NOT NULL,\n    max_z INTEGER NOT NULL,\n    base_y INTEGER NOT NULL,\n    door_x INTEGER NOT NULL,\n    door_y INTEGER NOT NULL,\n    door_z INTEGER NOT NULL,\n    bed_x INTEGER NOT NULL,\n    bed_y INTEGER NOT NULL,\n    bed_z INTEGER NOT NULL,\n    owner_id TEXT,\n    is_vanilla INTEGER NOT NULL DEFAULT 1,\n    UNIQUE (world_id, bed_x, bed_y, bed_z)\n)\n"
         );
         statement.execute("CREATE INDEX IF NOT EXISTS idx_homes_polity ON citizen_homes(polity_id)");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS chronicle_lecterns (\n    polity_id INTEGER PRIMARY KEY REFERENCES polities(id) ON DELETE CASCADE,\n    world_id TEXT NOT NULL,\n    x INTEGER NOT NULL,\n    y INTEGER NOT NULL,\n    z INTEGER NOT NULL,\n    stolen_count INTEGER NOT NULL DEFAULT 0,\n    last_stolen_at INTEGER NOT NULL DEFAULT 0\n)\n"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS population_history (\n    id INTEGER PRIMARY KEY AUTOINCREMENT,\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    recorded_at INTEGER NOT NULL,\n    total_pop INTEGER NOT NULL,\n    homes_count INTEGER NOT NULL DEFAULT 0,\n    homeless_count INTEGER NOT NULL DEFAULT 0,\n    guards_count INTEGER NOT NULL DEFAULT 0,\n    horse_guards_count INTEGER NOT NULL DEFAULT 0\n)\n"
         );
         statement.execute("CREATE INDEX IF NOT EXISTS idx_pop_history_polity ON population_history(polity_id, recorded_at DESC)");
         statement.execute(
            "CREATE TABLE IF NOT EXISTS escaped_convicts (\n    polity_id INTEGER NOT NULL REFERENCES polities(id) ON DELETE CASCADE,\n    player_id TEXT NOT NULL,\n    escaped_at INTEGER NOT NULL,\n    reason TEXT NOT NULL,\n    PRIMARY KEY (polity_id, player_id)\n)\n"
         );
         statement.execute(
            "CREATE TABLE IF NOT EXISTS runtime_state (\n    namespace TEXT NOT NULL,\n    state_key TEXT NOT NULL,\n    value TEXT NOT NULL,\n    updated_at INTEGER NOT NULL DEFAULT 0,\n    PRIMARY KEY (namespace, state_key)\n)\n"
         );
         int userVer = 0;

         try (ResultSet uv = statement.executeQuery("PRAGMA user_version")) {
            if (uv.next()) {
               userVer = uv.getInt(1);
            }
         }

         if (userVer < 7) {
            statement.execute("UPDATE polities SET tier = tier + 1 WHERE tier BETWEEN 1 AND 4");
            statement.execute("PRAGMA user_version = 7");
            userVer = 7;
         }

         if (userVer < 8) {
            this.backfillPolityChunks();
            statement.execute("PRAGMA user_version = 8");
         }
      }

      this.pruneEventLog(600);
   }

   private void pruneEventLog(int keepPerPolity) throws SQLException {
      int popMilestoneRetention = Math.max(10, keepPerPolity / 10);
      Map<Long, Integer> keptPerPolity = new java.util.HashMap<>();
      Map<Long, Integer> keptPopMilestones = new java.util.HashMap<>();
      List<Long> expired = new ArrayList<>();

      try (Statement query = this.connection.createStatement(); ResultSet rows = query.executeQuery("SELECT id, polity_id, code FROM event_log ORDER BY id DESC")) {
         while (rows.next()) {
            long id = rows.getLong("id");
            long polityId = rows.getLong("polity_id");
            String code = rows.getString("code");
            if ("POP_MILESTONE".equals(code)) {
               int popKept = keptPopMilestones.merge(polityId, 1, Integer::sum);
               if (popKept > popMilestoneRetention) {
                  expired.add(id);
               }
               continue;
            }

            int kept = keptPerPolity.merge(polityId, 1, Integer::sum);
            if (kept > keepPerPolity) {
               expired.add(id);
            }
         }
      }

      if (!expired.isEmpty()) {
         this.connection.setAutoCommit(false);

         try (PreparedStatement delete = this.connection.prepareStatement("DELETE FROM event_log WHERE id = ?")) {
            for (int i = 0; i < expired.size(); i++) {
               delete.setLong(1, expired.get(i));
               delete.addBatch();
               if ((i + 1) % 200 == 0) {
                  delete.executeBatch();
               }
            }

            delete.executeBatch();
            this.connection.commit();
         } catch (SQLException exception) {
            this.connection.rollback();
            throw exception;
         } finally {
            this.connection.setAutoCommit(true);
         }

         this.logger.info("Pruned " + expired.size() + " old chronicle events");
      }
   }

   private void ensureColumn(Statement statement, String table, String column, String definition) throws SQLException {
      Set<String> columns = new HashSet<>();

      try (ResultSet rs = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
         while (rs.next()) {
            columns.add(rs.getString("name"));
         }
      }

      if (!columns.contains(column)) {
         statement.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
      }
   }

   private void backfillPolityChunks() throws SQLException {
      List<Polity> polities = this.loadPolities();
      long now = System.currentTimeMillis();

      for (Polity polity : polities) {
         try (PreparedStatement check = this.connection.prepareStatement("SELECT COUNT(*) FROM polity_chunks WHERE polity_id = ?")) {
            check.setLong(1, polity.id());

            label86:
            try (ResultSet rs = check.executeQuery()) {
               if (!rs.next() || rs.getInt(1) <= 0) {
                  break label86;
               }
               continue;
            }
         }

         for (int dx = -polity.radiusChunks(); dx <= polity.radiusChunks(); dx++) {
            for (int dz = -polity.radiusChunks(); dz <= polity.radiusChunks(); dz++) {
               boolean capital = dx == 0 && dz == 0;
               this.saveChunkClaim(polity.worldId(), polity.centerChunkX() + dx, polity.centerChunkZ() + dz, polity.id(), capital, now, null);
            }
         }
      }
   }

   public synchronized List<Polity> loadPolities() throws SQLException {
      List<Polity> polities = new ArrayList<>();

      try (
         Statement statement = this.connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT * FROM polities");
      ) {
         while (rows.next()) {
            try {
               polities.add(this.mapPolity(rows));
            } catch (RuntimeException exception) {
               this.logger.warning("Skipping unreadable polity row: " + exception.getMessage());
            }
         }
      }

      return polities;
   }

   public synchronized List<PolityStore.ChunkClaimRow> loadChunks() throws SQLException {
      List<PolityStore.ChunkClaimRow> rows = new ArrayList<>();

      try (
         Statement statement = this.connection.createStatement();
         ResultSet result = statement.executeQuery("SELECT world_id, chunk_x, chunk_z, polity_id, is_capital FROM polity_chunks");
      ) {
         while (result.next()) {
            try {
               rows.add(
                  new PolityStore.ChunkClaimRow(
                     UUID.fromString(result.getString("world_id")),
                     result.getInt("chunk_x"),
                     result.getInt("chunk_z"),
                     result.getLong("polity_id"),
                     result.getInt("is_capital") != 0
                  )
               );
            } catch (RuntimeException exception) {
               this.logger.warning("Skipping unreadable chunk claim row: " + exception.getMessage());
            }
         }
      }

      return rows;
   }

   public synchronized Polity create(String name, UUID worldId, int chunkX, int chunkZ, int radius, UUID founderId, Heraldry heraldry, long termMillis) throws SQLException {
      long now = System.currentTimeMillis();
      boolean oldAuto = this.connection.getAutoCommit();
      this.connection.setAutoCommit(false);

      try (PreparedStatement insert = this.connection
            .prepareStatement(
               "INSERT INTO polities (\n    name, world_id, center_chunk_x, center_chunk_z, radius_chunks,\n    founder_id, field_color, trim_color, trim_pattern, charge_color, pattern, treasury, tier, created_at\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 1, ?)\n"
            )) {
         insert.setString(1, name);
         insert.setString(2, worldId.toString());
         insert.setInt(3, chunkX);
         insert.setInt(4, chunkZ);
         insert.setInt(5, radius);
         insert.setString(6, founderId.toString());
         insert.setString(7, heraldry.field().name());
         insert.setString(8, heraldry.trimColor().name());
         insert.setString(9, heraldry.trimPatternKey());
         insert.setString(10, heraldry.charge().name());
         insert.setString(11, heraldry.patternKey());
         insert.setLong(12, now);
         insert.executeUpdate();

         long id;
         try (
            Statement statement = this.connection.createStatement();
            ResultSet result = statement.executeQuery("SELECT last_insert_rowid()");
         ) {
            if (!result.next()) {
               throw new SQLException("SQLite did not return polity id");
            }

            id = result.getLong(1);
         }

         try (PreparedStatement state = this.connection
               .prepareStatement(
                  "INSERT INTO settlement_state (\n    polity_id, wood, food, stone, iron, stability, unrest, tax_rate,\n    government, ruling_faction, last_political_event, last_election_at, next_election_at, approval\n) VALUES (?, 0, 0, 0, 0, 78, 0, 10, 'COUNCIL', 'CIVIC_COUNCIL', 0, ?, ?, 76)\n"
               )) {
            state.setLong(1, id);
            state.setLong(2, now);
            state.setLong(3, now + termMillis);
            state.executeUpdate();
         }

         try (PreparedStatement factions = this.connection.prepareStatement("INSERT INTO faction_state (polity_id) VALUES (?)")) {
            factions.setLong(1, id);
            factions.executeUpdate();
         }

         Set<Long> claimed = new HashSet<>();

         try (PreparedStatement query = this.connection
               .prepareStatement(
                  "SELECT chunk_x, chunk_z FROM polity_chunks WHERE world_id = ? AND chunk_x BETWEEN ? AND ? AND chunk_z BETWEEN ? AND ?"
               )) {
            query.setString(1, worldId.toString());
            query.setInt(2, chunkX - radius);
            query.setInt(3, chunkX + radius);
            query.setInt(4, chunkZ - radius);
            query.setInt(5, chunkZ + radius);

            try (ResultSet rows = query.executeQuery()) {
               while (rows.next()) {
                  claimed.add(ChunkPos.pack(rows.getInt("chunk_x"), rows.getInt("chunk_z")));
               }
            }
         }

         if (claimed.contains(ChunkPos.pack(chunkX, chunkZ))) {
            throw new SQLException("Chunk " + chunkX + "," + chunkZ + " is already claimed");
         }

         for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
               if (claimed.contains(ChunkPos.pack(chunkX + dx, chunkZ + dz))) {
                  continue;
               }

               this.saveChunkClaim(worldId, chunkX + dx, chunkZ + dz, id, dx == 0 && dz == 0, now, null);
            }
         }

         this.connection.commit();
         return new Polity(id, name, worldId, chunkX, chunkZ, radius, founderId, heraldry, 0L, SettlementTier.SETTLEMENT, now);
      } catch (SQLException exception) {
         this.connection.rollback();
         throw exception;
      } finally {
         this.connection.setAutoCommit(oldAuto);
      }
   }

   public synchronized void saveChunkClaim(UUID worldId, int chunkX, int chunkZ, long polityId, boolean isCapital, long acquiredAt, Long previousOwnerId) throws SQLException {
      try (PreparedStatement upsert = this.connection
            .prepareStatement(
               "INSERT INTO polity_chunks (world_id, chunk_x, chunk_z, polity_id, is_capital, acquired_at, previous_owner_id)\nVALUES (?, ?, ?, ?, ?, ?, ?)\nON CONFLICT(world_id, chunk_x, chunk_z) DO UPDATE SET\n    polity_id = excluded.polity_id,\n    is_capital = excluded.is_capital,\n    acquired_at = excluded.acquired_at,\n    previous_owner_id = excluded.previous_owner_id\n"
            )) {
         upsert.setString(1, worldId.toString());
         upsert.setInt(2, chunkX);
         upsert.setInt(3, chunkZ);
         upsert.setLong(4, polityId);
         upsert.setInt(5, isCapital ? 1 : 0);
         upsert.setLong(6, acquiredAt);
         if (previousOwnerId == null) {
            upsert.setNull(7, 4);
         } else {
            upsert.setLong(7, previousOwnerId);
         }

         upsert.executeUpdate();
      }
   }

   public synchronized boolean releaseChunkClaim(UUID worldId, int chunkX, int chunkZ, long polityId) throws SQLException {
      try (PreparedStatement delete = this.connection
            .prepareStatement("DELETE FROM polity_chunks WHERE world_id = ? AND chunk_x = ? AND chunk_z = ? AND polity_id = ?")) {
         delete.setString(1, worldId.toString());
         delete.setInt(2, chunkX);
         delete.setInt(3, chunkZ);
         delete.setLong(4, polityId);
         return delete.executeUpdate() > 0;
      }
   }

   public synchronized int releaseClaims(long polityId) throws SQLException {
      try (PreparedStatement delete = this.connection.prepareStatement("DELETE FROM polity_chunks WHERE polity_id = ?")) {
         delete.setLong(1, polityId);
         return delete.executeUpdate();
      }
   }

   public synchronized long ruinedSince(long polityId) throws SQLException {
      try (PreparedStatement query = this.connection
            .prepareStatement(
               "SELECT created_at FROM event_log WHERE polity_id = ? AND code = 'FELL_TO_ANARCHY' ORDER BY created_at DESC LIMIT 1"
            )) {
         query.setLong(1, polityId);

         try (ResultSet rows = query.executeQuery()) {
            return rows.next() ? rows.getLong(1) : 0L;
         }
      }
   }

   public synchronized void annexChunk(UUID worldId, int chunkX, int chunkZ, long previousOwnerId, long newOwnerId, long at) throws SQLException {
      boolean oldAuto = this.connection.getAutoCommit();
      this.connection.setAutoCommit(false);

      try {
         this.saveChunkClaim(worldId, chunkX, chunkZ, newOwnerId, false, at, previousOwnerId);
         int minX = chunkX << 4;
         int minZ = chunkZ << 4;

         try (PreparedStatement moveStructs = this.connection
               .prepareStatement(
                  "UPDATE structure_blocks SET polity_id = ?\nWHERE world_id = ? AND polity_id = ? AND block_x BETWEEN ? AND ? AND block_z BETWEEN ? AND ?\n"
               )) {
            moveStructs.setLong(1, newOwnerId);
            moveStructs.setString(2, worldId.toString());
            moveStructs.setLong(3, previousOwnerId);
            moveStructs.setInt(4, minX);
            moveStructs.setInt(5, minX + 15);
            moveStructs.setInt(6, minZ);
            moveStructs.setInt(7, minZ + 15);
            moveStructs.executeUpdate();
         }

         try (PreparedStatement moveContainers = this.connection
               .prepareStatement(
                  "UPDATE polity_containers SET polity_id = ?\nWHERE world_id = ? AND polity_id = ? AND block_x BETWEEN ? AND ? AND block_z BETWEEN ? AND ?\n"
               )) {
            moveContainers.setLong(1, newOwnerId);
            moveContainers.setString(2, worldId.toString());
            moveContainers.setLong(3, previousOwnerId);
            moveContainers.setInt(4, minX);
            moveContainers.setInt(5, minX + 15);
            moveContainers.setInt(6, minZ);
            moveContainers.setInt(7, minZ + 15);
            moveContainers.executeUpdate();
         }

         try (PreparedStatement moveRepairs = this.connection
               .prepareStatement(
                  "UPDATE repair_queue SET polity_id = ?\nWHERE world_id = ? AND polity_id = ? AND block_x BETWEEN ? AND ? AND block_z BETWEEN ? AND ?\n"
               )) {
            moveRepairs.setLong(1, newOwnerId);
            moveRepairs.setString(2, worldId.toString());
            moveRepairs.setLong(3, previousOwnerId);
            moveRepairs.setInt(4, minX);
            moveRepairs.setInt(5, minX + 15);
            moveRepairs.setInt(6, minZ);
            moveRepairs.setInt(7, minZ + 15);
            moveRepairs.executeUpdate();
         }

         try (PreparedStatement moveSigns = this.connection
               .prepareStatement(
                  "UPDATE polity_signs SET polity_id = ?\nWHERE world_id = ? AND polity_id = ? AND block_x BETWEEN ? AND ? AND block_z BETWEEN ? AND ?\n"
               )) {
            moveSigns.setLong(1, newOwnerId);
            moveSigns.setString(2, worldId.toString());
            moveSigns.setLong(3, previousOwnerId);
            moveSigns.setInt(4, minX);
            moveSigns.setInt(5, minX + 15);
            moveSigns.setInt(6, minZ);
            moveSigns.setInt(7, minZ + 15);
            moveSigns.executeUpdate();
         }

         try (PreparedStatement moveFootprints = this.connection
               .prepareStatement(
                  "UPDATE build_footprints SET polity_id = ?\nWHERE world_id = ? AND polity_id = ?\n  AND ((min_x + max_x) / 2) BETWEEN ? AND ?\n  AND ((min_z + max_z) / 2) BETWEEN ? AND ?\n"
               )) {
            moveFootprints.setLong(1, newOwnerId);
            moveFootprints.setString(2, worldId.toString());
            moveFootprints.setLong(3, previousOwnerId);
            moveFootprints.setInt(4, minX);
            moveFootprints.setInt(5, minX + 15);
            moveFootprints.setInt(6, minZ);
            moveFootprints.setInt(7, minZ + 15);
            moveFootprints.executeUpdate();
         }

         try (PreparedStatement moveJobs = this.connection
               .prepareStatement(
                  "UPDATE build_jobs SET polity_id = ?\nWHERE world_id = ? AND polity_id = ? AND site_x BETWEEN ? AND ? AND site_z BETWEEN ? AND ?\n"
               )) {
            moveJobs.setLong(1, newOwnerId);
            moveJobs.setString(2, worldId.toString());
            moveJobs.setLong(3, previousOwnerId);
            moveJobs.setInt(4, minX);
            moveJobs.setInt(5, minX + 15);
            moveJobs.setInt(6, minZ);
            moveJobs.setInt(7, minZ + 15);
            moveJobs.executeUpdate();
         }

         try (PreparedStatement moveHomes = this.connection
               .prepareStatement(
                  "UPDATE citizen_homes SET polity_id = ?\nWHERE world_id = ? AND polity_id = ? AND bed_x BETWEEN ? AND ? AND bed_z BETWEEN ? AND ?\n"
               )) {
            moveHomes.setLong(1, newOwnerId);
            moveHomes.setString(2, worldId.toString());
            moveHomes.setLong(3, previousOwnerId);
            moveHomes.setInt(4, minX);
            moveHomes.setInt(5, minX + 15);
            moveHomes.setInt(6, minZ);
            moveHomes.setInt(7, minZ + 15);
            moveHomes.executeUpdate();
         }

         this.connection.commit();
         Map<Long, Map<Long, StructureBlock>> worldChunks = this.structureChunkCache.get(worldId);
         if (worldChunks != null) {
            Map<Long, StructureBlock> chunkMap = worldChunks.get(packChunkKey(chunkX, chunkZ));
            if (chunkMap != null && !chunkMap.isEmpty()) {
               for (Entry<Long, StructureBlock> entry : new ArrayList<>(chunkMap.entrySet())) {
                  StructureBlock old = entry.getValue();
                  if (old.polityId() == previousOwnerId) {
                     StructureBlock moved = new StructureBlock(
                        newOwnerId,
                        old.worldId(),
                        old.x(),
                        old.y(),
                        old.z(),
                        old.material(),
                        old.blockData(),
                        old.kind(),
                        old.blueprintId(),
                        old.maxIntegrity(),
                        old.breached()
                     );
                     this.cacheStructureBlock(moved);
                  }
               }
            }
         }
      } catch (SQLException exception) {
         this.connection.rollback();
         throw exception;
      } finally {
         this.connection.setAutoCommit(oldAuto);
      }
   }

   public synchronized void updatePolityMeta(Polity polity) throws SQLException {
      try (PreparedStatement update = this.connection
            .prepareStatement(
               "UPDATE polities SET name = ?, radius_chunks = ?, tier = ?,\n    field_color = ?, trim_color = ?, trim_pattern = ?, charge_color = ?, pattern = ?,\n    created_at = ?\nWHERE id = ?\n"
            )) {
         update.setString(1, polity.name());
         update.setInt(2, polity.radiusChunks());
         update.setInt(3, polity.tier().level());
         update.setString(4, polity.heraldry().field().name());
         update.setString(5, polity.heraldry().trimColor().name());
         update.setString(6, polity.heraldry().trimPatternKey());
         update.setString(7, polity.heraldry().charge().name());
         update.setString(8, polity.heraldry().patternKey());
         update.setLong(9, polity.createdAt());
         update.setLong(10, polity.id());
         update.executeUpdate();
      }
   }

   public synchronized void saveTreasury(long polityId, long treasury) throws SQLException {
      try (PreparedStatement update = this.connection.prepareStatement("UPDATE polities SET treasury = ? WHERE id = ?")) {
         update.setLong(1, treasury);
         update.setLong(2, polityId);
         update.executeUpdate();
      }
   }

   public synchronized void renamePolity(long polityId, String name) throws SQLException {
      try (PreparedStatement update = this.connection.prepareStatement("UPDATE polities SET name = ? WHERE id = ?")) {
         update.setString(1, name);
         update.setLong(2, polityId);
         if (update.executeUpdate() != 1) {
            throw new SQLException("No polity exists with id " + polityId);
         }
      }
   }

   public synchronized void saveHeraldry(Polity polity) throws SQLException {
      this.updatePolityMeta(polity);
   }

   public synchronized List<SettlementState> loadSettlementStates() throws SQLException {
      List<SettlementState> states = new ArrayList<>();

      try (
         Statement statement = this.connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT * FROM settlement_state");
      ) {
         while (rows.next()) {
            states.add(
               new SettlementState(
                  rows.getLong("polity_id"),
                  rows.getInt("wood"),
                  rows.getInt("food"),
                  rows.getInt("stone"),
                  rows.getInt("iron"),
                  rows.getInt("stability"),
                  rows.getInt("unrest"),
                  rows.getInt("tax_rate"),
                  Government.fromString(rows.getString("government")),
                  safeFaction(rows.getString("ruling_faction")),
                  rows.getLong("last_political_event"),
                  rows.getLong("last_election_at"),
                  rows.getLong("next_election_at"),
                  rows.getInt("approval"),
                  rows.getLong("demote_warning_at")
               )
            );
         }
      }

      return states;
   }

   private static Faction safeFaction(String raw) {
      if (raw != null && !raw.isBlank()) {
         try {
            return Faction.valueOf(raw.trim().toUpperCase());
         } catch (IllegalArgumentException ignored) {
            return Faction.CIVIC_COUNCIL;
         }
      }

      return Faction.CIVIC_COUNCIL;
   }

   public void saveSettlementState(SettlementState state) throws SQLException {
      this.writer.execute(() -> {
         synchronized (this) {
            try {
               this.saveSettlementStateRow(state);
            } catch (SQLException exception) {
               this.logger.warning("Could not persist settlement state: " + exception.getMessage());
            }
         }
      });
   }

   private void saveSettlementStateRow(SettlementState state) throws SQLException {
      try (PreparedStatement update = this.connection
            .prepareStatement(
               "INSERT INTO settlement_state (\n    polity_id, wood, food, stone, iron, stability, unrest, tax_rate,\n    government, ruling_faction, last_political_event, last_election_at, next_election_at,\n    approval, demote_warning_at\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)\nON CONFLICT(polity_id) DO UPDATE SET\n    wood=excluded.wood, food=excluded.food, stone=excluded.stone, iron=excluded.iron,\n    stability=excluded.stability, unrest=excluded.unrest, tax_rate=excluded.tax_rate,\n    government=excluded.government, ruling_faction=excluded.ruling_faction,\n    last_political_event=excluded.last_political_event,\n    last_election_at=excluded.last_election_at,\n    next_election_at=excluded.next_election_at,\n    approval=excluded.approval,\n    demote_warning_at=excluded.demote_warning_at\n"
            )) {
         update.setLong(1, state.polityId());
         update.setInt(2, state.wood());
         update.setInt(3, state.food());
         update.setInt(4, state.stone());
         update.setInt(5, state.iron());
         update.setInt(6, state.stability());
         update.setInt(7, state.unrest());
         update.setInt(8, state.taxRate());
         update.setString(9, state.government().name());
         update.setString(10, state.rulingFaction().name());
         update.setLong(11, state.lastPoliticalEvent());
         update.setLong(12, state.lastElectionAt());
         update.setLong(13, state.nextElectionAt());
         update.setInt(14, state.approval());
         update.setLong(15, state.demoteWarningAt());
         update.executeUpdate();
      }
   }

   public synchronized List<FactionState> loadFactionStates() throws SQLException {
      List<FactionState> list = new ArrayList<>();

      try (
         Statement statement = this.connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT * FROM faction_state");
      ) {
         while (rows.next()) {
            list.add(
               new FactionState(
                  rows.getLong("polity_id"),
                  rows.getInt("civic_council"),
                  rows.getInt("merchant_compact"),
                  rows.getInt("iron_wardens"),
                  rows.getString("tax_level"),
                  rows.getInt("trade_open") != 0,
                  rows.getString("war_posture"),
                  rows.getString("build_focus")
               )
            );
         }
      }

      return list;
   }

   public synchronized void saveFactionState(FactionState state) throws SQLException {
      try (PreparedStatement upsert = this.connection
            .prepareStatement(
               "INSERT INTO faction_state (\n    polity_id, civic_council, merchant_compact, iron_wardens,\n    tax_level, trade_open, war_posture, build_focus\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?)\nON CONFLICT(polity_id) DO UPDATE SET\n    civic_council=excluded.civic_council,\n    merchant_compact=excluded.merchant_compact,\n    iron_wardens=excluded.iron_wardens,\n    tax_level=excluded.tax_level,\n    trade_open=excluded.trade_open,\n    war_posture=excluded.war_posture,\n    build_focus=excluded.build_focus\n"
            )) {
         upsert.setLong(1, state.polityId());
         upsert.setInt(2, state.civicCouncil());
         upsert.setInt(3, state.merchantCompact());
         upsert.setInt(4, state.ironWardens());
         upsert.setString(5, state.taxLevel());
         upsert.setInt(6, state.tradeOpen() ? 1 : 0);
         upsert.setString(7, state.warPosture());
         upsert.setString(8, state.buildFocus());
         upsert.executeUpdate();
      }
   }

   public synchronized void recordElection(ElectionRecord record) throws SQLException {
      try (PreparedStatement insert = this.connection
            .prepareStatement(
               "INSERT INTO election_history (\n    polity_id, elected_at, winning_faction, leader_id, leader_name,\n    civic_votes, merchant_votes, warden_votes, cause\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)\n"
            )) {
         insert.setLong(1, record.polityId());
         insert.setLong(2, record.electedAt());
         insert.setString(3, record.winningFaction().name());
         insert.setString(4, record.leaderId().toString());
         insert.setString(5, record.leaderName());
         insert.setInt(6, record.civicVotes());
         insert.setInt(7, record.merchantVotes());
         insert.setInt(8, record.wardenVotes());
         insert.setString(9, record.cause());
         insert.executeUpdate();
      }
   }

   public synchronized List<ElectionRecord> loadRecentElections(long polityId, int limit) throws SQLException {
      List<ElectionRecord> records = new ArrayList<>();

      try (PreparedStatement query = this.connection.prepareStatement("SELECT * FROM election_history WHERE polity_id = ? ORDER BY elected_at DESC LIMIT ?\n")) {
         query.setLong(1, polityId);
         query.setInt(2, limit);

         try (ResultSet rows = query.executeQuery()) {
            while (rows.next()) {
               try {
                  records.add(
                     new ElectionRecord(
                        rows.getLong("id"),
                        rows.getLong("polity_id"),
                        rows.getLong("elected_at"),
                        Faction.valueOf(rows.getString("winning_faction")),
                        UUID.fromString(rows.getString("leader_id")),
                        rows.getString("leader_name"),
                        rows.getInt("civic_votes"),
                        rows.getInt("merchant_votes"),
                        rows.getInt("warden_votes"),
                        rows.getString("cause")
                     )
                  );
               } catch (RuntimeException exception) {
                  this.logger.warning("Skipping unreadable election row (polity " + polityId + "): " + exception.getMessage());
               }
            }
         }
      }

      return records;
   }

   public synchronized List<Leadership> loadLeadership() throws SQLException {
      List<Leadership> leaders = new ArrayList<>();

      try (
         Statement statement = this.connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT * FROM leadership");
      ) {
         while (rows.next()) {
            try {
               leaders.add(
                  new Leadership(
                     rows.getLong("polity_id"),
                     UUID.fromString(rows.getString("leader_id")),
                     rows.getString("leader_name"),
                     Faction.valueOf(rows.getString("faction")),
                     rows.getLong("changed_at"),
                     rows.getLong("term_ends_at"),
                     RulerTrait.parseCsv(rows.getString("traits"))
                  )
               );
            } catch (RuntimeException exception) {
               this.logger.warning("Skipping unreadable leadership row: " + exception.getMessage());
            }
         }
      }

      return leaders;
   }

   public synchronized void saveLeadership(Leadership leadership) throws SQLException {
      try (PreparedStatement update = this.connection
            .prepareStatement(
               "INSERT INTO leadership (polity_id, leader_id, leader_name, faction, changed_at, term_ends_at, traits)\nVALUES (?, ?, ?, ?, ?, ?, ?)\nON CONFLICT(polity_id) DO UPDATE SET\n    leader_id=excluded.leader_id,\n    leader_name=excluded.leader_name,\n    faction=excluded.faction,\n    changed_at=excluded.changed_at,\n    term_ends_at=excluded.term_ends_at,\n    traits=excluded.traits\n"
            )) {
         update.setLong(1, leadership.polityId());
         update.setString(2, leadership.leaderId().toString());
         update.setString(3, leadership.leaderName());
         update.setString(4, leadership.faction().name());
         update.setLong(5, leadership.changedAt());
         update.setLong(6, leadership.termEndsAt());
         update.setString(7, leadership.traitsCsv());
         update.executeUpdate();
      }
   }

   public synchronized List<Relation> loadRelations() throws SQLException {
      List<Relation> relations = new ArrayList<>();

      try (
         Statement statement = this.connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT * FROM relations");
      ) {
         while (rows.next()) {
            relations.add(
               new Relation(
                  rows.getLong("first_polity_id"),
                  rows.getLong("second_polity_id"),
                  rows.getInt("trust"),
                  rows.getInt("trade_volume"),
                  rows.getInt("at_war") != 0,
                  rows.getLong("peace_cooldown_until")
               )
            );
         }
      }

      return relations;
   }

   public synchronized void saveRelation(Relation relation) throws SQLException {
      if (relation.firstPolityId() == relation.secondPolityId()) {
         throw new IllegalArgumentException("A polity cannot relate to itself");
      }

      this.saveRelationRow(relation);
   }

   private void saveRelationRow(Relation relation) throws SQLException {
      try (PreparedStatement update = this.connection
            .prepareStatement(
               "INSERT INTO relations (first_polity_id, second_polity_id, trust, trade_volume, at_war, peace_cooldown_until)\nVALUES (?, ?, ?, ?, ?, ?)\nON CONFLICT(first_polity_id, second_polity_id) DO UPDATE SET\n    trust=excluded.trust, trade_volume=excluded.trade_volume,\n    at_war=excluded.at_war, peace_cooldown_until=excluded.peace_cooldown_until\n"
            )) {
         update.setLong(1, relation.firstPolityId());
         update.setLong(2, relation.secondPolityId());
         update.setInt(3, relation.trust());
         update.setInt(4, relation.tradeVolume());
         update.setInt(5, relation.atWar() ? 1 : 0);
         update.setLong(6, relation.peaceCooldownUntil());
         update.executeUpdate();
      }
   }

   public synchronized List<Treaty> loadTreaties() throws SQLException {
      List<Treaty> treaties = new ArrayList<>();

      try (
         Statement statement = this.connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT * FROM treaties");
      ) {
         while (rows.next()) {
            treaties.add(
               new Treaty(
                  rows.getLong("first_polity_id"),
                  rows.getLong("second_polity_id"),
                  rows.getString("kind"),
                  rows.getLong("formed_at"),
                  rows.getLong("expires_at")
               )
            );
         }
      }

      return treaties;
   }

   public synchronized void saveTreaty(Treaty treaty) throws SQLException {
      try (PreparedStatement upsert = this.connection
            .prepareStatement(
               "INSERT INTO treaties (first_polity_id, second_polity_id, kind, formed_at, expires_at)\nVALUES (?, ?, ?, ?, ?)\nON CONFLICT(first_polity_id, second_polity_id, kind) DO UPDATE SET\n    formed_at=excluded.formed_at, expires_at=excluded.expires_at\n"
            )) {
         upsert.setLong(1, treaty.firstPolityId());
         upsert.setLong(2, treaty.secondPolityId());
         upsert.setString(3, treaty.kind());
         upsert.setLong(4, treaty.formedAt());
         upsert.setLong(5, treaty.expiresAt());
         upsert.executeUpdate();
      }
   }

   public synchronized void deleteTreaty(long firstPolityId, long secondPolityId, String kind) throws SQLException {
      try (PreparedStatement delete = this.connection
            .prepareStatement("DELETE FROM treaties WHERE first_polity_id = ? AND second_polity_id = ? AND kind = ?")) {
         delete.setLong(1, Math.min(firstPolityId, secondPolityId));
         delete.setLong(2, Math.max(firstPolityId, secondPolityId));
         delete.setString(3, kind);
         delete.executeUpdate();
      }
   }

   public synchronized void deleteFootprint(long footprintId) throws SQLException {
      try (PreparedStatement delete = this.connection.prepareStatement("DELETE FROM build_footprints WHERE id = ?")) {
         delete.setLong(1, footprintId);
         delete.executeUpdate();
      }
   }

   public synchronized void deleteBuildJob(long jobId) throws SQLException {
      try (PreparedStatement delete = this.connection.prepareStatement("DELETE FROM build_jobs WHERE id = ?")) {
         delete.setLong(1, jobId);
         delete.executeUpdate();
      }
   }

   public synchronized void deleteStructureBlocksInBox(UUID worldId, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) throws SQLException {
      try (PreparedStatement delete = this.connection
            .prepareStatement(
               "DELETE FROM structure_blocks WHERE world_id = ? AND block_x BETWEEN ? AND ? AND block_y BETWEEN ? AND ? AND block_z BETWEEN ? AND ?"
            )) {
         delete.setString(1, worldId.toString());
         delete.setInt(2, minX);
         delete.setInt(3, maxX);
         delete.setInt(4, minY);
         delete.setInt(5, maxY);
         delete.setInt(6, minZ);
         delete.setInt(7, maxZ);
         delete.executeUpdate();
      }

      Map<Long, StructureBlock> byBlock = this.structureBlockCache.get(worldId);
      Map<Long, Map<Long, StructureBlock>> worldChunks = this.structureChunkCache.get(worldId);
      if (worldChunks != null) {
         for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
               Map<Long, StructureBlock> chunkMap = worldChunks.get(packChunkKey(cx, cz));
               if (chunkMap == null) {
                  continue;
               }

               for (Entry<Long, StructureBlock> entry : new ArrayList<>(chunkMap.entrySet())) {
                  StructureBlock block = entry.getValue();
                  if (block.x() >= minX
                     && block.x() <= maxX
                     && block.y() >= minY
                     && block.y() <= maxY
                     && block.z() >= minZ
                     && block.z() <= maxZ) {
                     chunkMap.remove(entry.getKey());
                     if (byBlock != null) {
                        byBlock.remove(entry.getKey());
                     }
                  }
               }
            }
         }
      }
   }

   public synchronized void deleteStructureBlock(UUID worldId, int x, int y, int z) throws SQLException {
      try (PreparedStatement delete = this.connection
            .prepareStatement(
               "DELETE FROM structure_blocks WHERE world_id = ? AND block_x = ? AND block_y = ? AND block_z = ?"
            )) {
         delete.setString(1, worldId.toString());
         delete.setInt(2, x);
         delete.setInt(3, y);
         delete.setInt(4, z);
         delete.executeUpdate();
      }

      long blockKey = packBlockKey(x, y, z);
      Map<Long, StructureBlock> byBlock = this.structureBlockCache.get(worldId);
      if (byBlock != null) {
         byBlock.remove(blockKey);
      }

      Map<Long, Map<Long, StructureBlock>> worldChunks = this.structureChunkCache.get(worldId);
      if (worldChunks != null) {
         Map<Long, StructureBlock> chunkMap = worldChunks.get(packChunkKey(x >> 4, z >> 4));
         if (chunkMap != null) {
            chunkMap.remove(blockKey);
         }
      }
   }

   public synchronized List<WarState> loadWars() throws SQLException {
      List<WarState> list = new ArrayList<>();

      try (
         Statement statement = this.connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT * FROM war_state");
      ) {
         while (rows.next()) {
            list.add(
               new WarState(
                  rows.getLong("first_polity_id"),
                  rows.getLong("second_polity_id"),
                  rows.getLong("attacker_id"),
                  rows.getLong("defender_id"),
                  rows.getInt("war_score"),
                  rows.getInt("first_casualties"),
                  rows.getInt("second_casualties"),
                  rows.getInt("breached_blocks"),
                  rows.getInt("chunks_annexed"),
                  rows.getLong("started_at"),
                  rows.getLong("peace_cooldown_until")
               )
            );
         }
      }

      return list;
   }

   public synchronized void saveWar(WarState war) throws SQLException {
      try (PreparedStatement upsert = this.connection
            .prepareStatement(
               "INSERT INTO war_state (\n    first_polity_id, second_polity_id, attacker_id, defender_id, war_score,\n    first_casualties, second_casualties, breached_blocks, chunks_annexed,\n    started_at, peace_cooldown_until\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)\nON CONFLICT(first_polity_id, second_polity_id) DO UPDATE SET\n    attacker_id=excluded.attacker_id, defender_id=excluded.defender_id,\n    war_score=excluded.war_score, first_casualties=excluded.first_casualties,\n    second_casualties=excluded.second_casualties, breached_blocks=excluded.breached_blocks,\n    chunks_annexed=excluded.chunks_annexed, started_at=excluded.started_at,\n    peace_cooldown_until=excluded.peace_cooldown_until\n"
            )) {
         upsert.setLong(1, war.firstPolityId());
         upsert.setLong(2, war.secondPolityId());
         upsert.setLong(3, war.attackerId());
         upsert.setLong(4, war.defenderId());
         upsert.setInt(5, war.warScore());
         upsert.setInt(6, war.firstCasualties());
         upsert.setInt(7, war.secondCasualties());
         upsert.setInt(8, war.breachedBlocks());
         upsert.setInt(9, war.chunksAnnexed());
         upsert.setLong(10, war.startedAt());
         upsert.setLong(11, war.peaceCooldownUntil());
         upsert.executeUpdate();
      }
   }

   public synchronized void deleteWar(long firstId, long secondId) throws SQLException {
      long a = Math.min(firstId, secondId);
      long b = Math.max(firstId, secondId);

      try (PreparedStatement delete = this.connection.prepareStatement("DELETE FROM war_state WHERE first_polity_id = ? AND second_polity_id = ?")) {
         delete.setLong(1, a);
         delete.setLong(2, b);
         delete.executeUpdate();
      }
   }

   public synchronized List<TradeRoute> loadTradeRoutes() throws SQLException {
      List<TradeRoute> routes = new ArrayList<>();

      try (
         Statement statement = this.connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT * FROM trade_routes");
      ) {
         while (rows.next()) {
            String courier = rows.getString("courier_id");
            try {
               routes.add(
                  new TradeRoute(
                     rows.getLong("id"),
                     rows.getLong("source_polity_id"),
                     rows.getLong("target_polity_id"),
                     rows.getString("resource"),
                     rows.getInt("batch_size"),
                     rows.getInt("active") != 0,
                     courier != null && !courier.isBlank() ? UUID.fromString(courier) : null,
                     rows.getString("state"),
                     rows.getInt("completed_volume"),
                     rows.getLong("last_dispatch_at")
                  )
               );
            } catch (RuntimeException exception) {
               this.logger.warning("Skipping unreadable trade route row: " + exception.getMessage());
            }
         }
      }

      return routes;
   }

   public synchronized TradeRoute createTradeRoute(long sourceId, long targetId, String resource, int batchSize) throws SQLException {
      try (PreparedStatement insert = this.connection
            .prepareStatement(
               "INSERT INTO trade_routes (source_polity_id, target_polity_id, resource, batch_size, active, state)\nVALUES (?, ?, ?, ?, 1, 'IDLE')\n"
            )) {
         insert.setLong(1, sourceId);
         insert.setLong(2, targetId);
         insert.setString(3, resource);
         insert.setInt(4, batchSize);
         insert.executeUpdate();
      }

      try (
         Statement statement = this.connection.createStatement();
         ResultSet rs = statement.executeQuery("SELECT last_insert_rowid()");
      ) {
         if (!rs.next()) {
            throw new SQLException("SQLite did not return trade route id");
         } else {
            return new TradeRoute(rs.getLong(1), sourceId, targetId, resource, batchSize, true, null, "IDLE", 0, 0L);
         }
      }
   }

   public synchronized void saveTradeRoute(TradeRoute route) throws SQLException {
      try (PreparedStatement update = this.connection
            .prepareStatement("UPDATE trade_routes SET active = ?, courier_id = ?, state = ?, completed_volume = ?, last_dispatch_at = ?\nWHERE id = ?\n")) {
         update.setInt(1, route.active() ? 1 : 0);
         if (route.courierId() == null) {
            update.setNull(2, 12);
         } else {
            update.setString(2, route.courierId().toString());
         }

         update.setString(3, route.state());
         update.setInt(4, route.completedVolume());
         update.setLong(5, route.lastDispatchAt());
         update.setLong(6, route.id());
         update.executeUpdate();
      }
   }

   public synchronized void saveTrade(SettlementState recipient, Relation relation) throws SQLException {
      boolean oldAuto = this.connection.getAutoCommit();
      this.connection.setAutoCommit(false);

      try {
         this.saveSettlementStateRow(recipient);
         this.saveRelationRow(relation);
         this.connection.commit();
      } catch (SQLException exception) {
         this.connection.rollback();
         throw exception;
      } finally {
         this.connection.setAutoCommit(oldAuto);
      }
   }

   public synchronized void saveCapture(SettlementState defender, SettlementState attacker, Relation relation) throws SQLException {
      boolean oldAuto = this.connection.getAutoCommit();
      this.connection.setAutoCommit(false);

      try {
         this.saveSettlementStateRow(defender);
         this.saveSettlementStateRow(attacker);
         this.saveRelationRow(relation);
         this.connection.commit();
      } catch (SQLException exception) {
         this.connection.rollback();
         throw exception;
      } finally {
         this.connection.setAutoCommit(oldAuto);
      }
   }

   public synchronized List<BuildJob> loadBuildJobs() throws SQLException {
      List<BuildJob> jobs = new ArrayList<>();

      try (
         Statement statement = this.connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT * FROM build_jobs ORDER BY id");
      ) {
         while (rows.next()) {
            long rawId = rows.getLong("id");

            try {
               long rawUpgrade = rows.getLong("upgrade_footprint_id");
               Long upgradeFp = rows.wasNull() ? null : rawUpgrade;
               String facing = rows.getString("facing");
               jobs.add(
                  new BuildJob(
                     rawId,
                     rows.getLong("polity_id"),
                     UUID.fromString(rows.getString("world_id")),
                     rows.getString("blueprint"),
                     safeKind(rows.getString("structure_kind")),
                     rows.getInt("site_x"),
                     rows.getInt("site_y"),
                     rows.getInt("site_z"),
                     parsePlan(rows.getString("plan")),
                     rows.getInt("next_block"),
                     rows.getLong("created_at"),
                     facing != null && !facing.isBlank() ? facing : "SOUTH",
                     rows.getString("site_sign"),
                     rows.getString("scaffolding"),
                     upgradeFp
                  )
               );
            } catch (SQLException | RuntimeException exception) {
               this.logger.warning("Skipping unreadable build job #" + rawId + ": " + exception.getMessage());
            }
         }
      }

      return jobs;
   }

   public synchronized BuildJob createBuildJob(
      long polityId, UUID worldId, String blueprint, StructureKind kind, int siteX, int siteY, int siteZ, List<BlockTask> plan
   ) throws SQLException {
      return this.createBuildJob(polityId, worldId, blueprint, kind, siteX, siteY, siteZ, plan, "SOUTH", null);
   }

   public synchronized BuildJob createBuildJob(
      long polityId,
      UUID worldId,
      String blueprint,
      StructureKind kind,
      int siteX,
      int siteY,
      int siteZ,
      List<BlockTask> plan,
      String facing,
      Long upgradeFootprintId
   ) throws SQLException {
      long now = System.currentTimeMillis();
      String encoded = encodePlan(plan);
      String dir = facing != null && !facing.isBlank() ? facing : "SOUTH";

      try (PreparedStatement insert = this.connection
            .prepareStatement(
               "INSERT INTO build_jobs (\n    polity_id, world_id, blueprint, structure_kind, site_x, site_y, site_z, plan, created_at,\n    facing, upgrade_footprint_id\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)\n"
            )) {
         insert.setLong(1, polityId);
         insert.setString(2, worldId.toString());
         insert.setString(3, blueprint);
         insert.setString(4, kind.name());
         insert.setInt(5, siteX);
         insert.setInt(6, siteY);
         insert.setInt(7, siteZ);
         insert.setString(8, encoded);
         insert.setLong(9, now);
         insert.setString(10, dir);
         if (upgradeFootprintId == null) {
            insert.setNull(11, 4);
         } else {
            insert.setLong(11, upgradeFootprintId);
         }

         insert.executeUpdate();
      }

      try (
         Statement statement = this.connection.createStatement();
         ResultSet rs = statement.executeQuery("SELECT last_insert_rowid()");
      ) {
         if (!rs.next()) {
            throw new SQLException("SQLite did not return build job id");
         } else {
            return new BuildJob(
               rs.getLong(1), polityId, worldId, blueprint, kind, siteX, siteY, siteZ, List.copyOf(plan), 0, now, dir, null, null, upgradeFootprintId
            );
         }
      }
   }

   public synchronized void saveBuildMeta(BuildJob job) throws SQLException {
      try (PreparedStatement update = this.connection
            .prepareStatement("UPDATE build_jobs SET facing = ?, site_sign = ?, scaffolding = ?, upgrade_footprint_id = ?\nWHERE id = ?\n")) {
         update.setString(1, job.facing() != null && !job.facing().isBlank() ? job.facing() : "SOUTH");
         if (job.siteSign() == null) {
            update.setNull(2, 12);
         } else {
            update.setString(2, job.siteSign());
         }

         if (job.scaffolding() == null) {
            update.setNull(3, 12);
         } else {
            update.setString(3, job.scaffolding());
         }

         if (job.upgradeFootprintId() == null) {
            update.setNull(4, 4);
         } else {
            update.setLong(4, job.upgradeFootprintId());
         }

         update.setLong(5, job.id());
         update.executeUpdate();
      }
   }

   public void saveBuildProgress(BuildJob job) throws SQLException {
      if (job.nextBlock() >= job.plan().size()) {
         this.cacheStructurePlan(job);
         this.writer.execute(() -> {
            synchronized (this) {
               try {
                  boolean oldAuto = this.connection.getAutoCommit();
                  this.connection.setAutoCommit(false);

                  try {
                     this.insertStructurePlanSqlOnly(job);

                     try (PreparedStatement delete = this.connection.prepareStatement("DELETE FROM build_jobs WHERE id = ?")) {
                        delete.setLong(1, job.id());
                        delete.executeUpdate();
                     }

                     this.connection.commit();
                  } catch (SQLException exception) {
                     this.connection.rollback();
                     throw exception;
                  } finally {
                     this.connection.setAutoCommit(oldAuto);
                  }
               } catch (SQLException exception) {
                  this.logger.warning("Could not finalize build job #" + job.id() + ": " + exception.getMessage());
               }
            }
         });
      } else if ((job.nextBlock() & 7) == 0) {
         int progress = job.nextBlock();
         long jobId = job.id();
         this.writer.execute(() -> {
            synchronized (this) {
               try (PreparedStatement update = this.connection.prepareStatement("UPDATE build_jobs SET next_block = ? WHERE id = ?")) {
                  update.setInt(1, progress);
                  update.setLong(2, jobId);
                  update.executeUpdate();
               } catch (SQLException exception) {
                  this.logger.warning("Could not persist build progress #" + jobId + ": " + exception.getMessage());
               }
            }
         });
      }
   }

   private void cacheStructurePlan(BuildJob job) {
      for (BlockTask task : job.plan()) {
         if (task.material() != Material.AIR && task.material() != Material.SCAFFOLDING) {
            StructureKind k = task.kind() == null ? job.kind() : task.kind();
            this.cacheStructureBlock(
               new StructureBlock(
                  job.polityId(), job.worldId(), task.x(), task.y(), task.z(), task.material(), task.blockData(), k, job.id(), k.defaultIntegrity(), false
               )
            );
         }
      }
   }

   private void insertStructurePlanSqlOnly(BuildJob job) throws SQLException {
      try (
         PreparedStatement insert = this.connection
            .prepareStatement(
               "INSERT OR REPLACE INTO structure_blocks (\n    world_id, block_x, block_y, block_z, polity_id, material,\n    block_data, structure_kind, blueprint_id, max_integrity, breached\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)\n"
            );
         PreparedStatement containerInsert = this.connection
            .prepareStatement("INSERT OR REPLACE INTO polity_containers (world_id, block_x, block_y, block_z, polity_id, role)\nVALUES (?, ?, ?, ?, ?, ?)\n");
         PreparedStatement signInsert = this.connection
            .prepareStatement(
               "INSERT OR REPLACE INTO polity_signs (world_id, block_x, block_y, block_z, polity_id, role, label)\nVALUES (?, ?, ?, ?, ?, ?, ?)\n"
            );
      ) {
         for (BlockTask task : job.plan()) {
            if (task.material() != Material.AIR && task.material() != Material.SCAFFOLDING) {
               StructureKind k = task.kind() == null ? job.kind() : task.kind();
               insert.setString(1, job.worldId().toString());
               insert.setInt(2, task.x());
               insert.setInt(3, task.y());
               insert.setInt(4, task.z());
               insert.setLong(5, job.polityId());
               insert.setString(6, task.material().name());
               insert.setString(7, task.blockData());
               insert.setString(8, k.name());
               insert.setLong(9, job.id());
               insert.setInt(10, k.defaultIntegrity());
               insert.addBatch();
               if (task.containerRole() != null) {
                  containerInsert.setString(1, job.worldId().toString());
                  containerInsert.setInt(2, task.x());
                  containerInsert.setInt(3, task.y());
                  containerInsert.setInt(4, task.z());
                  containerInsert.setLong(5, job.polityId());
                  containerInsert.setString(6, task.containerRole().name());
                  containerInsert.addBatch();
               }

               if (task.signRole() != null) {
                  signInsert.setString(1, job.worldId().toString());
                  signInsert.setInt(2, task.x());
                  signInsert.setInt(3, task.y());
                  signInsert.setInt(4, task.z());
                  signInsert.setLong(5, job.polityId());
                  signInsert.setString(6, task.signRole().name());
                  signInsert.setString(7, job.blueprint());
                  signInsert.addBatch();
               }
            }
         }

         insert.executeBatch();
         containerInsert.executeBatch();
         signInsert.executeBatch();
      }
   }

   public synchronized void registerStructureBlock(StructureBlock block) throws SQLException {
      try (PreparedStatement insert = this.connection
            .prepareStatement(
               "INSERT OR REPLACE INTO structure_blocks (\n    world_id, block_x, block_y, block_z, polity_id, material,\n    block_data, structure_kind, blueprint_id, max_integrity, breached\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)\n"
            )) {
         insert.setString(1, block.worldId().toString());
         insert.setInt(2, block.x());
         insert.setInt(3, block.y());
         insert.setInt(4, block.z());
         insert.setLong(5, block.polityId());
         insert.setString(6, block.material().name());
         insert.setString(7, block.blockData());
         insert.setString(8, block.kind().name());
         insert.setLong(9, block.blueprintId());
         insert.setInt(10, block.maxIntegrity());
         insert.setInt(11, block.breached() ? 1 : 0);
         insert.executeUpdate();
      }

      this.cacheStructureBlock(block);
   }

   public synchronized void markStructureBreached(UUID worldId, int x, int y, int z, boolean breached) throws SQLException {
      try (PreparedStatement update = this.connection
            .prepareStatement("UPDATE structure_blocks SET breached = ?\nWHERE world_id = ? AND block_x = ? AND block_y = ? AND block_z = ?\n")) {
         update.setInt(1, breached ? 1 : 0);
         update.setString(2, worldId.toString());
         update.setInt(3, x);
         update.setInt(4, y);
         update.setInt(5, z);
         update.executeUpdate();
      }

      Map<Long, StructureBlock> byBlock = this.structureBlockCache.get(worldId);
      if (byBlock != null) {
         StructureBlock old = byBlock.get(packBlockKey(x, y, z));
         if (old != null) {
            this.cacheStructureBlock(
               new StructureBlock(
                  old.polityId(),
                  old.worldId(),
                  old.x(),
                  old.y(),
                  old.z(),
                  old.material(),
                  old.blockData(),
                  old.kind(),
                  old.blueprintId(),
                  old.maxIntegrity(),
                  breached
               )
            );
         }
      }
   }

   public synchronized List<StructureBlock> loadStructures(long polityId) throws SQLException {
      List<StructureBlock> blocks = new ArrayList<>();

      try (PreparedStatement query = this.connection.prepareStatement("SELECT * FROM structure_blocks WHERE polity_id = ?")) {
         query.setLong(1, polityId);

         try (ResultSet rows = query.executeQuery()) {
            while (rows.next()) {
               try {
                  blocks.add(this.mapStructureBlock(rows));
               } catch (RuntimeException exception) {
                  this.logger.warning("Skipping unreadable structure block row (polity " + polityId + "): " + exception.getMessage());
               }
            }
         }
      }

      return blocks;
   }

   public synchronized List<StructureBlock> loadAllStructures() throws SQLException {
      List<StructureBlock> blocks = new ArrayList<>();

      try (
         Statement query = this.connection.createStatement();
         ResultSet rows = query.executeQuery("SELECT * FROM structure_blocks");
      ) {
         while (rows.next()) {
            try {
               blocks.add(this.mapStructureBlock(rows));
            } catch (RuntimeException exception) {
               this.logger.warning("Skipping unreadable structure block row: " + exception.getMessage());
            }
         }
      }

      return blocks;
   }

   public List<StructureBlock> structuresInChunk(UUID worldId, int chunkX, int chunkZ) throws SQLException {
      Map<Long, Map<Long, StructureBlock>> worldChunks = this.structureChunkCache.get(worldId);
      if (worldChunks == null) {
         return List.of();
      }

      Map<Long, StructureBlock> chunkMap = worldChunks.get(packChunkKey(chunkX, chunkZ));
      return chunkMap != null && !chunkMap.isEmpty() ? new ArrayList<>(chunkMap.values()) : List.of();
   }

   public StructureBlock structureBlock(UUID worldId, int x, int y, int z) throws SQLException {
      Map<Long, StructureBlock> byBlock = this.structureBlockCache.get(worldId);
      return byBlock == null ? null : byBlock.get(packBlockKey(x, y, z));
   }

   private void warmStructureCache() throws SQLException {
      for (StructureBlock sb : this.loadAllStructures()) {
         this.cacheStructureBlock(sb);
      }
   }

   private void cacheStructureBlock(StructureBlock block) {
      long blockKey = packBlockKey(block.x(), block.y(), block.z());
      long chunkKey = packChunkKey(block.x() >> 4, block.z() >> 4);
      this.structureBlockCache.computeIfAbsent(block.worldId(), k -> new ConcurrentHashMap<>()).put(blockKey, block);
      this.structureChunkCache
         .computeIfAbsent(block.worldId(), k -> new ConcurrentHashMap<>())
         .computeIfAbsent(chunkKey, k -> new ConcurrentHashMap<>())
         .put(blockKey, block);
   }

   private static long packBlockKey(int x, int y, int z) {
      return (x & 67108863L) << 38 | (z & 67108863L) << 12 | y + 2048 & 4095L;
   }

   private static long packChunkKey(int cx, int cz) {
      return (long)cx << 32 | cz & 4294967295L;
   }

   public synchronized List<RepairEntry> loadRepairs() throws SQLException {
      List<RepairEntry> repairs = new ArrayList<>();

      try (
         Statement stmt = this.connection.createStatement();
         ResultSet rows = stmt.executeQuery("SELECT * FROM repair_queue");
      ) {
         while (rows.next()) {
            try {
               repairs.add(
                  new RepairEntry(
                     UUID.fromString(rows.getString("world_id")),
                     rows.getInt("block_x"),
                     rows.getInt("block_y"),
                     rows.getInt("block_z"),
                     rows.getLong("polity_id"),
                     Material.valueOf(rows.getString("material")),
                     rows.getString("block_data"),
                     safeKind(rows.getString("structure_kind")),
                     rows.getLong("damaged_at"),
                     rows.getLong("cooldown_until"),
                     rows.getInt("priority")
                  )
               );
            } catch (RuntimeException exception) {
               this.logger
                  .warning(
                     "Skipping unreadable repair row (" + rows.getString("world_id") + " " + rows.getInt("block_x") + "," + rows.getInt("block_y") + "," + rows.getInt("block_z") + "): " + exception.getMessage()
                  );
            }
         }
      }

      return repairs;
   }

   public synchronized void saveRepair(RepairEntry entry) throws SQLException {
      try (PreparedStatement upsert = this.connection
            .prepareStatement(
               "INSERT OR REPLACE INTO repair_queue (\n    world_id, block_x, block_y, block_z, polity_id, material,\n    block_data, structure_kind, damaged_at, cooldown_until, priority\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)\n"
            )) {
         upsert.setString(1, entry.worldId().toString());
         upsert.setInt(2, entry.x());
         upsert.setInt(3, entry.y());
         upsert.setInt(4, entry.z());
         upsert.setLong(5, entry.polityId());
         upsert.setString(6, entry.material().name());
         upsert.setString(7, entry.blockData());
         upsert.setString(8, entry.kind().name());
         upsert.setLong(9, entry.damagedAt());
         upsert.setLong(10, entry.cooldownUntil());
         upsert.setInt(11, entry.priority());
         upsert.executeUpdate();
      }
   }

   public synchronized void deleteRepair(UUID worldId, int x, int y, int z) throws SQLException {
      try (PreparedStatement delete = this.connection
            .prepareStatement("DELETE FROM repair_queue WHERE world_id = ? AND block_x = ? AND block_y = ? AND block_z = ?\n")) {
         delete.setString(1, worldId.toString());
         delete.setInt(2, x);
         delete.setInt(3, y);
         delete.setInt(4, z);
         delete.executeUpdate();
      }
   }

   public synchronized List<PolityContainer> loadContainers() throws SQLException {
      List<PolityContainer> list = new ArrayList<>();

      try (
         Statement stmt = this.connection.createStatement();
         ResultSet rows = stmt.executeQuery("SELECT * FROM polity_containers");
      ) {
         while (rows.next()) {
            list.add(
               new PolityContainer(
                  UUID.fromString(rows.getString("world_id")),
                  rows.getInt("block_x"),
                  rows.getInt("block_y"),
                  rows.getInt("block_z"),
                  rows.getLong("polity_id"),
                  ContainerRole.valueOf(rows.getString("role"))
               )
            );
         }
      }

      return list;
   }

   public synchronized void saveContainer(PolityContainer container) throws SQLException {
      try (PreparedStatement upsert = this.connection
            .prepareStatement("INSERT OR REPLACE INTO polity_containers (world_id, block_x, block_y, block_z, polity_id, role)\nVALUES (?, ?, ?, ?, ?, ?)\n")) {
         upsert.setString(1, container.worldId().toString());
         upsert.setInt(2, container.x());
         upsert.setInt(3, container.y());
         upsert.setInt(4, container.z());
         upsert.setLong(5, container.polityId());
         upsert.setString(6, container.role().name());
         upsert.executeUpdate();
      }
   }

   public synchronized void deleteContainer(UUID worldId, int x, int y, int z) throws SQLException {
      try (PreparedStatement delete = this.connection
            .prepareStatement("DELETE FROM polity_containers WHERE world_id = ? AND block_x = ? AND block_y = ? AND block_z = ?\n")) {
         delete.setString(1, worldId.toString());
         delete.setInt(2, x);
         delete.setInt(3, y);
         delete.setInt(4, z);
         delete.executeUpdate();
      }
   }

   public synchronized List<PolityStore.StandingRow> loadStanding() throws SQLException {
      List<PolityStore.StandingRow> rows = new ArrayList<>();

      try (
         Statement statement = this.connection.createStatement();
         ResultSet result = statement.executeQuery("SELECT polity_id, player_id, crime, updated_at FROM standing");
      ) {
         while (result.next()) {
            rows.add(
               new PolityStore.StandingRow(
                  result.getLong("polity_id"), UUID.fromString(result.getString("player_id")), result.getInt("crime"), result.getLong("updated_at")
               )
            );
         }
      }

      return rows;
   }

   public void saveStanding(long polityId, UUID playerId, int crime, long updatedAt) {
      this.writer
         .execute(
            () -> {
               synchronized (this) {
                  try (PreparedStatement upsert = this.connection
                        .prepareStatement(
                           "INSERT INTO standing (polity_id, player_id, crime, updated_at)\nVALUES (?, ?, ?, ?)\nON CONFLICT(polity_id, player_id) DO UPDATE SET\n    crime = excluded.crime, updated_at = excluded.updated_at\n"
                        )) {
                     upsert.setLong(1, polityId);
                     upsert.setString(2, playerId.toString());
                     upsert.setInt(3, crime);
                     upsert.setLong(4, updatedAt);
                     upsert.executeUpdate();
                  } catch (SQLException exception) {
                     this.logger.severe("Could not persist player standing: " + exception.getMessage());
                  }
               }
            }
         );
   }

   public synchronized List<WantedEntry> loadWanted() throws SQLException {
      return WantedTable.load(this.connection);
   }

   public void saveWanted(long polityId, UUID playerId, long expiresAt) {
      this.writer.execute(() -> {
         synchronized (this) {
            try {
               WantedTable.save(this.connection, polityId, playerId, expiresAt);
            } catch (SQLException exception) {
               this.logger.severe("Could not persist wanted status: " + exception.getMessage());
            }
         }
      });
   }

   public void deleteWanted(long polityId, UUID playerId) {
      this.writer.execute(() -> {
         synchronized (this) {
            try {
               WantedTable.delete(this.connection, polityId, playerId);
            } catch (SQLException exception) {
               this.logger.severe("Could not clear wanted status: " + exception.getMessage());
            }
         }
      });
   }

   public void logEvent(long polityId, String code, String payload) {
      long now = System.currentTimeMillis();
      this.writer
         .execute(
            () -> {
               synchronized (this) {
                  try (PreparedStatement insert = this.connection
                        .prepareStatement("INSERT INTO event_log (polity_id, code, payload, created_at) VALUES (?, ?, ?, ?)\n")) {
                     insert.setLong(1, polityId);
                     insert.setString(2, code);
                     insert.setString(3, payload);
                     insert.setLong(4, now);
                     insert.executeUpdate();
                  } catch (SQLException exception) {
                     this.logger.warning("Could not log event " + code + ": " + exception.getMessage());
                  }
               }
            }
         );
   }

   public synchronized int highestPopMilestone(long polityId, int[] thresholds) {
      int highest = 0;

      try (PreparedStatement query = this.connection.prepareStatement(
            "SELECT payload FROM event_log WHERE polity_id = ? AND code = 'POP_MILESTONE' AND payload LIKE 'Population reached %' ORDER BY id DESC LIMIT 40")) {
         query.setLong(1, polityId);

         try (ResultSet rows = query.executeQuery()) {
            while (rows.next()) {
               String[] parts = rows.getString("payload").split(" ");

               try {
                  int reached = Integer.parseInt(parts[2]);

                  for (int t : thresholds) {
                     if (reached >= t && t > highest) {
                        highest = t;
                     }
                  }
               } catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) {
               }
            }
         }
      } catch (SQLException exception) {
         this.logger.warning("Could not read population milestones: " + exception.getMessage());
      }

      return highest;
   }

   public synchronized List<EventRecord> loadEvents(long polityId, int limit) throws SQLException {
      List<EventRecord> list = new ArrayList<>();

      try (PreparedStatement query = this.connection.prepareStatement("SELECT * FROM event_log WHERE polity_id = ? ORDER BY created_at DESC LIMIT ?")) {
         query.setLong(1, polityId);
         query.setInt(2, limit);

         try (ResultSet rows = query.executeQuery()) {
            while (rows.next()) {
               list.add(
                  new EventRecord(rows.getLong("id"), rows.getLong("polity_id"), rows.getString("code"), rows.getString("payload"), rows.getLong("created_at"))
               );
            }
         }
      }

      return list;
   }

   public synchronized Set<Long> loadRuinedPolityIds() throws SQLException {
      Set<Long> set = new HashSet<>();

      try (
         Statement stmt = this.connection.createStatement();
         ResultSet rows = stmt.executeQuery("SELECT id FROM polities WHERE ruined = 1");
      ) {
         while (rows.next()) {
            set.add(rows.getLong("id"));
         }
      }

      return set;
   }

   public synchronized void setPolityRuined(long polityId, boolean ruined) throws SQLException {
      try (PreparedStatement update = this.connection.prepareStatement("UPDATE polities SET ruined = ? WHERE id = ?")) {
         update.setInt(1, ruined ? 1 : 0);
         update.setLong(2, polityId);
         update.executeUpdate();
      }
   }

   public synchronized List<BuildFootprint> loadFootprints() throws SQLException {
      List<BuildFootprint> list = new ArrayList<>();

      try (
         Statement stmt = this.connection.createStatement();
         ResultSet rows = stmt.executeQuery("SELECT * FROM build_footprints");
      ) {
         while (rows.next()) {
            try {
               list.add(
                  new BuildFootprint(
                     rows.getLong("id"),
                     rows.getLong("polity_id"),
                     UUID.fromString(rows.getString("world_id")),
                     rows.getString("blueprint"),
                     rows.getInt("min_x"),
                     rows.getInt("min_z"),
                     rows.getInt("max_x"),
                     rows.getInt("max_z"),
                     rows.getInt("base_y"),
                     rows.getInt("completed") != 0,
                     Math.max(1, rows.getInt("tier"))
                  )
               );
            } catch (RuntimeException exception) {
               this.logger.warning("Skipping unreadable footprint row: " + exception.getMessage());
            }
         }
      }

      return list;
   }

   public synchronized BuildFootprint saveFootprint(long polityId, UUID worldId, String blueprint, int minX, int minZ, int maxX, int maxZ, int baseY) throws SQLException {
      try (PreparedStatement insert = this.connection
            .prepareStatement(
               "INSERT INTO build_footprints (polity_id, world_id, blueprint, min_x, min_z, max_x, max_z, base_y, completed, tier)\nVALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 1)\n"
            )) {
         insert.setLong(1, polityId);
         insert.setString(2, worldId.toString());
         insert.setString(3, blueprint);
         insert.setInt(4, minX);
         insert.setInt(5, minZ);
         insert.setInt(6, maxX);
         insert.setInt(7, maxZ);
         insert.setInt(8, baseY);
         insert.executeUpdate();
      }

      try (
         Statement stmt = this.connection.createStatement();
         ResultSet rs = stmt.executeQuery("SELECT last_insert_rowid()");
      ) {
         long id = rs.next() ? rs.getLong(1) : 0L;
         return new BuildFootprint(id, polityId, worldId, blueprint, minX, minZ, maxX, maxZ, baseY, false, 1);
      }
   }

   public void updateFootprintTier(long footprintId, int tier) throws SQLException {
      int clamped = Math.max(1, Math.min(3, tier));
      this.writer.execute(() -> {
         synchronized (this) {
            try (PreparedStatement update = this.connection.prepareStatement("UPDATE build_footprints SET tier = ? WHERE id = ?")) {
               update.setInt(1, clamped);
               update.setLong(2, footprintId);
               update.executeUpdate();
            } catch (SQLException exception) {
               this.logger.warning("Could not update footprint tier: " + exception.getMessage());
            }
         }
      });
   }

   public void markFootprintCompleted(long polityId, UUID worldId, int x, int z) throws SQLException {
      this.writer
         .execute(
            () -> {
               synchronized (this) {
                  try (PreparedStatement update = this.connection
                        .prepareStatement(
                           "UPDATE build_footprints SET completed = 1\nWHERE polity_id = ? AND world_id = ? AND min_x <= ? AND max_x >= ? AND min_z <= ? AND max_z >= ?\n"
                        )) {
                     update.setLong(1, polityId);
                     update.setString(2, worldId.toString());
                     update.setInt(3, x);
                     update.setInt(4, x);
                     update.setInt(5, z);
                     update.setInt(6, z);
                     update.executeUpdate();
                  } catch (SQLException exception) {
                     this.logger.warning("Could not mark footprint completed: " + exception.getMessage());
                  }
               }
            }
         );
   }

   public synchronized List<PolitySign> loadSigns() throws SQLException {
      List<PolitySign> list = new ArrayList<>();

      try (
         Statement stmt = this.connection.createStatement();
         ResultSet rows = stmt.executeQuery("SELECT * FROM polity_signs");
      ) {
         while (rows.next()) {
            try {
               list.add(
                  new PolitySign(
                     UUID.fromString(rows.getString("world_id")),
                     rows.getInt("block_x"),
                     rows.getInt("block_y"),
                     rows.getInt("block_z"),
                     rows.getLong("polity_id"),
                     SignRole.valueOf(rows.getString("role")),
                     rows.getString("label")
                  )
               );
            } catch (RuntimeException exception) {
               this.logger.warning("Skipping unreadable sign row: " + exception.getMessage());
            }
         }
      }

      return list;
   }

   public void saveSign(PolitySign sign) throws SQLException {
      this.writer
         .execute(
            () -> {
               synchronized (this) {
                  try (PreparedStatement upsert = this.connection
                        .prepareStatement(
                           "INSERT OR REPLACE INTO polity_signs (world_id, block_x, block_y, block_z, polity_id, role, label)\nVALUES (?, ?, ?, ?, ?, ?, ?)\n"
                        )) {
                     upsert.setString(1, sign.worldId().toString());
                     upsert.setInt(2, sign.x());
                     upsert.setInt(3, sign.y());
                     upsert.setInt(4, sign.z());
                     upsert.setLong(5, sign.polityId());
                     upsert.setString(6, sign.role().name());
                     upsert.setString(7, sign.label() == null ? "" : sign.label());
                     upsert.executeUpdate();
                  } catch (SQLException exception) {
                     this.logger.warning("Could not save sign: " + exception.getMessage());
                  }
               }
            }
         );
   }

   public synchronized void deleteSign(UUID worldId, int x, int y, int z) throws SQLException {
      try (PreparedStatement delete = this.connection
            .prepareStatement("DELETE FROM polity_signs WHERE world_id = ? AND block_x = ? AND block_y = ? AND block_z = ?\n")) {
         delete.setString(1, worldId.toString());
         delete.setInt(2, x);
         delete.setInt(3, y);
         delete.setInt(4, z);
         delete.executeUpdate();
      }
   }

   public synchronized List<WantedCharge> loadWantedCharges() throws SQLException {
      List<WantedCharge> list = new ArrayList<>();

      try (
         Statement stmt = this.connection.createStatement();
         ResultSet rows = stmt.executeQuery("SELECT polity_id, player_id, offense, count FROM wanted_charges");
      ) {
         while (rows.next()) {
            try {
               list.add(
                  new WantedCharge(
                     rows.getLong("polity_id"),
                     UUID.fromString(rows.getString("player_id")),
                     OffenseType.valueOf(rows.getString("offense")),
                     rows.getInt("count")
                  )
               );
            } catch (IllegalArgumentException var8) {
            }
         }
      }

      return list;
   }

   public void saveWantedCharge(long polityId, UUID playerId, OffenseType offense, int count) {
      this.writer
         .execute(
            () -> {
               synchronized (this) {
                  try (PreparedStatement upsert = this.connection
                        .prepareStatement(
                           "INSERT INTO wanted_charges (polity_id, player_id, offense, count)\nVALUES (?, ?, ?, ?)\nON CONFLICT(polity_id, player_id, offense) DO UPDATE SET count = excluded.count\n"
                        )) {
                     upsert.setLong(1, polityId);
                     upsert.setString(2, playerId.toString());
                     upsert.setString(3, offense.name());
                     upsert.setInt(4, count);
                     upsert.executeUpdate();
                  } catch (SQLException exception) {
                     this.logger.warning("Could not save wanted charge: " + exception.getMessage());
                  }
               }
            }
         );
   }

   public void deleteWantedCharges(long polityId, UUID playerId) {
      this.writer.execute(() -> {
         synchronized (this) {
            try (PreparedStatement delete = this.connection.prepareStatement("DELETE FROM wanted_charges WHERE polity_id = ? AND player_id = ?")) {
               delete.setLong(1, polityId);
               delete.setString(2, playerId.toString());
               delete.executeUpdate();
            } catch (SQLException exception) {
               this.logger.warning("Could not delete wanted charges: " + exception.getMessage());
            }
         }
      });
   }

   public synchronized List<PolityStore.SavedPlayerJailRow> loadPlayerJails() throws SQLException {
      List<PolityStore.SavedPlayerJailRow> list = new ArrayList<>();

      try (
         Statement stmt = this.connection.createStatement();
         ResultSet rows = stmt.executeQuery("SELECT * FROM player_jails");
      ) {
         while (rows.next()) {
            try {
               list.add(
                  new PolityStore.SavedPlayerJailRow(
                     UUID.fromString(rows.getString("player_id")),
                     rows.getLong("polity_id"),
                     UUID.fromString(rows.getString("world_id")),
                     rows.getDouble("cell_x"),
                     rows.getDouble("cell_y"),
                     rows.getDouble("cell_z"),
                     rows.getLong("expires_at"),
                     rows.getString("charges"),
                     rows.getString("pit_backup")
                  )
               );
            } catch (IllegalArgumentException var8) {
            }
         }
      }

      return list;
   }

   public void savePlayerJail(PolityStore.SavedPlayerJailRow row) {
      this.writer
         .execute(
            () -> {
               synchronized (this) {
                  try (PreparedStatement upsert = this.connection
                        .prepareStatement(
                           "INSERT INTO player_jails (\n    player_id, polity_id, world_id, cell_x, cell_y, cell_z, expires_at, charges, pit_backup\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)\nON CONFLICT(player_id) DO UPDATE SET\n    polity_id=excluded.polity_id, world_id=excluded.world_id,\n    cell_x=excluded.cell_x, cell_y=excluded.cell_y, cell_z=excluded.cell_z,\n    expires_at=excluded.expires_at, charges=excluded.charges, pit_backup=excluded.pit_backup\n"
                        )) {
                     upsert.setString(1, row.playerId().toString());
                     upsert.setLong(2, row.polityId());
                     upsert.setString(3, row.worldId().toString());
                     upsert.setDouble(4, row.cellX());
                     upsert.setDouble(5, row.cellY());
                     upsert.setDouble(6, row.cellZ());
                     upsert.setLong(7, row.expiresAt());
                     upsert.setString(8, row.charges() == null ? "" : row.charges());
                     upsert.setString(9, row.pitBackup() == null ? "" : row.pitBackup());
                     upsert.executeUpdate();
                  } catch (SQLException exception) {
                     this.logger.warning("Could not save player jail: " + exception.getMessage());
                  }
               }
            }
         );
   }

   public void deletePlayerJail(UUID playerId) {
      this.writer.execute(() -> {
         synchronized (this) {
            try (PreparedStatement delete = this.connection.prepareStatement("DELETE FROM player_jails WHERE player_id = ?")) {
               delete.setString(1, playerId.toString());
               delete.executeUpdate();
            } catch (SQLException exception) {
               this.logger.warning("Could not delete player jail: " + exception.getMessage());
            }
         }
      });
   }

   public synchronized List<PolityStore.SavedNpcJailRow> loadNpcJails() throws SQLException {
      List<PolityStore.SavedNpcJailRow> list = new ArrayList<>();

      try (
         Statement stmt = this.connection.createStatement();
         ResultSet rows = stmt.executeQuery("SELECT * FROM npc_jails");
      ) {
         while (rows.next()) {
            try {
               list.add(
                  new PolityStore.SavedNpcJailRow(
                     UUID.fromString(rows.getString("villager_id")),
                     rows.getLong("polity_id"),
                     UUID.fromString(rows.getString("world_id")),
                     rows.getDouble("cell_x"),
                     rows.getDouble("cell_y"),
                     rows.getDouble("cell_z"),
                     rows.getLong("expires_at"),
                     OffenseType.valueOf(rows.getString("offense")),
                     rows.getString("pit_backup")
                  )
               );
            } catch (IllegalArgumentException var8) {
            }
         }
      }

      return list;
   }

   public void saveNpcJail(PolityStore.SavedNpcJailRow row) {
      this.writer
         .execute(
            () -> {
               synchronized (this) {
                  try (PreparedStatement upsert = this.connection
                        .prepareStatement(
                           "INSERT INTO npc_jails (\n    villager_id, polity_id, world_id, cell_x, cell_y, cell_z, expires_at, offense, pit_backup\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)\nON CONFLICT(villager_id) DO UPDATE SET\n    polity_id=excluded.polity_id, world_id=excluded.world_id,\n    cell_x=excluded.cell_x, cell_y=excluded.cell_y, cell_z=excluded.cell_z,\n    expires_at=excluded.expires_at, offense=excluded.offense, pit_backup=excluded.pit_backup\n"
                        )) {
                     upsert.setString(1, row.villagerId().toString());
                     upsert.setLong(2, row.polityId());
                     upsert.setString(3, row.worldId().toString());
                     upsert.setDouble(4, row.cellX());
                     upsert.setDouble(5, row.cellY());
                     upsert.setDouble(6, row.cellZ());
                     upsert.setLong(7, row.expiresAt());
                     upsert.setString(8, row.offense().name());
                     upsert.setString(9, row.pitBackup() == null ? "" : row.pitBackup());
                     upsert.executeUpdate();
                  } catch (SQLException exception) {
                     this.logger.warning("Could not save NPC jail: " + exception.getMessage());
                  }
               }
            }
         );
   }

   public void deleteNpcJail(UUID villagerId) {
      this.writer.execute(() -> {
         synchronized (this) {
            try (PreparedStatement delete = this.connection.prepareStatement("DELETE FROM npc_jails WHERE villager_id = ?")) {
               delete.setString(1, villagerId.toString());
               delete.executeUpdate();
            } catch (SQLException exception) {
               this.logger.warning("Could not delete NPC jail: " + exception.getMessage());
            }
         }
      });
   }

   private static String encodePlan(List<BlockTask> plan) {
      StringBuilder sb = new StringBuilder();

      for (int i = 0; i < plan.size(); i++) {
         BlockTask task = plan.get(i);
         if (i > 0) {
            sb.append('\n');
         }

         sb.append(task.x())
            .append(',')
            .append(task.y())
            .append(',')
            .append(task.z())
            .append(',')
            .append(task.material().name())
            .append(',')
            .append(task.kind() == null ? "" : task.kind().name())
            .append(',')
            .append(task.containerRole() == null ? "" : task.containerRole().name())
            .append(',')
            .append(task.signRole() == null ? "" : task.signRole().name())
            .append(',')
            .append(task.blockData() == null ? "" : task.blockData().replace(",", ";"));
      }

      return sb.toString();
   }

   private static List<BlockTask> parsePlan(String encoded) throws SQLException {
      List<BlockTask> plan = new ArrayList<>();
      if (encoded != null && !encoded.isBlank()) {
         try {
            for (String line : encoded.split("\n")) {
               String[] parts = line.split(",", 8);
               int x = Integer.parseInt(parts[0]);
               int y = Integer.parseInt(parts[1]);
               int z = Integer.parseInt(parts[2]);
               Material mat = Material.valueOf(parts[3]);
               StructureKind kind = parts.length >= 5 && !parts[4].isBlank() ? safeKind(parts[4]) : null;
               ContainerRole role = parts.length >= 6 && !parts[5].isBlank() ? safeContainerRole(parts[5]) : null;
               SignRole signRole = parts.length >= 7 && !parts[6].isBlank() ? safeSignRole(parts[6]) : null;
               String data = parts.length >= 8 && !parts[7].isBlank() ? parts[7].replace(";", ",") : null;
               plan.add(new BlockTask(x, y, z, mat, data, kind, role, signRole));
            }

            return plan;
         } catch (RuntimeException exception) {
            throw new SQLException("Invalid build plan in SQLite", exception);
         }
      } else {
         return plan;
      }
   }

   private static StructureKind safeKind(String raw) {
      if (raw != null && !raw.isBlank()) {
         try {
            return StructureKind.valueOf(raw);
         } catch (IllegalArgumentException ignored) {
            return StructureKind.BUILDING;
         }
      } else {
         return StructureKind.BUILDING;
      }
   }

   private static ContainerRole safeContainerRole(String raw) {
      if (raw != null && !raw.isBlank()) {
         try {
            return ContainerRole.valueOf(raw);
         } catch (IllegalArgumentException ignored) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static SignRole safeSignRole(String raw) {
      if (raw != null && !raw.isBlank()) {
         try {
            return SignRole.valueOf(raw);
         } catch (IllegalArgumentException ignored) {
            return null;
         }
      } else {
         return null;
      }
   }

   private Polity mapPolity(ResultSet row) throws SQLException {
      return new Polity(
         row.getLong("id"),
         row.getString("name"),
         UUID.fromString(row.getString("world_id")),
         row.getInt("center_chunk_x"),
         row.getInt("center_chunk_z"),
         row.getInt("radius_chunks"),
         UUID.fromString(row.getString("founder_id")),
         Heraldry.fromNames(
            row.getString("field_color"), row.getString("trim_color"), row.getString("trim_pattern"), row.getString("charge_color"), row.getString("pattern")
         ),
         row.getLong("treasury"),
         SettlementTier.fromLevel(row.getInt("tier")),
         row.getLong("created_at")
      );
   }

   private StructureBlock mapStructureBlock(ResultSet row) throws SQLException {
      return new StructureBlock(
         row.getLong("polity_id"),
         UUID.fromString(row.getString("world_id")),
         row.getInt("block_x"),
         row.getInt("block_y"),
         row.getInt("block_z"),
         Material.valueOf(row.getString("material")),
         row.getString("block_data"),
         safeKind(row.getString("structure_kind")),
         row.getLong("blueprint_id"),
         row.getInt("max_integrity"),
         row.getInt("breached") != 0
      );
   }

   @Override
   public void close() throws SQLException {
      RuntimeException failure = null;
      this.writer.shutdown();

      try {
         if (!this.writer.awaitTermination(10L, TimeUnit.SECONDS)) {
            this.writer.shutdownNow();
            failure = new IllegalStateException("Timed out saving polity data");
         }
      } catch (InterruptedException exception) {
         this.writer.shutdownNow();
         Thread.currentThread().interrupt();
         failure = new IllegalStateException("Interrupted while saving polity data", exception);
      }

      try {
         this.connection.close();
      } catch (SQLException closeFailure) {
         if (failure != null) {
            failure.addSuppressed(closeFailure);
         } else {
            throw closeFailure;
         }
      }

      if (failure != null) {
         throw failure;
      }
   }

   public synchronized Set<String> loadDiscoveries() throws SQLException {
      Set<String> set = new HashSet<>();

      try (
         Statement st = this.connection.createStatement();
         ResultSet rs = st.executeQuery("SELECT player_id, polity_id FROM player_discoveries");
      ) {
         while (rs.next()) {
            set.add(rs.getString("player_id") + ":" + rs.getLong("polity_id"));
         }
      }

      return set;
   }

   public synchronized void markDiscovered(UUID playerId, long polityId, long at) throws SQLException {
      try (PreparedStatement ps = this.connection
            .prepareStatement("INSERT OR IGNORE INTO player_discoveries (player_id, polity_id, discovered_at) VALUES (?, ?, ?)")) {
         ps.setString(1, playerId.toString());
         ps.setLong(2, polityId);
         ps.setLong(3, at);
         ps.executeUpdate();
      }
   }

   public synchronized List<HomeRecord> loadCitizenHomes() throws SQLException {
      List<HomeRecord> list = new ArrayList<>();

      try (
         Statement st = this.connection.createStatement();
         ResultSet rs = st.executeQuery("SELECT * FROM citizen_homes");
      ) {
         while (rs.next()) {
            try {
               String rawOwner = rs.getString("owner_id");
               UUID owner = rawOwner != null && !rawOwner.isBlank() ? UUID.fromString(rawOwner) : null;
               list.add(
                  new HomeRecord(
                     rs.getLong("id"),
                     rs.getLong("polity_id"),
                     UUID.fromString(rs.getString("world_id")),
                     rs.getInt("min_x"),
                     rs.getInt("min_z"),
                     rs.getInt("max_x"),
                     rs.getInt("max_z"),
                     rs.getInt("base_y"),
                     rs.getInt("door_x"),
                     rs.getInt("door_y"),
                     rs.getInt("door_z"),
                     rs.getInt("bed_x"),
                     rs.getInt("bed_y"),
                     rs.getInt("bed_z"),
                     owner,
                     rs.getInt("is_vanilla") != 0
                  )
               );
            } catch (RuntimeException exception) {
               this.logger.warning("Skipping unreadable citizen home row: " + exception.getMessage());
            }
         }
      }

      return list;
   }

   public synchronized HomeRecord saveCitizenHome(HomeRecord home) throws SQLException {
      try (PreparedStatement ps = this.connection
            .prepareStatement(
               "INSERT OR IGNORE INTO citizen_homes (\n    polity_id, world_id, min_x, min_z, max_x, max_z, base_y,\n    door_x, door_y, door_z, bed_x, bed_y, bed_z, owner_id, is_vanilla\n) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)\n"
            )) {
         ps.setLong(1, home.polityId());
         ps.setString(2, home.worldId().toString());
         ps.setInt(3, home.minX());
         ps.setInt(4, home.minZ());
         ps.setInt(5, home.maxX());
         ps.setInt(6, home.maxZ());
         ps.setInt(7, home.baseY());
         ps.setInt(8, home.doorX());
         ps.setInt(9, home.doorY());
         ps.setInt(10, home.doorZ());
         ps.setInt(11, home.bedX());
         ps.setInt(12, home.bedY());
         ps.setInt(13, home.bedZ());
         if (home.ownerId() == null) {
            ps.setNull(14, 12);
         } else {
            ps.setString(14, home.ownerId().toString());
         }

         ps.setInt(15, home.vanilla() ? 1 : 0);
         ps.executeUpdate();
      }

      try (PreparedStatement q = this.connection.prepareStatement("SELECT id FROM citizen_homes WHERE world_id = ? AND bed_x = ? AND bed_y = ? AND bed_z = ?")) {
         q.setString(1, home.worldId().toString());
         q.setInt(2, home.bedX());
         q.setInt(3, home.bedY());
         q.setInt(4, home.bedZ());

         try (ResultSet rs = q.executeQuery()) {
            long id = rs.next() ? rs.getLong("id") : home.id();
            return new HomeRecord(
               id,
               home.polityId(),
               home.worldId(),
               home.minX(),
               home.minZ(),
               home.maxX(),
               home.maxZ(),
               home.baseY(),
               home.doorX(),
               home.doorY(),
               home.doorZ(),
               home.bedX(),
               home.bedY(),
               home.bedZ(),
               home.ownerId(),
               home.vanilla()
            );
         }
      }
   }

   public synchronized void updateHomeOwner(long homeId, UUID ownerId) throws SQLException {
      try (PreparedStatement ps = this.connection.prepareStatement("UPDATE citizen_homes SET owner_id = ? WHERE id = ?")) {
         if (ownerId == null) {
            ps.setNull(1, 12);
         } else {
            ps.setString(1, ownerId.toString());
         }

         ps.setLong(2, homeId);
         ps.executeUpdate();
      }
   }

   public synchronized void deleteCitizenHome(long homeId) throws SQLException {
      try (PreparedStatement ps = this.connection.prepareStatement("DELETE FROM citizen_homes WHERE id = ?")) {
         ps.setLong(1, homeId);
         ps.executeUpdate();
      }
   }

   public synchronized List<PolityStore.ChronicleLecternRow> loadChronicleLecterns() throws SQLException {
      List<PolityStore.ChronicleLecternRow> list = new ArrayList<>();

      try (
         Statement st = this.connection.createStatement();
         ResultSet rs = st.executeQuery("SELECT * FROM chronicle_lecterns");
      ) {
         while (rs.next()) {
            try {
               list.add(
                  new PolityStore.ChronicleLecternRow(
                     rs.getLong("polity_id"),
                     UUID.fromString(rs.getString("world_id")),
                     rs.getInt("x"),
                     rs.getInt("y"),
                     rs.getInt("z"),
                     rs.getInt("stolen_count"),
                     rs.getLong("last_stolen_at")
                  )
               );
            } catch (RuntimeException exception) {
               this.logger.warning("Skipping unreadable chronicle lectern row: " + exception.getMessage());
            }
         }
      }

      return list;
   }

   public synchronized void saveChronicleLectern(PolityStore.ChronicleLecternRow row) throws SQLException {
      try (PreparedStatement ps = this.connection
            .prepareStatement(
               "INSERT INTO chronicle_lecterns (polity_id, world_id, x, y, z, stolen_count, last_stolen_at)\nVALUES (?, ?, ?, ?, ?, ?, ?)\nON CONFLICT(polity_id) DO UPDATE SET\n    world_id = excluded.world_id,\n    x = excluded.x,\n    y = excluded.y,\n    z = excluded.z,\n    stolen_count = excluded.stolen_count,\n    last_stolen_at = excluded.last_stolen_at\n"
            )) {
         ps.setLong(1, row.polityId());
         ps.setString(2, row.worldId().toString());
         ps.setInt(3, row.x());
         ps.setInt(4, row.y());
         ps.setInt(5, row.z());
         ps.setInt(6, row.stolenCount());
         ps.setLong(7, row.lastStolenAt());
         ps.executeUpdate();
      }
   }

   public void recordPopulationSnapshot(long polityId, long recordedAt, int totalPop, int homesCount, int homelessCount, int guardsCount, int horseGuardsCount) throws SQLException {
      this.writer
         .execute(
            () -> {
               synchronized (this) {
                  try (PreparedStatement ps = this.connection
                        .prepareStatement(
                           "INSERT INTO population_history (\n    polity_id, recorded_at, total_pop, homes_count, homeless_count, guards_count, horse_guards_count\n) VALUES (?, ?, ?, ?, ?, ?, ?)\n"
                        )) {
                     ps.setLong(1, polityId);
                     ps.setLong(2, recordedAt);
                     ps.setInt(3, totalPop);
                     ps.setInt(4, homesCount);
                     ps.setInt(5, homelessCount);
                     ps.setInt(6, guardsCount);
                     ps.setInt(7, horseGuardsCount);
                     ps.executeUpdate();
                  } catch (SQLException exception) {
                     this.logger.warning("Could not record population snapshot: " + exception.getMessage());
                  }
               }
            }
         );
   }

   public synchronized List<PolityStore.PopulationSnapshot> loadPopulationHistory(long polityId, int limit) throws SQLException {
      List<PolityStore.PopulationSnapshot> list = new ArrayList<>();

      try (PreparedStatement ps = this.connection
            .prepareStatement(
               "SELECT recorded_at, total_pop, homes_count, homeless_count, guards_count, horse_guards_count\nFROM population_history WHERE polity_id = ? ORDER BY recorded_at DESC LIMIT ?\n"
            )) {
         ps.setLong(1, polityId);
         ps.setInt(2, Math.max(1, limit));

         try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
               list.add(
                  new PolityStore.PopulationSnapshot(
                     polityId,
                     rs.getLong("recorded_at"),
                     rs.getInt("total_pop"),
                     rs.getInt("homes_count"),
                     rs.getInt("homeless_count"),
                     rs.getInt("guards_count"),
                     rs.getInt("horse_guards_count")
                  )
               );
            }
         }
      }

      return list;
   }

   public synchronized int peakPopulation(long polityId) throws SQLException {
      try (PreparedStatement ps = this.connection.prepareStatement("SELECT MAX(total_pop) FROM population_history WHERE polity_id = ?")) {
         ps.setLong(1, polityId);

         try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
         }
      }
   }

   public synchronized int foundingPopulation(long polityId) throws SQLException {
      try (PreparedStatement ps = this.connection
            .prepareStatement("SELECT total_pop FROM population_history WHERE polity_id = ? ORDER BY recorded_at ASC LIMIT 1")) {
         ps.setLong(1, polityId);

         try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : -1;
         }
      }
   }

   public synchronized List<PolityStore.EscapedConvictRow> loadEscapedConvicts() throws SQLException {
      List<PolityStore.EscapedConvictRow> list = new ArrayList<>();

      try (
         Statement st = this.connection.createStatement();
         ResultSet rs = st.executeQuery("SELECT polity_id, player_id, escaped_at, reason FROM escaped_convicts");
      ) {
         while (rs.next()) {
            try {
               list.add(
                  new PolityStore.EscapedConvictRow(
                     rs.getLong("polity_id"), UUID.fromString(rs.getString("player_id")), rs.getLong("escaped_at"), rs.getString("reason")
                  )
               );
            } catch (RuntimeException exception) {
               this.logger.warning("Skipping unreadable escaped convict row: " + exception.getMessage());
            }
         }
      }

      return list;
   }

   public synchronized void saveEscapedConvict(long polityId, UUID playerId, long escapedAt, String reason) {
      try (PreparedStatement ps = this.connection
            .prepareStatement(
               "INSERT INTO escaped_convicts (polity_id, player_id, escaped_at, reason)\nVALUES (?, ?, ?, ?)\nON CONFLICT(polity_id, player_id) DO UPDATE SET\n    escaped_at = excluded.escaped_at,\n    reason = excluded.reason\n"
            )) {
         ps.setLong(1, polityId);
         ps.setString(2, playerId.toString());
         ps.setLong(3, escapedAt);
         ps.setString(4, reason == null ? "Escaped labor" : reason);
         ps.executeUpdate();
      } catch (SQLException var12) {
      }
   }

   public synchronized void deleteEscapedConvict(long polityId, UUID playerId) {
      try (PreparedStatement ps = this.connection.prepareStatement("DELETE FROM escaped_convicts WHERE polity_id = ? AND player_id = ?")) {
         ps.setLong(1, polityId);
         ps.setString(2, playerId.toString());
         ps.executeUpdate();
      } catch (SQLException var9) {
      }
   }

   public synchronized Map<String, String> loadRuntimeState(String namespace) throws SQLException {
      Map<String, String> entries = new java.util.LinkedHashMap<>();

      try (PreparedStatement ps = this.connection.prepareStatement("SELECT state_key, value FROM runtime_state WHERE namespace = ?")) {
         ps.setString(1, namespace);

         try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
               entries.put(rs.getString("state_key"), rs.getString("value"));
            }
         }
      }

      return entries;
   }

   public void saveRuntimeState(String namespace, Map<String, String> entries) {
      if (entries == null || entries.isEmpty()) {
         return;
      }

      Map<String, String> snapshot = new java.util.LinkedHashMap<>(entries);
      this.writer.execute(() -> {
         synchronized (this) {
            long now = System.currentTimeMillis();

            try (
               PreparedStatement ps = this.connection.prepareStatement(
                  "INSERT INTO runtime_state (namespace, state_key, value, updated_at) VALUES (?, ?, ?, ?)\nON CONFLICT(namespace, state_key) DO UPDATE SET\n    value = excluded.value,\n    updated_at = excluded.updated_at\n"
               )
            ) {
               for (Entry<String, String> entry : snapshot.entrySet()) {
                  if (entry.getKey() != null && entry.getValue() != null) {
                     ps.setString(1, namespace);
                     ps.setString(2, entry.getKey());
                     ps.setString(3, entry.getValue());
                     ps.setLong(4, now);
                     ps.addBatch();
                  }
               }

               ps.executeBatch();
            } catch (SQLException exception) {
               this.logger.warning("Could not persist runtime state '" + namespace + "': " + exception.getMessage());
            }
         }
      });
   }

   public void deleteRuntimeState(String namespace, Collection<String> keys) {
      if (keys == null || keys.isEmpty()) {
         return;
      }

      List<String> snapshot = new ArrayList<>(keys);
      this.writer.execute(() -> {
         synchronized (this) {
            try (PreparedStatement ps = this.connection.prepareStatement("DELETE FROM runtime_state WHERE namespace = ? AND state_key = ?")) {
               for (String key : snapshot) {
                  if (key != null) {
                     ps.setString(1, namespace);
                     ps.setString(2, key);
                     ps.addBatch();
                  }
               }

               ps.executeBatch();
            } catch (SQLException exception) {
               this.logger.warning("Could not delete runtime state '" + namespace + "': " + exception.getMessage());
            }
         }
      });
   }

   public record ChronicleLecternRow(long polityId, UUID worldId, int x, int y, int z, int stolenCount, long lastStolenAt) {
   }

   public record ChunkClaimRow(UUID worldId, int chunkX, int chunkZ, long polityId, boolean isCapital) {
   }

   public record EscapedConvictRow(long polityId, UUID playerId, long escapedAt, String reason) {
   }

   public record PopulationSnapshot(long polityId, long recordedAt, int totalPop, int homesCount, int homelessCount, int guardsCount, int horseGuardsCount) {
   }

   public record SavedNpcJailRow(
      UUID villagerId, long polityId, UUID worldId, double cellX, double cellY, double cellZ, long expiresAt, OffenseType offense, String pitBackup
   ) {
   }

   public record SavedPlayerJailRow(
      UUID playerId, long polityId, UUID worldId, double cellX, double cellY, double cellZ, long expiresAt, String charges, String pitBackup
   ) {
   }

   public record StandingRow(long polityId, UUID playerId, int crime, long updatedAt) {
   }
}
