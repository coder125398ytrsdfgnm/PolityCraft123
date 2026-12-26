package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.ChunkPos;
import dev.politycraft.model.Faction;
import dev.politycraft.model.Government;
import dev.politycraft.model.Heraldry;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.SettlementState;
import dev.politycraft.model.SettlementTier;
import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Bell;
import org.bukkit.block.BlockState;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class VillageSaveService {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final SettlementLedger settlements;
   private final LeadershipLedger leadership;
   private final PoliticsService politics;
   private final ChunkTicketManager tickets;
   private final NamespacedKey worldSaveKey;
   private final NamespacedKey bellNameKey;
   private final File backupFile;

   public VillageSaveService(
      JavaPlugin plugin,
      PolityStore store,
      PolityRegistry registry,
      SettlementLedger settlements,
      LeadershipLedger leadership,
      PoliticsService politics,
      ChunkTicketManager tickets
   ) {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.settlements = settlements;
      this.leadership = leadership;
      this.politics = politics;
      this.tickets = tickets;
      this.worldSaveKey = new NamespacedKey(plugin, "villages_save");
      this.bellNameKey = new NamespacedKey(plugin, "village_name");
      this.backupFile = new File(plugin.getDataFolder(), "villages-backup.yml");
   }

   public synchronized int saveAll() {
      List<Polity> all = new ArrayList<>(this.registry.all());
      YamlConfiguration fileYaml = new YamlConfiguration();
      fileYaml.set("schema", 1);
      fileYaml.set("savedAt", System.currentTimeMillis());
      int count = 0;

      for (World world : this.plugin.getServer().getWorlds()) {
         YamlConfiguration worldYaml = new YamlConfiguration();
         worldYaml.set("schema", 1);
         worldYaml.set("worldId", world.getUID().toString());
         int worldCount = 0;

         for (Polity p : all) {
            if (p.worldId().equals(world.getUID())) {
               this.writePolity(fileYaml.createSection("villages." + p.id()), p);
               this.writePolity(worldYaml.createSection("villages." + p.id()), p);
               this.stampCenterBell(world, p);
               worldCount++;
               count++;
            }
         }

         if (worldCount > 0) {
            world.getPersistentDataContainer().set(this.worldSaveKey, PersistentDataType.STRING, worldYaml.saveToString());
         } else {
            world.getPersistentDataContainer().remove(this.worldSaveKey);
         }
      }

      for (Polity p : all) {
         if (this.plugin.getServer().getWorld(p.worldId()) == null) {
            this.writePolity(fileYaml.createSection("villages." + p.id()), p);
            count++;
         }
      }

      try {
         File parent = this.backupFile.getParentFile();
         if (parent != null && !parent.exists()) {
            parent.mkdirs();
         }

         java.nio.file.Path target = this.backupFile.toPath();
         java.nio.file.Path temp = target.resolveSibling(this.backupFile.getName() + ".tmp");
         fileYaml.save(temp.toFile());
         try {
            java.nio.file.Files.move(temp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
         } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
            java.nio.file.Files.move(temp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (IOException ex) {
         this.plugin.getLogger().warning("Could not write villages-backup.yml: " + ex.getMessage());
      }

      return count;
   }

   public void stampBellLocation(Location bellLoc, String villageName) {
      if (bellLoc != null && bellLoc.getWorld() != null && villageName != null && !villageName.isBlank()) {
         if (bellLoc.getWorld().isChunkLoaded(bellLoc.getBlockX() >> 4, bellLoc.getBlockZ() >> 4)) {
            if (bellLoc.getBlock().getState() instanceof Bell bell) {
               bell.getPersistentDataContainer().set(this.bellNameKey, PersistentDataType.STRING, villageName);
               bell.update(false, false);
            }
         }
      }
   }

   public String readBellName(Location bellLoc) {
      if (bellLoc != null && bellLoc.getWorld() != null) {
         if (!bellLoc.getWorld().isChunkLoaded(bellLoc.getBlockX() >> 4, bellLoc.getBlockZ() >> 4)) {
            return null;
         }

         if (bellLoc.getBlock().getState() instanceof Bell bell) {
            String saved = (String)bell.getPersistentDataContainer().get(this.bellNameKey, PersistentDataType.STRING);
            if (saved != null && !saved.isBlank()) {
               return saved;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private void stampCenterBell(World world, Polity polity) {
      if (world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
         for (BlockState state : world.getChunkAt(polity.centerChunkX(), polity.centerChunkZ()).getTileEntities()) {
            if (state instanceof Bell bell) {
               String cur = (String)bell.getPersistentDataContainer().get(this.bellNameKey, PersistentDataType.STRING);
               if (!polity.name().equals(cur)) {
                  bell.getPersistentDataContainer().set(this.bellNameKey, PersistentDataType.STRING, polity.name());
                  bell.update(false, false);
               }
               break;
            }
         }
      }
   }

   public synchronized int restoreMissing() {
      int restored = 0;
      if (this.backupFile.exists()) {
         YamlConfiguration yaml = YamlConfiguration.loadConfiguration(this.backupFile);
         restored += this.restoreFromYaml(yaml);
      }

      for (World world : this.plugin.getServer().getWorlds()) {
         String raw = (String)world.getPersistentDataContainer().get(this.worldSaveKey, PersistentDataType.STRING);
         if (raw != null && !raw.isBlank()) {
            YamlConfiguration yaml = new YamlConfiguration();

            try {
               yaml.loadFromString(raw);
               restored += this.restoreFromYaml(yaml);
            } catch (Exception ex) {
               this.plugin.getLogger().warning("Could not read world village backup for " + world.getName() + ": " + ex.getMessage());
            }

            world.getPersistentDataContainer().remove(this.worldSaveKey);
         }
      }

      if (restored > 0 && this.tickets != null) {
         this.tickets.rebalance();
         this.plugin.getLogger().info("Recovered " + restored + " village(s) from persistent backup!");
      }

      return restored;
   }

   private void writePolity(ConfigurationSection sec, Polity p) {
      sec.set("name", p.name());
      sec.set("worldId", p.worldId().toString());
      sec.set("centerChunkX", p.centerChunkX());
      sec.set("centerChunkZ", p.centerChunkZ());
      sec.set("radiusChunks", p.radiusChunks());
      sec.set("founderId", p.founderId().toString());
      sec.set("treasury", p.treasury());
      sec.set("tier", p.tier().level());
      sec.set("createdAt", p.createdAt());
      sec.set("ruined", this.politics != null && this.politics.isRuined(p.id()));
      Heraldry h = p.heraldry();
      sec.set("heraldry.field", h.field().name());
      sec.set("heraldry.trimColor", h.trimColor().name());
      sec.set("heraldry.trimPattern", h.trimPatternKey());
      sec.set("heraldry.charge", h.charge().name());
      sec.set("heraldry.pattern", h.patternKey());
      List<String> chunkCoords = new ArrayList<>();

      for (long packed : this.registry.chunksOf(p.id())) {
         chunkCoords.add(ChunkPos.unpackX(packed) + "," + ChunkPos.unpackZ(packed));
      }

      sec.set("chunks", chunkCoords);
      SettlementState st = this.settlements.get(p);
      sec.set("state.wood", st.wood());
      sec.set("state.food", st.food());
      sec.set("state.stone", st.stone());
      sec.set("state.iron", st.iron());
      sec.set("state.stability", st.stability());
      sec.set("state.unrest", st.unrest());
      sec.set("state.taxRate", st.taxRate());
      sec.set("state.government", st.government().name());
      sec.set("state.rulingFaction", st.rulingFaction().name());
      sec.set("state.approval", st.approval());
      sec.set("state.lastElectionAt", st.lastElectionAt());
      sec.set("state.nextElectionAt", st.nextElectionAt());
      sec.set("state.lastPoliticalEvent", st.lastPoliticalEvent());
      sec.set("state.demoteWarningAt", st.demoteWarningAt());
      Leadership lead = this.leadership.get(p);
      sec.set("leader.id", lead.leaderId() != null ? lead.leaderId().toString() : "");
      sec.set("leader.name", lead.leaderName());
      sec.set("leader.faction", lead.faction().name());
      sec.set("leader.electedAt", lead.changedAt());
      sec.set("leader.termEndsAt", lead.termEndsAt());
      sec.set("leader.traits", lead.traitsCsv());
   }

   private int restoreFromYaml(YamlConfiguration yaml) {
      ConfigurationSection villages = yaml.getConfigurationSection("villages");
      if (villages == null) {
         return 0;
      }

      int restored = 0;
      long now = System.currentTimeMillis();

      for (String key : villages.getKeys(false)) {
         ConfigurationSection sec = villages.getConfigurationSection(key);
         if (sec != null) {
            try {
               String name = sec.getString("name");
               String worldIdStr = sec.getString("worldId");
               if (name != null && !name.isBlank() && worldIdStr != null && !worldIdStr.isBlank()) {
                  UUID worldId = UUID.fromString(worldIdStr);
                  int cx = sec.getInt("centerChunkX");
                  int cz = sec.getInt("centerChunkZ");
                  if (!this.registry.isClaimed(worldId, cx, cz) && !this.registry.named(name).isPresent()) {
                     int radius = Math.max(1, sec.getInt("radiusChunks", 2));
                     UUID founderId = parseUuid(sec.getString("founderId"), UUID.randomUUID());
                     long treasury = Math.max(0L, sec.getLong("treasury", 18L));
                     int tierLevel = Math.max(1, sec.getInt("tier", 1));
                     SettlementTier tier = tierFromLevel(tierLevel);
                     boolean ruined = sec.getBoolean("ruined", false);
                     Heraldry heraldry = new Heraldry(
                        parseDye(sec.getString("heraldry.field"), DyeColor.BLUE),
                        parseDye(sec.getString("heraldry.trimColor"), DyeColor.WHITE),
                        sec.getString("heraldry.trimPattern", "border"),
                        parseDye(sec.getString("heraldry.charge"), DyeColor.YELLOW),
                        sec.getString("heraldry.pattern", "cross")
                     );
                     long termMs = Math.max(120L, this.plugin.getConfig().getLong("politics.term-seconds", 7200L)) * 1000L;
                     Polity created = this.store.create(name, worldId, cx, cz, radius, founderId, heraldry, termMs);
                     long createdAt = sec.getLong("createdAt", 0L);
                     Polity updated = created.withTier(tier).withTreasury(treasury).withRadius(radius).withCreatedAt(createdAt > 0L ? createdAt : created.createdAt());
                     this.store.updatePolityMeta(updated);
                     this.store.saveTreasury(updated.id(), treasury);
                     if (ruined) {
                        this.store.setPolityRuined(updated.id(), true);
                        if (this.politics != null) {
                           this.politics.markRuinedInMemory(updated.id());
                        }
                     }

                     this.registry.add(updated);
                     List<String> chunkList = sec.getStringList("chunks");
                     if (chunkList.isEmpty()) {
                        for (int dx = -radius; dx <= radius; dx++) {
                           for (int dz = -radius; dz <= radius; dz++) {
                              this.store.saveChunkClaim(worldId, cx + dx, cz + dz, updated.id(), dx == 0 && dz == 0, now, null);
                              this.registry.loadClaim(worldId, cx + dx, cz + dz, updated.id(), dx == 0 && dz == 0);
                           }
                        }
                     } else {
                        this.store.releaseClaims(updated.id());
                        for (String c : chunkList) {
                           String[] parts = c.split(",");
                           if (parts.length == 2) {
                              int x = Integer.parseInt(parts[0].trim());
                              int z = Integer.parseInt(parts[1].trim());
                              this.store.saveChunkClaim(worldId, x, z, updated.id(), x == cx && z == cz, now, null);
                              this.registry.loadClaim(worldId, x, z, updated.id(), x == cx && z == cz);
                           }
                        }
                     }

                     SettlementState state = new SettlementState(
                        updated.id(),
                        sec.getInt("state.wood", 24),
                        sec.getInt("state.food", 24),
                        sec.getInt("state.stone", 16),
                        sec.getInt("state.iron", 4),
                        sec.getInt("state.stability", 75),
                        sec.getInt("state.unrest", 0),
                        sec.getInt("state.taxRate", 10),
                        parseGov(sec.getString("state.government")),
                        parseFaction(sec.getString("state.rulingFaction")),
                        sec.getLong("state.lastPoliticalEvent", 0L),
                        sec.getLong("state.lastElectionAt", now),
                        sec.getLong("state.nextElectionAt", now + termMs),
                        sec.getInt("state.approval", 72),
                        sec.getLong("state.demoteWarningAt", 0L)
                     );
                     this.settlements.replace(state);
                     UUID leaderId = parseUuid(sec.getString("leader.id"), founderId);
                     String leaderName = sec.getString("leader.name", "Council");
                     Faction leaderFaction = parseFaction(sec.getString("leader.faction"));
                     String savedTraits = sec.getString("leader.traits");
                     this.leadership
                        .change(
                           updated,
                           leaderId,
                           leaderName,
                           leaderFaction,
                           sec.getLong("leader.electedAt", now),
                           sec.getLong("leader.termEndsAt", now + termMs),
                           savedTraits != null && !savedTraits.isBlank()
                              ? RulerTrait.parseCsv(savedTraits)
                              : RulerTrait.rollTraits(updated.id() ^ now, leaderFaction)
                        );
                     this.store.logEvent(updated.id(), "RECOVERED", "Restored " + name + " from persistent village save");
                     restored++;
                  }
               }
            } catch (SQLException | IllegalArgumentException ex) {
               this.plugin.getLogger().warning("Could not restore village entry '" + key + "': " + ex.getMessage());
            }
         }
      }

      return restored;
   }

   private static SettlementTier tierFromLevel(int level) {
      for (SettlementTier t : SettlementTier.values()) {
         if (t.level() == level) {
            return t;
         }
      }

      return SettlementTier.SETTLEMENT;
   }

   private static UUID parseUuid(String raw, UUID fallback) {
      if (raw != null && !raw.isBlank()) {
         try {
            return UUID.fromString(raw);
         } catch (IllegalArgumentException ignored) {
            return fallback;
         }
      } else {
         return fallback;
      }
   }

   private static DyeColor parseDye(String raw, DyeColor fallback) {
      if (raw != null && !raw.isBlank()) {
         try {
            return DyeColor.valueOf(raw.trim().toUpperCase());
         } catch (IllegalArgumentException ignored) {
            return fallback;
         }
      } else {
         return fallback;
      }
   }

   private static Government parseGov(String raw) {
      if (raw != null && !raw.isBlank()) {
         try {
            return Government.valueOf(raw.trim().toUpperCase());
         } catch (IllegalArgumentException ignored) {
            return Government.COUNCIL;
         }
      } else {
         return Government.COUNCIL;
      }
   }

   private static Faction parseFaction(String raw) {
      if (raw != null && !raw.isBlank()) {
         try {
            return Faction.valueOf(raw.trim().toUpperCase());
         } catch (IllegalArgumentException ignored) {
            return Faction.CIVIC_COUNCIL;
         }
      } else {
         return Faction.CIVIC_COUNCIL;
      }
   }
}
