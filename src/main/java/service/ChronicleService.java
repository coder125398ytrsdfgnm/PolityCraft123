package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.ElectionRecord;
import dev.politycraft.model.EventRecord;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.Polity;
import dev.politycraft.model.SettlementState;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Bell;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Lectern;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.plugin.java.JavaPlugin;

public final class ChronicleService {
   private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("MM/dd HH:mm").withZone(ZoneOffset.UTC);
   private static final DateTimeFormatter PROSE_DATE = DateTimeFormatter.ofPattern("MMMM d, yyyy").withZone(ZoneOffset.UTC);
   private static final long REWRITE_AFTER_THEFT_MILLIS = 300000L;
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final LeadershipLedger leadership;
   private final Map<Long, PolityStore.ChronicleLecternRow> lecterns = new ConcurrentHashMap<>();
   private final Map<Long, String> lecternPlaceLabels = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastRefreshAt = new ConcurrentHashMap<>();
   private ConstructionService construction;
   private PoliticsService politics;
   private SettlementLedger settlements;
   private VanillaVillageScanner vanillaScanner;

   public ChronicleService(JavaPlugin plugin, PolityStore store, LeadershipLedger leadership) {
      this.plugin = plugin;
      this.store = store;
      this.leadership = leadership;

      try {
         for (PolityStore.ChronicleLecternRow row : store.loadChronicleLecterns()) {
            this.lecterns.put(row.polityId(), row);
         }
      } catch (SQLException var6) {
      }
   }

   public void wire(ConstructionService construction, PoliticsService politics) {
      this.construction = construction;
      this.politics = politics;
   }

   public void wireV9(SettlementLedger settlements, VanillaVillageScanner vanillaScanner) {
      this.settlements = settlements;
      this.vanillaScanner = vanillaScanner;
   }

   public OptionalLong polityIdAtLectern(Location loc) {
      if (loc != null && loc.getWorld() != null) {
         UUID wid = loc.getWorld().getUID();
         int bx = loc.getBlockX();
         int by = loc.getBlockY();
         int bz = loc.getBlockZ();

         for (PolityStore.ChronicleLecternRow row : this.lecterns.values()) {
            if (row.worldId().equals(wid) && row.x() == bx && row.y() == by && row.z() == bz) {
               return OptionalLong.of(row.polityId());
            }
         }

         return OptionalLong.empty();
      } else {
         return OptionalLong.empty();
      }
   }

   public boolean isChronicleLectern(Location loc) {
      return this.polityIdAtLectern(loc).isPresent();
   }

   public String describeLocation(long polityId) {
      PolityStore.ChronicleLecternRow row = this.lecterns.get(polityId);
      if (row == null) {
         return "Unplaced";
      }

      String place = this.lecternPlaceLabels.getOrDefault(polityId, "Archive");
      return place + " (" + row.x() + ", " + row.y() + ", " + row.z() + ")" + (row.stolenCount() > 0 ? " [Stolen " + row.stolenCount() + "x]" : "");
   }

   public void onChronicleStolen(Polity polity, String thiefName, Location loc) {
      if (polity != null) {
         long now = System.currentTimeMillis();
         PolityStore.ChronicleLecternRow prev = this.lecterns.get(polity.id());
         int nextCount = (prev == null ? 0 : prev.stolenCount()) + 1;
         UUID wid = loc != null && loc.getWorld() != null ? loc.getWorld().getUID() : polity.worldId();
         int x = loc != null ? loc.getBlockX() : (prev != null ? prev.x() : (polity.centerChunkX() << 4) + 8);
         int y = loc != null ? loc.getBlockY() : (prev != null ? prev.y() : 64);
         int z = loc != null ? loc.getBlockZ() : (prev != null ? prev.z() : (polity.centerChunkZ() << 4) + 8);
         PolityStore.ChronicleLecternRow updated = new PolityStore.ChronicleLecternRow(polity.id(), wid, x, y, z, nextCount, now);
         this.lecterns.put(polity.id(), updated);
         this.lastRefreshAt.remove(polity.id());

         try {
            this.store.saveChronicleLectern(updated);
         } catch (SQLException var14) {
         }

         this.store.logEvent(polity.id(), "CHRONICLE_STOLEN", (thiefName == null ? "Unknown" : thiefName) + " seized volume #" + nextCount);
      }
   }

   public static List<EventRecord> filterHistoricalEvents(List<EventRecord> raw) {
      List<EventRecord> filtered = new ArrayList<>();
      if (raw != null && !raw.isEmpty()) {
         String prevSig = "";

         for (EventRecord e : raw) {
            if (!isNoisyChronicleEvent(e)) {
               String code = e.code() == null ? "" : e.code();
               String payload = e.payload() == null ? "" : e.payload().trim();
               String sig = code + "|" + payload;
               if (!sig.equals(prevSig)) {
                  prevSig = sig;
                  filtered.add(e);
               }
            }
         }

         return filtered;
      } else {
         return filtered;
      }
   }

   private static boolean isNoisyChronicleEvent(EventRecord e) {
      if (e != null && e.code() != null) {
         String code = e.code();
         return !code.equals("REBUILD_DONE")
               && !code.equals("BUILD_START")
               && !code.equals("UPGRADE_START")
               && !code.equals("HOME_ASSIGNED")
               && !code.equals("MARKET_BUY")
               && !code.equals("MARKET_SELL")
               && !code.equals("CONTRACT_DONE")
               && !code.equals("TAX_CRISIS")
            ? code.equals("BUILD_DONE") && e.payload() != null && e.payload().trim().equalsIgnoreCase("repair")
            : true;
      } else {
         return true;
      }
   }

   public List<String> formatLines(Polity polity, int limit) {
      List<String> lines = new ArrayList<>();

      try {
         for (EventRecord e : this.loadHistoricalEvents(polity.id(), Math.max(1, limit))) {
            if (lines.size() >= limit) {
               break;
            }

            lines.add(
               "["
                  + SHORT_DATE.format(Instant.ofEpochMilli(e.createdAt()))
                  + "] "
                  + describeCode(e.code())
                  + (e.payload() != null && !e.payload().isBlank() ? ": " + e.payload() : "")
            );
         }

         if (lines.isEmpty()) {
            lines.add("No major historical events recorded in the archives yet.");
         }
      } catch (SQLException exception) {
         lines.add("History unavailable: " + exception.getMessage());
      }

      return lines;
   }

   public ItemStack buildBook(Polity polity) {
      return this.buildLiteraryChronicleBook(polity, this.lecterns.get(polity.id()));
   }

   public void refreshPolity(Polity polity) {
      World world = this.plugin.getServer().getWorld(polity.worldId());
      if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
         long now = System.currentTimeMillis();
         if (now - this.lastRefreshAt.getOrDefault(polity.id(), 0L) >= 45000L) {
            PolityStore.ChronicleLecternRow existing = this.lecterns.get(polity.id());
            if (existing == null || now - existing.lastStolenAt() >= REWRITE_AFTER_THEFT_MILLIS) {
               Block archiveBlock = this.resolveOrPlaceArchive(polity, world);
               if (archiveBlock != null) {
                  this.lastRefreshAt.put(polity.id(), now);
                  if (archiveBlock.getType() == Material.LECTERN && archiveBlock.getState() instanceof Lectern l) {
                     l.getInventory().setItem(0, this.buildLiteraryChronicleBook(polity, existing));
                     l.update(true, false);
                  }

                  int stolenCount = existing == null ? 0 : existing.stolenCount();
                  long lastStolen = existing == null ? 0L : existing.lastStolenAt();
                  PolityStore.ChronicleLecternRow row = new PolityStore.ChronicleLecternRow(
                     polity.id(), world.getUID(), archiveBlock.getX(), archiveBlock.getY(), archiveBlock.getZ(), stolenCount, lastStolen
                  );
                  if (existing == null || existing.x() != row.x() || existing.y() != row.y() || existing.z() != row.z()) {
                     this.lecterns.put(polity.id(), row);

                     try {
                        this.store.saveChronicleLectern(row);
                     } catch (SQLException var12) {
                     }
                  }
               }
            }
         }
      }
   }

   private Block resolveOrPlaceArchive(Polity polity, World world) {
      if (this.construction != null) {
         BuildFootprint archive = this.construction.findFootprint(polity.id(), "archive-hall").orElse(null);
         if (archive != null && world.isChunkLoaded(archive.centerX() >> 4, archive.centerZ() >> 4)) {
            Block found = findArchiveInFootprint(world, archive);
            if (found == null) {
               found = placeLecternInFootprint(world, archive);
            }

            if (found != null) {
               this.lecternPlaceLabels.put(polity.id(), "Archive Hall");
               return found;
            }
         }

         for (String bp : new String[]{"library", "town-square", "town-hall", "council-hall", "magistrate-office", "memorial-obelisk"}) {
            BuildFootprint fp = this.construction.findFootprint(polity.id(), bp).orElse(null);
            if (fp != null && world.isChunkLoaded(fp.centerX() >> 4, fp.centerZ() >> 4)) {
               Block found = findArchiveInFootprint(world, fp);
               if (found != null) {
                  this.lecternPlaceLabels.put(polity.id(), BlueprintPlanner.displayName(bp));
                  return found;
               }
            }
         }
      }

      Block bellArchive = findExistingArchiveNearBell(polity, world);
      if (bellArchive != null) {
         this.lecternPlaceLabels.put(polity.id(), "Town Square");
         return bellArchive;
      }

      return null;
   }

   private static Block findExistingArchiveNearBell(Polity polity, World world) {
      int radius = Math.min(4, Math.max(1, polity.radiusChunks()));

      for (int cx = polity.centerChunkX() - radius; cx <= polity.centerChunkX() + radius; cx++) {
         for (int cz = polity.centerChunkZ() - radius; cz <= polity.centerChunkZ() + radius; cz++) {
            if (!world.isChunkLoaded(cx, cz)) {
               continue;
            }

            for (BlockState state : world.getChunkAt(cx, cz).getTileEntities()) {
               if (state instanceof Bell bell) {
                  Location loc = bell.getLocation();

                  for (int dx = -3; dx <= 3; dx++) {
                     for (int dz = -3; dz <= 3; dz++) {
                        for (int dy = -1; dy <= 1; dy++) {
                           Block b = world.getBlockAt(loc.getBlockX() + dx, loc.getBlockY() + dy, loc.getBlockZ() + dz);
                           if (b.getType() == Material.ENCHANTING_TABLE || b.getType() == Material.LECTERN) {
                              return b;
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      return null;
   }

   private static Block placeLecternInFootprint(World world, BuildFootprint fp) {
      for (int x = fp.minX() + 1; x <= fp.maxX() - 1; x++) {
         for (int z = fp.minZ() + 1; z <= fp.maxZ() - 1; z++) {
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
               continue;
            }

            for (int y = fp.baseY(); y <= fp.baseY() + 2; y++) {
               Block b = world.getBlockAt(x, y, z);
               if (!b.getType().isAir()) {
                  continue;
               }

               Block below = b.getRelative(0, -1, 0);
               if (below.getType().isSolid() && !Tag.BEDS.isTagged(below.getType()) && !Tag.DOORS.isTagged(below.getType()) && below.getType() != Material.LECTERN) {
                  b.setType(Material.LECTERN, false);
                  return b;
               }
            }
         }
      }

      return null;
   }

   private List<EventRecord> loadHistoricalEvents(long polityId, int needed) throws SQLException {
      int fetch = Math.max(64, needed * 4);
      List<EventRecord> filtered = List.of();

      for (int attempt = 0; attempt < 4; attempt++) {
         List<EventRecord> raw = this.store.loadEvents(polityId, fetch);
         filtered = filterHistoricalEvents(raw);
         if (filtered.size() >= needed || raw.size() < fetch) {
            break;
         }

         fetch *= 4;
      }

      return filtered.size() > needed ? filtered.subList(0, needed) : filtered;
   }

   public void refreshAllLoaded(PolityRegistry registry) {
      for (Polity polity : registry.all()) {
         this.refreshPolity(polity);
      }
   }

   private ItemStack buildLiteraryChronicleBook(Polity polity, PolityStore.ChronicleLecternRow row) {
      ItemStack stack = new ItemStack(Material.WRITTEN_BOOK);
      if (!(stack.getItemMeta() instanceof BookMeta meta)) {
         return stack;
      }

      boolean ruined = this.politics != null && this.politics.isRuined(polity.id());
      meta.setTitle(trim("Chronicles of " + polity.name(), 30));
      meta.setAuthor(ruined ? "Last Chronicler" : polity.name() + " Archives");
      List<Component> pages = new ArrayList<>();
      SettlementState st = this.settlements != null ? this.settlements.get(polity) : null;
      Leadership lead = this.leadership.get(polity);
      String foundedDate = PROSE_DATE.format(Instant.ofEpochMilli(polity.createdAt()));
      int originX = (polity.centerChunkX() << 4) + 8;
      int originZ = (polity.centerChunkZ() << 4) + 8;

      StringBuilder head = new StringBuilder();
      head.append(polity.name()).append('\n');
      head.append("Tier: ").append(polity.tier().displayName()).append('\n');
      head.append("Government: ").append(st != null ? st.government().displayName() : "Civic Council").append('\n');
      head.append("Founded: ").append(foundedDate).append('\n');
      head.append("Centre: ").append(originX).append(", ").append(originZ);
      if (ruined) {
         head.append("\nStatus: ruined");
      }

      pages.add(Component.text(trim(head.toString(), 250)));
      StringBuilder rule = new StringBuilder("Rule\n");
      rule.append("Leader: ").append(ruined ? "none" : lead.leaderName()).append('\n');
      if (st != null) {
         rule.append("Approval: ").append(st.approval()).append("%\n");
         rule.append("Order: ").append(st.stability()).append("%\n");
         rule.append("Tax: ").append(st.taxRate()).append("%");
      }

      try {
         List<ElectionRecord> elections = this.leadership.recentElections(polity.id(), 8);
         if (!elections.isEmpty()) {
            Map<String, Integer> causes = new java.util.LinkedHashMap<>();

            for (ElectionRecord er : elections) {
               String cause = er.cause() == null ? "unknown" : er.cause().toLowerCase().replace('_', ' ');
               causes.merge(cause, 1, Integer::sum);
            }

            rule.append("\nElections:");

            for (Map.Entry<String, Integer> entry : causes.entrySet()) {
               rule.append("\n- ").append(entry.getKey()).append(": ").append(entry.getValue());
            }
         }
      } catch (SQLException ignored) {
      }

      pages.add(Component.text(trim(rule.toString(), 250)));
      StringBuilder census = new StringBuilder("Census\n");

      try {
         int founding = this.store.foundingPopulation(polity.id());
         int peak = this.store.peakPopulation(polity.id());
         List<PolityStore.PopulationSnapshot> snaps = this.store.loadPopulationHistory(polity.id(), 6);
         int curPop = snaps.isEmpty() ? 0 : snaps.get(0).totalPop();
         int homes = snaps.isEmpty() ? (this.vanillaScanner != null ? this.vanillaScanner.homesOf(polity.id()).size() : 0) : snaps.get(0).homesCount();
         int homeless = snaps.isEmpty() ? 0 : snaps.get(0).homelessCount();
         int golems = snaps.isEmpty() ? 0 : snaps.get(0).guardsCount();
         int horseGuards = snaps.isEmpty() ? 0 : snaps.get(0).horseGuardsCount();
         if (founding < 0) {
            founding = curPop;
         }

         if (peak < curPop) {
            peak = curPop;
         }

         census.append("Population: ").append(curPop).append('\n');
         census.append("Peak: ").append(peak).append('\n');
         census.append("Founding: ").append(founding).append('\n');
         census.append("Homes: ").append(homes).append(" | Homeless: ").append(homeless).append('\n');
         census.append("Golems: ").append(golems).append(" | Horse Guards: ").append(horseGuards);
         if (snaps.size() >= 2) {
            int delta = curPop - snaps.get(snaps.size() - 1).totalPop();
            census.append("\nChange: ").append(delta >= 0 ? "+" : "").append(delta);
         }
      } catch (SQLException ignored) {
         census.append("Census unavailable.");
      }

      pages.add(Component.text(trim(census.toString(), 250)));

      try {
         List<EventRecord> events = this.loadHistoricalEvents(polity.id(), 120);
         Map<String, Integer> counts = new java.util.HashMap<>();
         List<String> builds = new ArrayList<>();
         List<String> tierUps = new ArrayList<>();

         for (EventRecord e : events) {
            String code = e.code() == null ? "" : e.code();
            counts.merge(code, 1, Integer::sum);
            if ("BUILD_DONE".equals(code)) {
               String bpName = e.payload() == null ? "" : e.payload().trim();
               if (!bpName.isEmpty() && !bpName.equalsIgnoreCase("repair") && !builds.contains(bpName)) {
                  builds.add(bpName);
               }
            } else if ("TIER_UP".equals(code)) {
               String payload = e.payload() == null ? "" : e.payload().trim();
               if (!payload.isEmpty() && !tierUps.contains(payload)) {
                  tierUps.add(payload);
               }
            }
         }

         StringBuilder dip = new StringBuilder("Diplomacy (last ").append(events.size()).append(" events)\n");
         dip.append("Trade pacts: ").append(counts.getOrDefault("TRADE_PACT", 0)).append('\n');
         dip.append("Alliances: ").append(counts.getOrDefault("ALLIANCE_FORMED", 0)).append('\n');
         dip.append("Non-aggression: ").append(counts.getOrDefault("NON_AGGRESSION_SEALED", 0)).append('\n');
         dip.append("Wars declared: ").append(counts.getOrDefault("WAR_DECLARE", 0)).append('\n');
         dip.append("Wars won: ").append(counts.getOrDefault("WAR_VICTORY", 0)).append('\n');
         dip.append("Wars lost: ").append(counts.getOrDefault("WAR_DEFEAT", 0)).append('\n');
         dip.append("Caravans arrived: ").append(counts.getOrDefault("CARAVAN_ARRIVED", 0)).append('\n');
         dip.append("Caravans raided: ").append(counts.getOrDefault("CARAVAN_RAIDED", 0) + counts.getOrDefault("CARAVAN_STOLEN", 0));
         pages.add(Component.text(trim(dip.toString(), 250)));
         StringBuilder trials = new StringBuilder("Trials & Crises\n");
         trials.append("Crimes: ").append(counts.getOrDefault("NPC_CRIME", 0)).append('\n');
         trials.append("Murders: ").append(counts.getOrDefault("NPC_MURDER", 0)).append('\n');
         trials.append("Riots: ").append(counts.getOrDefault("RIOT_STARTED", 0)).append('\n');
         trials.append("Famines: ").append(counts.getOrDefault("FAMINE", 0)).append('\n');
         trials.append("Chronicles stolen: ").append(counts.getOrDefault("CHRONICLE_STOLEN", 0)).append('\n');
         trials.append("Plague cases: ").append(counts.getOrDefault("CITIZEN_INFECTED", 0)).append('\n');
         trials.append("Fell to anarchy: ").append(counts.getOrDefault("FELL_TO_ANARCHY", 0)).append('\n');
         trials.append("Saved from ruin: ").append(counts.getOrDefault("SAVED_FROM_RUIN", 0));
         pages.add(Component.text(trim(trials.toString(), 250)));
         StringBuilder works = new StringBuilder("Works\n");
         works.append("Buildings: ").append(counts.getOrDefault("BUILD_DONE", 0)).append('\n');
         works.append("Upgrades: ").append(counts.getOrDefault("UPGRADE_DONE", 0)).append('\n');
         works.append("Births: ").append(counts.getOrDefault("VILLAGER_BORN", 0)).append('\n');
         works.append("Migrants: ").append(counts.getOrDefault("MIGRANT_ARRIVED", 0) + counts.getOrDefault("RESCUE_MIGRANT", 0)).append('\n');
         works.append("Golems forged: ").append(counts.getOrDefault("GUARD_FORGED", 0)).append('\n');
         if (!tierUps.isEmpty()) {
            works.append("Charters: ").append(String.join(", ", tierUps)).append('\n');
         }

         if (!builds.isEmpty()) {
            works.append("Completed: ").append(String.join(", ", builds));
         }

         pages.add(Component.text(trim(works.toString(), 250)));
      } catch (SQLException ignored) {
         pages.add(Component.text("Event records unavailable."));
      }

      if (row != null && row.stolenCount() > 0) {
         pages.add(Component.text("Stolen Volumes\nCount: " + row.stolenCount()));
      }

      meta.pages(pages);
      stack.setItemMeta(meta);
      return stack;
   }

   private static Block findArchiveInFootprint(World world, BuildFootprint fp) {
      for (int x = fp.minX() - 1; x <= fp.maxX() + 1; x++) {
         for (int z = fp.minZ() - 1; z <= fp.maxZ() + 1; z++) {
            for (int y = fp.baseY(); y <= fp.baseY() + 4; y++) {
               Block b = world.getBlockAt(x, y, z);
               if (b.getType() == Material.ENCHANTING_TABLE || b.getType() == Material.LECTERN) {
                  return b;
               }
            }
         }
      }

      return null;
   }

   public static String describeCode(String code) {
      if (code == null) {
         return "EVENT";
      }

      return switch (code) {
         case "FOUNDED" -> "Founded";
         case "TIER_UP" -> "Tier Up";
         case "TIER_DOWN" -> "Tier Demoted";
         case "DEMOTION_RISK" -> "Demotion Risk";
         case "CLAIM_CHUNK" -> "Expanded";
         case "BUILD_START" -> "Build Start";
         case "BUILD_DONE" -> "Built";
         case "UPGRADE_START" -> "Upgrade";
         case "UPGRADE_DONE" -> "Upgraded";
         case "ELECTION_INITIAL_TERM" -> "First Election";
         case "ELECTION_TERM_EXPIRY" -> "Election";
         case "ELECTION_COUP" -> "Coup";
         case "ELECTION_EMERGENCY" -> "Emergency Vote";
         case "ELECTION_SUCCESSION" -> "Succession Vote";
         case "ELECTION_RESIGNED" -> "Leader Resigned";
         case "ELECTION_ADMIN" -> "Special Vote";
         case "LEADER_DIED" -> "Leader Died";
         case "CITIZEN_INFECTED" -> "Citizen Infected";
         case "PROTEST_STARTED" -> "Square Protest";
         case "PROTEST_ENDED" -> "Protest Ended";
         case "PROTEST_CONCESSION" -> "Demands Met";
         case "PROTEST_CRACKDOWN" -> "Guard Crackdown";
         case "PEACE_PROTEST_PEACE" -> "People's Peace";
         case "REGICIDE_RIOT" -> "Regicide Riot";
         case "RIOT_STARTED" -> "Riot";
         case "SAVED_FROM_RUIN" -> "Saved";
         case "FELL_TO_ANARCHY" -> "Fell to Anarchy";
         case "RESTORED_FROM_ANARCHY" -> "Restored";
         case "WAR_VICTORY" -> "War Won";
         case "WAR_DEFEAT" -> "War Lost";
         case "GUARD_FORGED" -> "Golem Forged";
         case "HORSE_GUARD_MOUNTED" -> "Horse Guard";
         case "POP_MILESTONE" -> "Census Milestone";
         case "REBUILD_DONE" -> "Rebuilt";
         case "VILLAGER_BORN" -> "Child Born";
         case "MIGRANT_ARRIVED" -> "New Settler";
         case "RESCUE_MIGRANT" -> "Rescue Settler";
         case "REFUGEE_ARRIVED" -> "Refugees Arrived";
         case "REFUGEE_LEFT" -> "Refugees Left";
         case "NPC_CRIME" -> "Citizen Offense";
         case "NPC_ARRESTED" -> "Citizen Jailed";
         case "NPC_RELEASED" -> "Citizen Released";
         case "NPC_REFORMED" -> "Citizen Reformed";
         case "NPC_MURDER" -> "Citizen Slain";
         case "NPC_GANG" -> "Gang Gathering";
         case "NPC_SIGHTING" -> "Citizen Sighted";
         case "NPC_THEFT" -> "Citizen Theft";
         case "NPC_HEIST" -> "Citizen Heist";
         case "NPC_EXTORTION" -> "Citizen Extortion";
         case "NPC_ASSAULT" -> "Citizen Assault";
         case "NPC_VANDALISM" -> "Citizen Vandalism";
         case "NPC_ARSON" -> "Citizen Arson";
         case "NPC_JAILBREAK" -> "Prison Break";
         case "BAIL_PAID" -> "Bail Paid";
         case "REPARATIONS_PAID" -> "Reparations Paid";
         case "LABOR_STARTED" -> "Forced Labor";
         case "LABOR_DONE" -> "Labor Complete";
         case "LABOR_FAILED" -> "Labor Failed";
         case "LABOR_ESCAPED" -> "Convict Escaped";
         case "LABOR_ESCAPE_CAUGHT" -> "Escape Caught";
         case "ESCAPED_RETURNED" -> "Convict Returned";
         case "PLAYER_DONATION" -> "Donation";
         case "PARLEY_PEACE" -> "Parley Peace";
         case "PEACE_PARLEY" -> "Parley Truce";
         case "PEACE_EXHAUSTION" -> "War Exhaustion";
         case "MARKET_BUY" -> "Market Sale";
         case "MARKET_SELL" -> "Market Purchase";
         case "CARAVAN_DISPATCH" -> "Caravan Sent";
         case "CARAVAN_ARRIVED" -> "Caravan Arrived";
         case "CARAVAN_RAIDED" -> "Caravan Raided";
         case "CARAVAN_STOLEN" -> "Caravan Stolen";
         case "TRADE_ROUTE_OPEN" -> "Trade Route";
         case "TRADE_ROAD_BUILT" -> "Trade Road";
         case "TRADE_PACT" -> "Trade Pact";
         case "NON_AGGRESSION_SEALED" -> "Non-Aggression Pact";
         case "ALLIANCE_FORMED" -> "Alliance Formed";
         case "TREATY_LAPSED" -> "Treaty Lapsed";
         case "BORDER_DISPUTE" -> "Border Dispute";
         case "DIPLOMATIC_GIFT" -> "Envoy Gift";
         case "CHRONICLE_STOLEN" -> "Chronicle Stolen";
         case "HOME_ASSIGNED" -> "Home Assigned";
         case "WAR_DECLARE" -> "War Declared";
         case "WAR_INCOMING" -> "War Attacked";
         case "CONTRACT_DONE" -> "Contract Paid";
         case "TAX_CRISIS" -> "Treasury Empty";
         case "EROSION_STRUCK" -> "Erosion Struck";
         case "EROSION_REPAIR_QUEUED" -> "Repairs Queued";
         case "ALLIANCE_HONORED" -> "Alliance Honored";
         case "ALLY_AID" -> "Ally Aid";
         case "ALLY_CONDEMNED" -> "Ally Condemned";
         case "AQUEDUCT_DRY" -> "Aqueduct Dry";
         case "AQUEDUCT_FLOWING" -> "Aqueduct Flowing";
         case "BLOC_SHIFT" -> "Bloc Shift";
         case "BORDER_POST_MOVED" -> "Border Post Moved";
         case "BUILDER_HIRED" -> "Builder Hired";
         case "CITIZEN_MARRIED" -> "Citizen Married";
         case "COMMAND_DISARRAY" -> "Command Disarray";
         case "COMMAND_RESTORED" -> "Command Restored";
         case "COUP_AVERTED" -> "Coup Averted";
         case "DECREE_ISSUED" -> "Decree Issued";
         case "ESTATE_BURNED" -> "Estate Burned";
         case "ESTATE_BURNING" -> "Estate Burning";
         case "FARM_HYDRATED" -> "Farm Hydrated";
         case "HARVEST" -> "Harvest";
         case "FEAST_SPONSORED" -> "Feast Sponsored";
         case "FIELD_PROMOTION" -> "Field Promotion";
         case "FLOOD_RECLAIMED" -> "Flood Reclaimed";
         case "GUARD_HIRED" -> "Guard Hired";
         case "HOUSE_UPGRADE" -> "House Upgraded";
         case "HOUSE_UPGRADE_START" -> "House Upgrade";
         case "IMPORT_PAYMENT" -> "Import Payment";
         case "IMPORT_REQUEST" -> "Import Request";
         case "LABOR_BOLTED" -> "Convict Bolted";
         case "LAND_CLEAR_DONE" -> "Land Cleared";
         case "LAND_CLEAR_START" -> "Land Clearing";
         case "MARKET_HUNGER" -> "Market Hunger";
         case "PROTEST_RESOLVED" -> "Protest Resolved";
         case "RECOVERED" -> "Recovered";
         case "REGIME_CHANGE" -> "Regime Change";
         case "REPAIR_DONE" -> "Repaired";
         case "REPAIR_EXPIRED" -> "Repair Expired";
         case "REPAIR_START" -> "Repair Start";
         case "RIOTER_JAILED" -> "Rioter Jailed";
         case "RUIN_RECLAIM" -> "Ruin Reclaimed";
         case "STRIKE_BUYOUT" -> "Strike Buyout";
         case "STRIKE_CANCELLED" -> "Strike Threat Withdrawn";
         case "STRIKE_ENDED" -> "Strike Ended";
         case "STRIKE_ESCALATED" -> "Strike Escalated";
         case "STRIKE_SETTLED" -> "Strike Settled";
         case "STRIKE_STARTED" -> "Strike Started";
         case "STRIKE_THREAT" -> "Strike Threat";
         case "TOOL_USED" -> "Tool Used";
         case "TREASURY_BUY" -> "Treasury Purchase";
         case "UNREST_APPEASED" -> "Unrest Appeased";
         case "WAGES_SHORTFALL" -> "Wages Shortfall";
         case "WAR_LOOTED" -> "War Looted";
         case "WAR_PLUNDER" -> "War Plunder";
         case "WAR_TREACHERY" -> "War Treachery";
         case "ELECTION_RECALL" -> "Recall Election";
         case "PEACE_ADMIN" -> "Administrative Peace";
         case "FAMINE" -> "Famine";
         case "FAMINE_ENDED" -> "Famine Ended";
         case "HEAVY_TAX" -> "Heavy Tax";
         case "PROSPERITY_PEAK" -> "Prosperity Peak";
         case "ROAD_MODERNIZED" -> "Road Modernized";
         default -> code.replace('_', ' ');
      };
   }

   private static String trim(String text, int max) {
      if (text == null) {
         return "";
      } else {
         return text.length() <= max ? text : text.substring(0, max);
      }
   }
}
