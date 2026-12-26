package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.CitizenTrait;
import dev.politycraft.model.OffenseType;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.SettlementState;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.Title.Times;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.type.Gate;
import org.bukkit.block.data.type.Ladder;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

public final class JailService {
   private static final String LABOR_NAMESPACE = "jail_labor";
   private static final double LABOR_ARRIVAL_RADIUS = 16.0;
   private final JavaPlugin plugin;
   private final PolityRegistry registry;
   private final ConstructionService construction;
   private final WantedLedger wanted;
   private final Map<UUID, JailService.JailRecord> jailed = new HashMap<>();
   private final Map<UUID, JailService.NpcJailRecord> npcJailed = new HashMap<>();
   private final Map<UUID, JailService.LaborRecord> activeLabor = new HashMap<>();
   private final Map<String, Long> escapedConvicts = new HashMap<>();
   private final List<JailService.PendingPitRestore> pendingPitRestores = new ArrayList<>();
   private final Map<Long, UUID> pitWardens = new HashMap<>();
   private final Map<String, List<JailService.SavedBlock>> pitRegistry = new HashMap<>();
   private final NamespacedKey laborToolKey;
   private CrimeResponse crimeResponse;
   private PolityStore store;
   private RoleService roles;
   private StandingLedger standing;
   private PoliticsService politics;
   private SettlementLedger settlements;

   public JailService(JavaPlugin plugin, PolityRegistry registry, ConstructionService construction, WantedLedger wanted) {
      this.plugin = plugin;
      this.registry = registry;
      this.construction = construction;
      this.wanted = wanted;
      this.laborToolKey = new NamespacedKey(plugin, "labor_tool");
   }

   public void setStanding(StandingLedger standing) {
      this.standing = standing;
   }

   public void setCrimeResponse(CrimeResponse crimeResponse) {
      this.crimeResponse = crimeResponse;
   }

   public void setStoreAndRoles(PolityStore store, RoleService roles) {
      this.store = store;
      this.roles = roles;
   }

   public void setPoliticsAndSettlements(PoliticsService politics, SettlementLedger settlements) {
      this.politics = politics;
      this.settlements = settlements;
   }

   public void loadPersisted() {
      if (this.store != null) {
         try {
            for (PolityStore.SavedPlayerJailRow row : this.store.loadPlayerJails()) {
               World world = this.plugin.getServer().getWorld(row.worldId());
               if (world != null) {
                  Location cell = new Location(world, row.cellX(), row.cellY(), row.cellZ());
                  this.jailed
                     .put(row.playerId(), new JailService.JailRecord(row.polityId(), cell, row.expiresAt(), row.charges(), this.decodePit(row.pitBackup())));
               }
            }

            for (PolityStore.SavedNpcJailRow row : this.store.loadNpcJails()) {
               World world = this.plugin.getServer().getWorld(row.worldId());
               if (world != null) {
                  Location cell = new Location(world, row.cellX(), row.cellY(), row.cellZ());
                  this.npcJailed
                     .put(
                        row.villagerId(),
                        new JailService.NpcJailRecord(
                           row.polityId(), cell, row.expiresAt(), row.offense(), this.decodePit(row.pitBackup()), true, this.decodeDoorway(row.pitBackup())
                        )
                     );
               }
            }

            for (PolityStore.EscapedConvictRow row : this.store.loadEscapedConvicts()) {
               this.escapedConvicts.put(row.polityId() + ":" + row.playerId(), row.escapedAt());
            }

            for (Entry<String, String> entry : this.store.loadRuntimeState("jail_pits").entrySet()) {
               List<JailService.SavedBlock> blocks = this.decodePit(entry.getValue());
               if (!blocks.isEmpty()) {
                  this.pitRegistry.put(entry.getKey(), blocks);
               }
            }

            for (Entry<String, String> entry : this.store.loadRuntimeState(LABOR_NAMESPACE).entrySet()) {
               UUID playerId;

               try {
                  playerId = UUID.fromString(entry.getKey());
               } catch (IllegalArgumentException invalidKey) {
                  this.store.deleteRuntimeState(LABOR_NAMESPACE, List.of(entry.getKey()));
                  continue;
               }

               JailService.LaborRecord record = this.decodeLabor(entry.getValue());
               if (record != null) {
                  this.activeLabor.put(playerId, record);
               } else {
                  this.clearLabor(playerId);
               }
            }
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Could not load jail records: " + exception.getMessage());
         }
      }
   }

   public boolean isJailed(UUID playerId) {
      return this.jailed.containsKey(playerId);
   }

   public boolean isInLabor(UUID playerId) {
      return this.activeLabor.containsKey(playerId);
   }

   public boolean isFleeingLabor(UUID playerId) {
      JailService.LaborRecord rec = this.activeLabor.get(playerId);
      return rec != null && rec.fleeing;
   }

   public boolean isFleeingLaborFor(long polityId, UUID playerId) {
      JailService.LaborRecord rec = this.activeLabor.get(playerId);
      return rec != null && rec.polityId == polityId && rec.fleeing;
   }

   public JailService.LaborDuty laborDutyForGuard(UUID guardId) {
      if (guardId == null) {
         return null;
      }

      for (Entry<UUID, JailService.LaborRecord> entry : this.activeLabor.entrySet()) {
         JailService.LaborRecord rec = entry.getValue();
         if (guardId.equals(rec.assignedGuardId)) {
            return new JailService.LaborDuty(rec.polityId, entry.getKey(), rec.site, rec.arrived, rec.fleeing);
         }
      }

      return null;
   }

   public boolean catchFleeingConvict(Polity polity, Player player, Entity catcher) {
      if (polity != null && player != null) {
         JailService.LaborRecord rec = this.activeLabor.get(player.getUniqueId());
         if (rec != null && rec.polityId == polity.id()) {
            long now = System.currentTimeMillis();
            boolean overdue = !rec.arrived && now >= rec.travelDeadline || rec.arrived && now >= rec.expiresAt;
            if (!rec.fleeing && !overdue) {
               return false;
            }

            World world = this.plugin.getServer().getWorld(polity.worldId());
            this.activeLabor.remove(player.getUniqueId());
            this.clearLabor(player.getUniqueId());
            this.removeLaborTools(player);
            if (world != null) {
               this.sendDirectToJail(polity, player, world, 120L, rec.charges, "Caught fleeing labor");
            }

            if (this.store != null) {
               String by = catcher != null && catcher.getCustomName() != null ? catcher.getCustomName() : "Guard";
               this.store.logEvent(polity.id(), "LABOR_ESCAPE_CAUGHT", player.getName() + " caught by " + by + " -> jailed");
            }

            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public boolean isEscapedConvict(long polityId, UUID playerId) {
      String key = polityId + ":" + playerId;
      Long escapedAt = this.escapedConvicts.get(key);
      if (escapedAt == null) {
         return false;
      }

      if (System.currentTimeMillis() - escapedAt >= this.escapedConvictTtlMs()) {
         this.clearEscapedConvict(polityId, playerId);
         return false;
      }

      return true;
   }

   private long escapedConvictTtlMs() {
      return Math.max(60L, this.plugin.getConfig().getLong("crime.escaped-convict-seconds", 1800L)) * 1000L;
   }

   private void expireEscapedConvicts(long now) {
      long ttl = this.escapedConvictTtlMs();

      for (Entry<String, Long> entry : new HashMap<>(this.escapedConvicts).entrySet()) {
         if (entry.getValue() != null && now - entry.getValue() < ttl) {
            continue;
         }

         String key = entry.getKey();
         int split = key.indexOf(58);
         if (split <= 0) {
            this.escapedConvicts.remove(key);
            continue;
         }

         try {
            long polityId = Long.parseLong(key.substring(0, split));
            UUID playerId = UUID.fromString(key.substring(split + 1));
            this.clearEscapedConvict(polityId, playerId);
         } catch (IllegalArgumentException malformed) {
            this.escapedConvicts.remove(key);
         }
      }
   }

   private void persistLabor(UUID playerId, JailService.LaborRecord record) {
      if (this.store == null || playerId == null || record == null) {
         return;
      }

      Location site = record.site;
      if (site == null || site.getWorld() == null) {
         return;
      }

      String encoded = record.polityId
         + "|"
         + site.getWorld().getUID()
         + "|"
         + site.getX()
         + ","
         + site.getY()
         + ","
         + site.getZ()
         + "|"
         + (record.isLogs ? 1 : 0)
         + "|"
         + record.quota
         + "|"
         + record.progress
         + "|"
         + record.travelDeadline
         + "|"
         + record.expiresAt
         + "|"
         + (record.arrived ? 1 : 0)
         + "|"
         + (record.charges == null ? "" : record.charges.replace("|", "/"))
         + "|"
         + (record.assignedGuardId == null ? "" : record.assignedGuardId)
         + "|"
         + (record.fleeing ? 1 : 0)
         + "|"
         + record.lastGuardSightAt;
      this.store.saveRuntimeState(LABOR_NAMESPACE, Map.of(playerId.toString(), encoded));
   }

   private void clearLabor(UUID playerId) {
      if (this.store != null && playerId != null) {
         this.store.deleteRuntimeState(LABOR_NAMESPACE, List.of(playerId.toString()));
      }
   }

   private JailService.LaborRecord decodeLabor(String encoded) {
      if (encoded == null || encoded.isBlank()) {
         return null;
      }

      String[] parts = encoded.split("\\|", -1);
      if (parts.length < 13) {
         return null;
      }

      try {
         World world = this.plugin.getServer().getWorld(UUID.fromString(parts[1]));
         if (world == null) {
            return null;
         }

         String[] coords = parts[2].split(",", -1);
         if (coords.length != 3) {
            return null;
         }

         Location site = new Location(world, Double.parseDouble(coords[0]), Double.parseDouble(coords[1]), Double.parseDouble(coords[2]));
         UUID guardId = parts[10].isBlank() ? null : UUID.fromString(parts[10]);
         return new JailService.LaborRecord(
            Long.parseLong(parts[0]),
            site,
            "1".equals(parts[3]),
            Integer.parseInt(parts[4]),
            Integer.parseInt(parts[5]),
            Long.parseLong(parts[6]),
            Long.parseLong(parts[7]),
            "1".equals(parts[8]),
            parts[9],
            guardId,
            "1".equals(parts[11]),
            Long.parseLong(parts[12])
         );
      } catch (RuntimeException malformed) {
         return null;
      }
   }

   public void clearEscapedConvict(long polityId, UUID playerId) {
      this.escapedConvicts.remove(polityId + ":" + playerId);
      if (this.store != null) {
         this.store.deleteEscapedConvict(polityId, playerId);
      }
   }

   public void clearAllEscapedForPlayer(UUID playerId) {
      String suffix = ":" + playerId;
      List<Long> removed = new ArrayList<>();
      this.escapedConvicts.keySet().removeIf(k -> {
         if (k.endsWith(suffix)) {
            try {
               removed.add(Long.parseLong(k.substring(0, k.indexOf(58))));
            } catch (NumberFormatException var4) {
            }

            return true;
         } else {
            return false;
         }
      });
      if (this.store != null) {
         for (long pid : removed) {
            this.store.deleteEscapedConvict(pid, playerId);
         }
      }
   }

   public boolean isVillagerJailed(UUID villagerId) {
      return this.npcJailed.containsKey(villagerId);
   }

   public int jailedVillagerCount(long polityId) {
      int n = 0;

      for (JailService.NpcJailRecord r : this.npcJailed.values()) {
         if (r.polityId == polityId) {
            n++;
         }
      }

      return n;
   }

   public OptionalLong jailedPolity(UUID playerId) {
      JailService.JailRecord rec = this.jailed.get(playerId);
      return rec == null ? OptionalLong.empty() : OptionalLong.of(rec.polityId);
   }

   public long remainingSeconds(UUID playerId) {
      JailService.JailRecord r = this.jailed.get(playerId);
      return r == null ? 0L : Math.max(0L, (r.expiresAt - System.currentTimeMillis()) / 1000L);
   }

   public boolean isBailable(UUID playerId) {
      JailService.JailRecord r = this.jailed.get(playerId);
      if (r == null) {
         return false;
      }

      return isBailableCharges(r.charges);
   }

   public static boolean isBailableCharges(String charges) {
      String summary = charges == null ? "" : charges.toLowerCase();
      return !summary.contains("regicide") && !summary.contains("manslaughter") && !summary.contains("arson") && !summary.contains("jailbreak");
   }

   public int bailCost(UUID playerId) {
      return bailCostForSeconds(this.remainingSeconds(playerId));
   }

   public static int bailCostForSeconds(long remainingSeconds) {
      return (int)Math.max(4L, Math.min(32L, (Math.max(0L, remainingSeconds) + 4L) / 5L));
   }

   public Polity bailOutPlayer(UUID playerId, String payerName, int emeraldsPaid) {
      JailService.JailRecord rec = this.jailed.remove(playerId);
      if (rec == null) {
         return null;
      }

      if (this.store != null) {
         this.store.deletePlayerJail(playerId);
      }

      List<JailService.SavedBlock> releaseBackup = this.placePitExitLadder(rec.cell, rec.pitBackup);
      this.schedulePitRestore(releaseBackup, rec.cell, 12000L);
      this.openNearbyCellDoors(rec.cell);
      Polity polity = this.registry.byId(rec.polityId).orElse(null);
      Player prisoner = this.plugin.getServer().getPlayer(playerId);
      if (prisoner != null && !prisoner.isDead()) {
         prisoner.removePotionEffect(PotionEffectType.MINING_FATIGUE);
         prisoner.sendActionBar(Component.text("[JAIL] Released by " + payerName, NamedTextColor.GREEN));
      }

      if (polity != null && this.store != null) {
         String targetName = prisoner != null ? prisoner.getName() : playerId.toString().substring(0, 8);
         this.store.logEvent(polity.id(), "BAIL_PAID", payerName + " bailed " + targetName + " (" + emeraldsPaid + "em)");
      }

      return polity;
   }

   public boolean arrest(Polity polity, Player player) {
      if (!this.plugin.getConfig().getBoolean("crime.jail-enabled", true)) {
         return false;
      }

      if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
         return false;
      }

      if (!this.jailed.containsKey(player.getUniqueId()) && !this.activeLabor.containsKey(player.getUniqueId())) {
         World world = this.plugin.getServer().getWorld(polity.worldId());
         if (world == null) {
            return false;
         }

         boolean escaped = this.isEscapedConvict(polity.id(), player.getUniqueId());
         boolean immediateJail = escaped;
         Map<OffenseType, Integer> chargeMap = this.wanted.chargesOf(polity.id(), player.getUniqueId());

         for (OffenseType ot : chargeMap.keySet()) {
            if (ot.requiresImmediateJail()) {
               immediateJail = true;
               break;
            }
         }

         int priorOffenses = this.standing != null ? this.standing.crime(polity, player.getUniqueId()) : 0;
         boolean laborEnabled = this.plugin.getConfig().getBoolean("crime.labor-enabled", true);
         if (!immediateJail
            && laborEnabled
            && priorOffenses >= 2
            && this.startPenalLabor(polity, player, world, this.wanted.compactSummary(polity.id(), player.getUniqueId()))) {
            return true;
         }

         long baseSecs = Math.max(10L, this.plugin.getConfig().getLong("crime.jail-base-seconds", 25L));
         int heat = this.wanted.totalHeat(polity.id(), player.getUniqueId());
         long heaviestJail = 0L;

         for (OffenseType ot : chargeMap.keySet()) {
            heaviestJail = Math.max(heaviestJail, ot.jailSeconds());
         }

         long sentenceSecs = sentenceSeconds(baseSecs, heat, heaviestJail, escaped);
         return this.sendDirectToJail(
            polity, player, world, sentenceSecs, this.wanted.compactSummary(polity.id(), player.getUniqueId()), escaped ? "Escaped Convict" : null
         );
      } else {
         return false;
      }
   }

   public static long sentenceSeconds(long baseSeconds, int heat, long heaviestJailSeconds, boolean escapedConvict) {
      return Math.min(900L, Math.max(Math.max(10L, baseSeconds) + (long)heat * 10L, heaviestJailSeconds) * (escapedConvict ? 2L : 1L));
   }

   public static boolean canJail(boolean jailFootprintFound, Location holdingCell) {
      return jailFootprintFound && holdingCell != null;
   }

   private boolean sendDirectToJail(Polity polity, Player player, World world, long sentenceSecs, String charges, String overrideNote) {
      long expiresAt = System.currentTimeMillis() + sentenceSecs * 1000L;
      BuildFootprint jail = this.construction
         .findFootprint(polity.id(), "jail-house")
         .or(() -> this.construction.findFootprint(polity.id(), "courthouse"))
         .orElse(null);
      Location cellLoc = null;
      List<JailService.SavedBlock> pitBackup = new ArrayList<>();
      if (jail != null && world.isChunkLoaded(jail.centerX() >> 4, jail.centerZ() >> 4)) {
         cellLoc = findHoldingCell(world, jail);
      }

      if (!canJail(jail != null, cellLoc)) {
         return false;
      }

      String summary = overrideNote != null ? overrideNote + " · " + charges : charges;
      this.wanted.clear(polity.id(), player.getUniqueId());
      if (this.crimeResponse != null) {
         this.crimeResponse.clearSuspectState(polity.id(), player.getUniqueId());
      }

      this.clearEscapedConvict(polity.id(), player.getUniqueId());
      this.removeLaborTools(player);
      this.jailed.put(player.getUniqueId(), new JailService.JailRecord(polity.id(), cellLoc.clone(), expiresAt, summary, pitBackup));
      if (this.store != null) {
         this.store
            .savePlayerJail(
               new PolityStore.SavedPlayerJailRow(
                  player.getUniqueId(),
                  polity.id(),
                  world.getUID(),
                  cellLoc.getX(),
                  cellLoc.getY(),
                  cellLoc.getZ(),
                  expiresAt,
                  summary,
                  this.encodePit(pitBackup)
               )
            );
      }

      player.teleport(cellLoc);
      applyCellFatigue(player, (int)Math.min(sentenceSecs * 20L + 40L, 4800L));
      world.playSound(cellLoc, Sound.BLOCK_IRON_DOOR_CLOSE, 1.0F, 0.75F);
      player.showTitle(
         Title.title(
            Component.text("Jailed · " + polity.name(), NamedTextColor.GOLD),
            Component.text(sentenceSecs + "s · " + summary, NamedTextColor.GRAY),
            Times.times(Duration.ofMillis(100L), Duration.ofSeconds(2L), Duration.ofMillis(400L))
         )
      );
      return true;
   }

   private boolean startPenalLabor(Polity polity, Player player, World world, String charges) {
      JailService.LaborSite site = this.findLaborSite(world, polity);
      if (site == null) {
         return false;
      }

      long secs = Math.max(60L, this.plugin.getConfig().getLong("crime.labor-seconds", 180L));
      int quota = site.isLogs
         ? Math.max(4, this.plugin.getConfig().getInt("crime.labor-log-quota", 12))
         : Math.max(6, this.plugin.getConfig().getInt("crime.labor-stone-quota", 16));
      long now = System.currentTimeMillis();
      long travelDeadline = now + 60000L;
      long expiresAt = travelDeadline + secs * 1000L;
      UUID guardId = this.pickAvailableLaborGuard(world, polity);
      this.wanted.clear(polity.id(), player.getUniqueId());
      if (this.crimeResponse != null) {
         this.crimeResponse.clearSuspectState(polity.id(), player.getUniqueId());
      }

      JailService.LaborRecord labor = new JailService.LaborRecord(
         polity.id(), site.loc.clone(), site.isLogs, quota, 0, travelDeadline, expiresAt, false, charges, guardId, false, now
      );
      this.activeLabor.put(player.getUniqueId(), labor);
      this.persistLabor(player.getUniqueId(), labor);
      this.giveLaborTool(player, site.isLogs);
      world.playSound(player.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_0, 0.9F, 0.9F);
      String taskLabel = site.isLogs ? "Chop " + quota + " Logs" : "Mine " + quota + " Stone/Ore";
      int sx = site.loc.getBlockX();
      int sy = site.loc.getBlockY();
      int sz = site.loc.getBlockZ();
      player.showTitle(
         Title.title(
            Component.text("Forced Labor · " + polity.name(), NamedTextColor.GOLD),
            Component.text("Site (" + sx + ", " + sy + ", " + sz + ") · " + taskLabel, NamedTextColor.YELLOW),
            Times.times(Duration.ofMillis(120L), Duration.ofSeconds(3L), Duration.ofMillis(500L))
         )
      );
      String guardNote = guardId != null ? " A guard is escorting you." : "";
      player.sendMessage(
         Component.text(
            "["
               + polity.name()
               + "] Sentence: head to the "
               + (site.isLogs ? "forest" : "outcrop")
               + " at ("
               + sx
               + ", "
               + sy
               + ", "
               + sz
               + ") and "
               + taskLabel
               + " within "
               + formatTime(secs)
               + "."
               + guardNote,
            NamedTextColor.GOLD
         )
      );
      if (this.store != null) {
         this.store
            .logEvent(
               polity.id(), "LABOR_STARTED", player.getName() + ": " + taskLabel + " outside town" + (guardId != null ? " (guard assigned)" : " (unguarded)")
            );
      }

      return true;
   }

   private UUID pickAvailableLaborGuard(World world, Polity polity) {
      if (world != null && this.roles != null) {
         Set<UUID> busyGuards = new HashSet<>();

         for (JailService.LaborRecord r : this.activeLabor.values()) {
            if (r.assignedGuardId != null) {
               busyGuards.add(r.assignedGuardId);
            }
         }

         Location center = new Location(world, (polity.centerChunkX() << 4) + 8.5, 64.0, (polity.centerChunkZ() << 4) + 8.5);
         UUID bestMilitia = null;
         double bestMilitiaDist = Double.MAX_VALUE;
         UUID bestHorse = null;
         double bestHorseDist = Double.MAX_VALUE;
         UUID bestGolem = null;
         double bestGolemDist = Double.MAX_VALUE;

         for (Entity e : world.getEntities()) {
            if (!e.isDead() && !busyGuards.contains(e.getUniqueId())) {
               if (e instanceof Villager v && !this.npcJailed.containsKey(v.getUniqueId())) {
                  double dSq = v.getLocation().distanceSquared(center);
                  if (!(dSq > 9216.0)) {
                     if (this.roles.hasRole(v, RoleType.MILITIA, polity.id())) {
                        if (dSq < bestMilitiaDist) {
                           bestMilitiaDist = dSq;
                           bestMilitia = v.getUniqueId();
                        }
                     } else if (this.roles.hasRole(v, RoleType.HORSE_GUARD, polity.id()) && dSq < bestHorseDist) {
                        bestHorseDist = dSq;
                        bestHorse = v.getUniqueId();
                     }
                  }
               } else if (e instanceof IronGolem g && this.roles.hasRole(g, RoleType.GUARD, polity.id())) {
                  double dSq = g.getLocation().distanceSquared(center);
                  if (dSq <= 9216.0 && dSq < bestGolemDist) {
                     bestGolemDist = dSq;
                     bestGolem = g.getUniqueId();
                  }
               }
            }
         }

         if (bestMilitia != null) {
            return bestMilitia;
         } else {
            return bestHorse != null ? bestHorse : bestGolem;
         }
      } else {
         return null;
      }
   }

   private boolean isGuardAlive(UUID guardId, World world) {
      return guardId != null && world != null
         ? this.plugin.getServer().getEntity(guardId) instanceof LivingEntity le && !le.isDead() && world.equals(le.getWorld())
         : false;
   }

   private boolean hasPolityGuardSight(Polity polity, Player player, double maxDist) {
      if (player != null && player.getWorld() != null) {
         for (Entity e : player.getWorld().getNearbyEntities(player.getLocation(), maxDist, 14.0, maxDist)) {
            if (e instanceof LivingEntity le && !le.isDead()) {
               boolean isTownGuard = e instanceof IronGolem g && this.roles != null && this.roles.hasRole(g, RoleType.GUARD, polity.id())
                  || e instanceof Villager v
                     && this.roles != null
                     && !this.npcJailed.containsKey(v.getUniqueId())
                     && (this.roles.hasRole(v, RoleType.MILITIA, polity.id()) || this.roles.hasRole(v, RoleType.HORSE_GUARD, polity.id()));
               if (isTownGuard && le.hasLineOfSight(player)) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public boolean onLaborBlockBreak(Player player, Block block) {
      JailService.LaborRecord rec = this.activeLabor.get(player.getUniqueId());
      if (rec != null && !rec.fleeing && block != null) {
         Material m = block.getType();
         boolean matches = rec.isLogs ? Tag.LOGS.isTagged(m) : isMineableLaborBlock(m);
         if (!matches) {
            return false;
         }

         double workRadius = LABOR_ARRIVAL_RADIUS;
         if (block.getWorld().equals(rec.site.getWorld()) && !(block.getLocation().distanceSquared(rec.site) > workRadius * workRadius)) {
            long now = System.currentTimeMillis();
            long quotaMs = Math.max(60L, this.plugin.getConfig().getLong("crime.labor-seconds", 180L)) * 1000L;
            long activeExpiry = rec.arrived ? rec.expiresAt : now + quotaMs;
            boolean nowArrived = true;
            int next = rec.progress + 1;
            long left = Math.max(0L, (activeExpiry - now) / 1000L);
            if (next < rec.quota) {
               JailService.LaborRecord advanced = new JailService.LaborRecord(
                  rec.polityId,
                  rec.site,
                  rec.isLogs,
                  rec.quota,
                  next,
                  rec.travelDeadline,
                  activeExpiry,
                  nowArrived,
                  rec.charges,
                  rec.assignedGuardId,
                  false,
                  now
               );
               this.activeLabor.put(player.getUniqueId(), advanced);
               this.persistLabor(player.getUniqueId(), advanced);
               player.sendActionBar(
                  Component.text(
                     "LABOR " + next + "/" + rec.quota + (rec.isLogs ? " logs" : " stone") + " · " + formatTime(left) + " left", NamedTextColor.YELLOW
                  )
               );
               return true;
            }

            this.activeLabor.remove(player.getUniqueId());
            this.clearLabor(player.getUniqueId());
            this.removeLaborTools(player);
            Polity polity = this.registry.byId(rec.polityId).orElse(null);
            if (polity != null) {
               World w = this.plugin.getServer().getWorld(polity.worldId());
               if (w != null) {
                  w.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9F, 1.2F);
               }

               if (this.standing != null) {
                  this.standing.reduceCrime(polity, player.getUniqueId(), 1);
               }

               if (this.settlements != null) {
                  try {
                     this.settlements.deposit(polity, rec.isLogs ? "wood" : "stone", Math.max(2, rec.quota / 2));
                     if (this.politics == null || !this.politics.isRioting(polity.id())) {
                        SettlementState cur = this.settlements.get(polity);
                        this.settlements.replace(cur.withStability(Math.min(100, cur.stability() + 1), Math.max(0, cur.unrest() - 2)));
                     }
                  } catch (SQLException var21) {
                  }
               }

               if (this.store != null) {
                  this.store.logEvent(polity.id(), "LABOR_DONE", player.getName() + " completed " + rec.quota + (rec.isLogs ? " logs" : " stone"));
               }

               player.showTitle(
                  Title.title(
                     Component.text("Sentence Complete", NamedTextColor.GREEN),
                     Component.text("Debt paid · Standing improved in " + polity.name(), NamedTextColor.GRAY),
                     Times.times(Duration.ofMillis(100L), Duration.ofSeconds(2L), Duration.ofMillis(400L))
                  )
               );
            }

            return true;
         } else {
            player.sendActionBar(
               Component.text("Reach the assigned wild site (" + rec.site.getBlockX() + ", " + rec.site.getBlockZ() + ") to begin labor.", NamedTextColor.RED)
            );
            return false;
         }
      } else {
         return false;
      }
   }

   private JailService.LaborSite findLaborSite(World world, Polity polity) {
      int cx = (polity.centerChunkX() << 4) + 8;
      int cz = (polity.centerChunkZ() << 4) + 8;
      int minDist = Math.max(38, this.plugin.getConfig().getInt("crime.labor-outside-min-blocks", 42));
      int maxDist = Math.max(minDist + 24, this.plugin.getConfig().getInt("crime.labor-outside-max-blocks", 96));
      Location bestForest = null;
      double bestForestDist = Double.MAX_VALUE;

      for (int r = minDist; r <= maxDist; r += 8) {
         for (int angleIdx = 0; angleIdx < 16; angleIdx++) {
            double ang = (Math.PI * 2) * angleIdx / 16.0;
            int x = cx + (int)Math.round(Math.cos(ang) * r);
            int z = cz + (int)Math.round(Math.sin(ang) * r);
            if (world.isChunkLoaded(x >> 4, z >> 4) && this.isOutsideAllPolities(world, x, z)) {
               int gy = ConstructionService.naturalGroundY(world, x, z);
               Material ground = world.getBlockAt(x, gy - 1, z).getType();
               if (ground != Material.WATER && ground != Material.LAVA) {
                  int logs = 0;

                  for (int dx = -5; dx <= 5; dx += 2) {
                     for (int dz = -5; dz <= 5; dz += 2) {
                        for (int dy = 0; dy <= 5; dy++) {
                           if (Tag.LOGS.isTagged(world.getBlockAt(x + dx, gy + dy, z + dz).getType())) {
                              logs++;
                              break;
                           }
                        }
                     }
                  }

                  if (logs >= 4) {
                     double dSq = (x - cx) * (x - cx) + (z - cz) * (z - cz);
                     if (dSq < bestForestDist) {
                        bestForestDist = dSq;
                        bestForest = new Location(world, x + 0.5, gy, z + 0.5);
                     }
                  }
               }
            }
         }

         if (bestForest != null) {
            break;
         }
      }

      if (bestForest != null) {
         return new JailService.LaborSite(bestForest, true);
      }

      for (int r = minDist; r <= maxDist; r += 8) {
         for (int angleIdx = 0; angleIdx < 12; angleIdx++) {
            double ang = (Math.PI * 2) * angleIdx / 12.0;
            int x = cx + (int)Math.round(Math.cos(ang) * r);
            int z = cz + (int)Math.round(Math.sin(ang) * r);
            if (world.isChunkLoaded(x >> 4, z >> 4) && this.isOutsideAllPolities(world, x, z)) {
               int gy = ConstructionService.naturalGroundY(world, x, z);

               for (int dy = -1; dy >= -4; dy--) {
                  Material below = world.getBlockAt(x, gy + dy, z).getType();
                  if (isMineableLaborBlock(below)) {
                     return new JailService.LaborSite(new Location(world, x + 0.5, gy, z + 0.5), false);
                  }
               }
            }
         }
      }

      for (int angleIdx = 0; angleIdx < 8; angleIdx++) {
         double ang = (Math.PI * 2) * angleIdx / 8.0;
         int fx = cx + (int)Math.round(Math.cos(ang) * (minDist + 10));
         int fz = cz + (int)Math.round(Math.sin(ang) * (minDist + 10));
         if (world.isChunkLoaded(fx >> 4, fz >> 4) && this.isOutsideAllPolities(world, fx, fz)) {
            return new JailService.LaborSite(new Location(world, fx + 0.5, ConstructionService.naturalGroundY(world, fx, fz), fz + 0.5), false);
         }
      }

      return null;
   }

   private boolean isOutsideAllPolities(World world, int x, int z) {
      int chunkX = x >> 4;
      int chunkZ = z >> 4;

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            if (this.registry.isClaimed(world.getUID(), chunkX + dx, chunkZ + dz)) {
               return false;
            }
         }
      }

      return this.registry.near(new Location(world, x + 0.5, 64.0, z + 0.5), 14).isEmpty();
   }

   private static boolean isMineableLaborBlock(Material m) {
      String n = m.name();
      return m == Material.STONE
         || m == Material.COBBLESTONE
         || m == Material.DEEPSLATE
         || m == Material.COBBLED_DEEPSLATE
         || m == Material.GRANITE
         || m == Material.DIORITE
         || m == Material.ANDESITE
         || m == Material.TUFF
         || m == Material.SANDSTONE
         || n.endsWith("_ORE");
   }

   private void giveLaborTool(Player player, boolean axe) {
      this.removeLaborTools(player);
      ItemStack tool = new ItemStack(axe ? Material.STONE_AXE : Material.STONE_PICKAXE);
      ItemMeta meta = tool.getItemMeta();
      if (meta != null) {
         meta.displayName(Component.text(axe ? "Town Labor Axe" : "Town Labor Pickaxe", NamedTextColor.GRAY));
         meta.getPersistentDataContainer().set(this.laborToolKey, PersistentDataType.BYTE, (byte)1);
         tool.setItemMeta(meta);
      }

      player.getInventory().addItem(new ItemStack[]{tool});
   }

   private void removeLaborTools(Player player) {
      ItemStack[] contents = player.getInventory().getContents();
      boolean changed = false;

      for (int i = 0; i < contents.length; i++) {
         if (this.isLaborTool(contents[i])) {
            contents[i] = null;
            changed = true;
         }
      }

      if (changed) {
         player.getInventory().setContents(contents);
      }

      if (this.isLaborTool(player.getItemOnCursor())) {
         player.setItemOnCursor(null);
      }

      for (Entity e : player.getWorld().getNearbyEntities(player.getLocation(), 4.0, 4.0, 4.0)) {
         if (e instanceof Item dropped && this.isLaborTool(dropped.getItemStack())) {
            dropped.remove();
         }
      }
   }

   private boolean isLaborTool(ItemStack item) {
      if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
         return false;
      }

      ItemMeta meta = item.getItemMeta();
      return meta != null && meta.getPersistentDataContainer().has(this.laborToolKey, PersistentDataType.BYTE);
   }

   private static String formatTime(long secs) {
      long m = secs / 60L;
      long s = secs % 60L;
      return m > 0L ? m + "m " + String.format("%02d", s) + "s" : s + "s";
   }

   public boolean arrestVillager(Polity polity, Villager villager, OffenseType offense) {
      if (!this.plugin.getConfig().getBoolean("crime.jail-enabled", true)) {
         return false;
      }

      if (this.npcJailed.containsKey(villager.getUniqueId())) {
         return false;
      }

      World world = this.plugin.getServer().getWorld(polity.worldId());
      if (world == null) {
         return false;
      }

      long sentenceSecs = Math.max(20L, offense.jailSeconds() + 15L);
      long expiresAt = System.currentTimeMillis() + sentenceSecs * 1000L;
      BuildFootprint jail = this.construction
         .findFootprint(polity.id(), "jail-house")
         .or(() -> this.construction.findFootprint(polity.id(), "courthouse"))
         .orElse(null);
      Location cellLoc = null;
      List<JailService.SavedBlock> pitBackup = new ArrayList<>();
      if (jail != null && world.isChunkLoaded(jail.centerX() >> 4, jail.centerZ() >> 4)) {
         cellLoc = findHoldingCell(world, jail);
      }

      if (!canJail(jail != null, cellLoc)) {
         return false;
      }

      List<JailService.SavedBlock> entryDoorway = this.openCellEntry(world, cellLoc);
      this.npcJailed
         .put(villager.getUniqueId(), new JailService.NpcJailRecord(polity.id(), cellLoc.clone(), expiresAt, offense, pitBackup, false, entryDoorway));
      if (this.store != null) {
         this.store
            .saveNpcJail(
               new PolityStore.SavedNpcJailRow(
                  villager.getUniqueId(),
                  polity.id(),
                  world.getUID(),
                  cellLoc.getX(),
                  cellLoc.getY(),
                  cellLoc.getZ(),
                  expiresAt,
                  offense,
                  this.encodeNpcPit(pitBackup, entryDoorway)
               )
            );
      }

      if (this.roles != null) {
         this.roles.setFugitive(villager, false);
      }

      villager.getPathfinder().moveTo(cellLoc, 0.65);
      world.playSound(cellLoc, Sound.BLOCK_IRON_DOOR_OPEN, 0.9F, 0.85F);
      if (this.store != null) {
         String name = villager.getCustomName() != null ? villager.getCustomName() : "Citizen";
         this.store.logEvent(polity.id(), "NPC_ARRESTED", name + " (" + offense.label() + ", " + sentenceSecs + "s)");
      }

      return true;
   }

   public int breakOutVillagersNear(Location brokenBlock, Player rescuer) {
      if (brokenBlock != null && brokenBlock.getWorld() != null) {
         int freed = 0;

         for (Entry<UUID, JailService.NpcJailRecord> entry : new HashMap<>(this.npcJailed).entrySet()) {
            JailService.NpcJailRecord rec = entry.getValue();
            if (brokenBlock.getWorld().equals(rec.cell.getWorld()) && !(brokenBlock.distanceSquared(rec.cell) > 16.0)) {
               this.npcJailed.remove(entry.getKey());
               if (this.store != null) {
                  this.store.deleteNpcJail(entry.getKey());
               }

               restorePit(rec.entryDoorway);
               this.schedulePitRestore(rec.pitBackup, rec.cell, 45000L);
               if (this.plugin.getServer().getEntity(entry.getKey()) instanceof Villager v && !v.isDead()) {
                  if (this.roles != null) {
                     CitizenTrait trait = this.roles.getOrCreateTrait(v);
                     this.roles.setFugitive(v, true);
                     this.roles.addGrudge(v, trait == CitizenTrait.RECKLESS ? 4 : 3);
                  }

                  v.getPathfinder().moveTo(brokenBlock.clone().add(0.5, 0.0, 0.5), 0.72);
                  brokenBlock.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, v.getEyeLocation(), 8, 0.4, 0.3, 0.4, 0.0);
                  brokenBlock.getWorld().spawnParticle(Particle.LARGE_SMOKE, v.getLocation().add(0.0, 0.6, 0.0), 6, 0.4, 0.3, 0.4, 0.02);
               }

               Polity polity = this.registry.byId(rec.polityId).orElse(null);
               if (polity != null) {
                  if (this.store != null) {
                     this.store.logEvent(polity.id(), "NPC_JAILBREAK", (rescuer != null ? rescuer.getName() : "Outlaw") + " busted prisoner free!");
                  }

                  if (rescuer != null && this.crimeResponse != null) {
                     this.crimeResponse.offense(polity, rescuer, brokenBlock, OffenseType.JAILBREAK);
                  }
               }

               freed++;
            }
         }

         if (freed > 0) {
            brokenBlock.getWorld().playSound(brokenBlock, Sound.BLOCK_BELL_USE, 1.3F, 0.65F);
            if (rescuer != null) {
               rescuer.sendActionBar(Component.text("[JAIL] " + freed + " prisoner(s) freed", NamedTextColor.RED));
            }
         }

         return freed;
      } else {
         return 0;
      }
   }

   public void triggerJailbreak(Player player, Location where) {
      JailService.JailRecord rec = this.jailed.remove(player.getUniqueId());
      if (rec != null) {
         if (this.store != null) {
            this.store.deletePlayerJail(player.getUniqueId());
         }

         this.schedulePitRestore(rec.pitBackup, rec.cell, 45000L);
         player.removePotionEffect(PotionEffectType.MINING_FATIGUE);
         Polity polity = this.registry.byId(rec.polityId).orElse(null);
         if (polity != null && this.crimeResponse != null) {
            this.crimeResponse.offense(polity, player, where, OffenseType.JAILBREAK);
         }

         World w = where.getWorld();
         if (w != null) {
            w.playSound(where, Sound.BLOCK_BELL_USE, 1.5F, 0.6F);
            w.playSound(where, Sound.ITEM_GOAT_HORN_SOUND_0, 1.1F, 0.75F);
         }
      }
   }

   public void releaseOnDeath(UUID playerId) {
      JailService.JailRecord rec = this.jailed.remove(playerId);
      if (rec != null) {
         if (this.store != null) {
            this.store.deletePlayerJail(playerId);
         }

         this.schedulePitRestore(rec.pitBackup, rec.cell, 15000L);
      }

      JailService.LaborRecord lr = this.activeLabor.remove(playerId);
      if (lr != null) {
         this.clearLabor(playerId);
         Player p = this.plugin.getServer().getPlayer(playerId);
         if (p != null) {
            this.removeLaborTools(p);
         }
      }

      this.clearAllEscapedForPlayer(playerId);
   }

   public void tick() {
      long now = System.currentTimeMillis();
      this.expireEscapedConvicts(now);
      double escapeRadius = Math.max(16.0, this.plugin.getConfig().getDouble("crime.labor-escape-radius", 32.0));
      double freeRadius = Math.max(escapeRadius + 12.0, this.plugin.getConfig().getDouble("crime.labor-free-radius", 56.0));

      for (Entry<UUID, JailService.LaborRecord> entry : new HashMap<>(this.activeLabor).entrySet()) {
         UUID playerId = entry.getKey();
         JailService.LaborRecord rec = entry.getValue();
         Player player = this.plugin.getServer().getPlayer(playerId);
         Polity polity = this.registry.byId(rec.polityId).orElse(null);
         if (polity == null) {
            this.activeLabor.remove(playerId);
            this.clearLabor(playerId);
            if (player != null) {
               this.removeLaborTools(player);
            }
         } else if (player != null && !player.isDead()) {
            World world = this.plugin.getServer().getWorld(polity.worldId());
            UUID guardId = this.isGuardAlive(rec.assignedGuardId, world) ? rec.assignedGuardId : null;
            if (guardId != rec.assignedGuardId) {
               rec = new JailService.LaborRecord(
                  rec.polityId,
                  rec.site,
                  rec.isLogs,
                  rec.quota,
                  rec.progress,
                  rec.travelDeadline,
                  rec.expiresAt,
                  rec.arrived,
                  rec.charges,
                  guardId,
                  rec.fleeing,
                  rec.lastGuardSightAt
               );
               this.activeLabor.put(playerId, rec);
               this.persistLabor(playerId, rec);
            }

            double distSq = player.getWorld().equals(rec.site.getWorld()) ? player.getLocation().distanceSquared(rec.site) : Double.MAX_VALUE;
            if (rec.fleeing) {
               boolean seenByGuard = this.hasPolityGuardSight(polity, player, 26.0);
               long lastSeen = seenByGuard ? now : rec.lastGuardSightAt;
               if (seenByGuard && lastSeen != rec.lastGuardSightAt) {
                  rec = new JailService.LaborRecord(
                     rec.polityId,
                     rec.site,
                     rec.isLogs,
                     rec.quota,
                     rec.progress,
                     rec.travelDeadline,
                     rec.expiresAt,
                     rec.arrived,
                     rec.charges,
                     guardId,
                     true,
                     lastSeen
                  );
                  this.activeLabor.put(playerId, rec);
                  this.persistLabor(playerId, rec);
               }

               boolean farAndClear = distSq > freeRadius * freeRadius && !this.hasPolityGuardSight(polity, player, 18.0);
               boolean shookGuards = distSq > escapeRadius * escapeRadius && now - lastSeen >= (guardId == null ? 6000L : 12000L);
               boolean wrongWorld = !player.getWorld().equals(rec.site.getWorld());
               if (!farAndClear && !shookGuards && !wrongWorld) {
                  player.sendActionBar(Component.text("WANTED · " + polity.name(), NamedTextColor.RED));
               } else {
                  this.activeLabor.remove(playerId);
                  this.clearLabor(playerId);
                  this.removeLaborTools(player);
                  this.escapedConvicts.put(polity.id() + ":" + playerId, now);
                  if (this.settlements != null && (this.politics == null || !this.politics.isRuined(polity.id()))) {
                     try {
                        SettlementState cur = this.settlements.get(polity);
                        this.settlements
                           .replace(cur.withStability(cur.stability(), Math.min(100, cur.unrest() + 2)).withApproval(Math.max(0, cur.approval() - 2)));
                     } catch (SQLException var24) {
                     }
                  }

                  if (this.store != null) {
                     this.store.saveEscapedConvict(polity.id(), playerId, now, "Escaped penal labor");
                     this.store.logEvent(polity.id(), "LABOR_ESCAPED", "[ESCAPED] " + player.getName());
                  }

                  player.showTitle(
                     Title.title(
                        Component.text("Escaped Convict", NamedTextColor.DARK_RED),
                        Component.text("Returning to " + polity.name() + ": guards will pursue you.", NamedTextColor.RED),
                        Times.times(Duration.ofMillis(100L), Duration.ofSeconds(3L), Duration.ofMillis(500L))
                     )
                  );
               }
            } else if (!rec.arrived) {
               if (distSq <= LABOR_ARRIVAL_RADIUS * LABOR_ARRIVAL_RADIUS) {
                  long quotaMs = Math.max(60L, this.plugin.getConfig().getLong("crime.labor-seconds", 180L)) * 1000L;
                  long newExpiry = now + quotaMs;
                  JailService.LaborRecord arrived = new JailService.LaborRecord(
                     rec.polityId, rec.site, rec.isLogs, rec.quota, rec.progress, rec.travelDeadline, newExpiry, true, rec.charges, guardId, false, now
                  );
                  this.activeLabor.put(playerId, arrived);
                  this.persistLabor(playerId, arrived);
                  if (world != null) {
                     world.playSound(player.getLocation(), Sound.BLOCK_BELL_USE, 0.9F, 1.15F);
                  }

                  player.sendActionBar(
                     Component.text(
                        "Arrived! Chop/mine " + rec.quota + (rec.isLogs ? " logs" : " stone") + " within " + formatTime(quotaMs / 1000L), NamedTextColor.GREEN
                     )
                  );
               } else {
                  boolean strayedFar = world != null
                     && player.getWorld().equals(world)
                     && distSq > (freeRadius + 16.0) * (freeRadius + 16.0)
                     && this.registry.near(player.getLocation(), 16).filter(x -> x.id() == polity.id()).isEmpty();
                  if (now < rec.travelDeadline && !strayedFar) {
                     if (world != null && player.getWorld().equals(world)) {
                        Location pLoc = player.getEyeLocation();
                        Vector dir = rec.site.toVector().subtract(pLoc.toVector());
                        double len = dir.length();
                        if (len > 2.0) {
                           dir.normalize();

                           for (int step = 3; step <= Math.min(18, (int)len); step += 3) {
                              world.spawnParticle(Particle.HAPPY_VILLAGER, pLoc.clone().add(dir.clone().multiply(step)), 1, 0.05, 0.05, 0.05, 0.0);
                           }
                        }

                        world.spawnParticle(Particle.END_ROD, rec.site.clone().add(0.0, 3.0, 0.0), 3, 0.3, 1.5, 0.3, 0.01);
                     }

                     long tLeft = Math.max(1L, (rec.travelDeadline - now) / 1000L);
                     int meters = Double.isFinite(distSq) ? (int)Math.round(Math.sqrt(distSq)) : 999;
                     player.sendActionBar(
                        Component.text(
                           "WALK TO LABOR (" + rec.site.getBlockX() + ", " + rec.site.getBlockZ() + ") · " + meters + "m · " + formatTime(tLeft),
                           NamedTextColor.YELLOW
                        )
                     );
                  } else {
                     boolean seen = this.hasPolityGuardSight(polity, player, 26.0);
                     JailService.LaborRecord strayed = new JailService.LaborRecord(
                        rec.polityId,
                        rec.site,
                        rec.isLogs,
                        rec.quota,
                        rec.progress,
                        rec.travelDeadline,
                        rec.expiresAt,
                        false,
                        rec.charges,
                        guardId,
                        true,
                        seen ? now : now - 10000L
                     );
                     this.activeLabor.put(playerId, strayed);
                     this.persistLabor(playerId, strayed);
                     if (world != null && seen) {
                        world.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0F, 0.85F);
                     }

                     if (this.store != null) {
                        this.store.logEvent(polity.id(), "LABOR_BOLTED", player.getName() + " refused labor walk — chase begun");
                     }
                  }
               }
            } else if (now >= rec.expiresAt) {
               boolean seen = this.hasPolityGuardSight(polity, player, 26.0);
               JailService.LaborRecord fleeing = new JailService.LaborRecord(
                  rec.polityId,
                  rec.site,
                  rec.isLogs,
                  rec.quota,
                  rec.progress,
                  rec.travelDeadline,
                  rec.expiresAt,
                  true,
                  rec.charges,
                  guardId,
                  true,
                  seen ? now : now - 10000L
               );
               this.activeLabor.put(playerId, fleeing);
               this.persistLabor(playerId, fleeing);
               if (world != null && seen) {
                  world.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0F, 0.85F);
               }

               if (this.store != null) {
                  this.store.logEvent(polity.id(), "LABOR_FAILED", player.getName() + " missed quota — guards alerted");
               }
            } else if (distSq > escapeRadius * escapeRadius) {
               boolean seen = this.hasPolityGuardSight(polity, player, 26.0);
               JailService.LaborRecord fleeing = new JailService.LaborRecord(
                  rec.polityId,
                  rec.site,
                  rec.isLogs,
                  rec.quota,
                  rec.progress,
                  rec.travelDeadline,
                  rec.expiresAt,
                  true,
                  rec.charges,
                  guardId,
                  true,
                  seen ? now : now - 10000L
               );
               this.activeLabor.put(playerId, fleeing);
               this.persistLabor(playerId, fleeing);
               if (world != null && seen) {
                  world.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0F, 0.85F);
                  world.playSound(player.getLocation(), Sound.BLOCK_BELL_USE, 0.8F, 0.7F);
               }

               if (this.store != null) {
                  this.store.logEvent(polity.id(), "LABOR_BOLTED", player.getName() + " bolted from labor site — chase begun");
               }
            } else {
               long left = Math.max(1L, (rec.expiresAt - now) / 1000L);
               player.sendActionBar(
                  Component.text(
                     "LABOR " + rec.progress + "/" + rec.quota + (rec.isLogs ? " logs" : " stone") + " · " + formatTime(left) + " left", NamedTextColor.YELLOW
                  )
               );
            }
         } else if (now >= rec.expiresAt) {
            this.activeLabor.remove(playerId);
            this.clearLabor(playerId);
            this.escapedConvicts.put(polity.id() + ":" + playerId, now);
            if (this.store != null) {
               this.store.saveEscapedConvict(polity.id(), playerId, now, "Logged out during labor");
            }
         }
      }

      for (Entry<UUID, JailService.JailRecord> entry : new HashMap<>(this.jailed).entrySet()) {
         UUID playerId = entry.getKey();
         JailService.JailRecord rec = entry.getValue();
         Player player = this.plugin.getServer().getPlayer(playerId);
         if (player != null && !player.isDead()) {
            if (now >= rec.expiresAt) {
               this.jailed.remove(playerId);
               if (this.store != null) {
                  this.store.deletePlayerJail(playerId);
               }

               List<JailService.SavedBlock> releaseBackup = this.placePitExitLadder(rec.cell, rec.pitBackup);
               this.schedulePitRestore(releaseBackup, rec.cell, 12000L);
               this.openNearbyCellDoors(rec.cell);
               player.removePotionEffect(PotionEffectType.MINING_FATIGUE);
               Polity polity = this.registry.byId(rec.polityId).orElse(null);
               if (polity != null) {
                  player.sendActionBar(Component.text("[JAIL] Released from " + polity.name(), NamedTextColor.GREEN));
               }
            } else if (player.getWorld().equals(rec.cell.getWorld()) && !(player.getLocation().distanceSquared(rec.cell) > 25.0)) {
               applyCellFatigue(player, 100);
               long left = Math.max(1L, (rec.expiresAt - now) / 1000L);
               player.sendActionBar(Component.text("JAILED | " + left + "s | " + rec.charges, NamedTextColor.GOLD));
            } else {
               this.triggerJailbreak(player, player.getLocation());
            }
         } else if (now >= rec.expiresAt) {
            this.jailed.remove(playerId);
            if (this.store != null) {
               this.store.deletePlayerJail(playerId);
            }

            this.schedulePitRestore(rec.pitBackup, rec.cell, 15000L);
         }
      }

      for (Entry<UUID, JailService.NpcJailRecord> entry : new HashMap<>(this.npcJailed).entrySet()) {
         UUID villagerId = entry.getKey();
         JailService.NpcJailRecord rec = entry.getValue();
         Entity ent = this.plugin.getServer().getEntity(villagerId);
         if (ent instanceof Villager v && !v.isDead()) {
            if (now >= rec.expiresAt) {
               this.npcJailed.remove(villagerId);
               if (this.store != null) {
                  this.store.deleteNpcJail(villagerId);
               }

               restorePit(rec.entryDoorway);
               List<JailService.SavedBlock> releaseBackup = this.placePitExitLadder(rec.cell, rec.pitBackup);
               this.schedulePitRestore(releaseBackup, rec.cell, 15000L);
               this.openNearbyCellDoors(rec.cell);
               Polity polity = this.registry.byId(rec.polityId).orElse(null);
               if (polity != null) {
                  World w = this.plugin.getServer().getWorld(polity.worldId());
                  if (w != null) {
                     int cx = (polity.centerChunkX() << 4) + 8;
                     int cz = (polity.centerChunkZ() << 4) + 8;
                     Location plaza = new Location(w, cx + 0.5, ConstructionService.naturalGroundY(w, cx, cz), cz + 0.5);
                     v.getPathfinder().moveTo(plaza, 0.58);
                  }

                  if (this.roles != null) {
                     CitizenTrait trait = this.roles.getOrCreateTrait(v);
                     int before = this.roles.grudgeLevel(v);
                     int after = trait.grudgeAfterSentence(before, rec.offense.heat());
                     this.roles.setGrudge(v, after);
                     if (trait == CitizenTrait.LAWFUL && this.store != null) {
                        String name = v.getCustomName() != null ? v.getCustomName() : "Citizen";
                        this.store.logEvent(polity.id(), "NPC_REFORMED", name + " (" + trait.label() + ") reformed");
                     } else if (this.store != null) {
                        String name = v.getCustomName() != null ? v.getCustomName() : "Citizen";
                        this.store.logEvent(polity.id(), "NPC_RELEASED", name + " completed sentence (grudge=" + after + ")");
                     }
                  } else if (this.store != null) {
                     String name = v.getCustomName() != null ? v.getCustomName() : "Citizen";
                     this.store.logEvent(polity.id(), "NPC_RELEASED", name + " completed sentence");
                  }
               }
            } else if (!rec.seated) {
               if (v.getWorld().equals(rec.cell.getWorld()) && v.getLocation().distanceSquared(rec.cell) <= 4.0) {
                  restorePit(rec.entryDoorway);
                  this.npcJailed
                     .put(villagerId, new JailService.NpcJailRecord(rec.polityId, rec.cell, rec.expiresAt, rec.offense, rec.pitBackup, true, List.of()));
                  v.getPathfinder().stopPathfinding();
                  rec.cell.getWorld().playSound(rec.cell, Sound.BLOCK_IRON_DOOR_CLOSE, 0.9F, 0.85F);
               } else if (!v.getPathfinder().hasPath()) {
                  v.getPathfinder().moveTo(rec.cell, 0.65);
               }
            } else if (!v.getWorld().equals(rec.cell.getWorld()) || v.getLocation().distanceSquared(rec.cell) > 6.25) {
               v.getPathfinder().moveTo(rec.cell, 0.65);
            }
         } else if (ent instanceof Villager || now >= rec.expiresAt) {
            this.npcJailed.remove(villagerId);
            if (this.store != null) {
               this.store.deleteNpcJail(villagerId);
            }

            restorePit(rec.entryDoorway);
            this.schedulePitRestore(rec.pitBackup, rec.cell, 15000L);
         }
      }

      this.ejectNonPrisonerPlayers();
      this.tickPendingPitRestores(now);
      this.cleanupOrphanPits(now);
      this.pitWardens.keySet().removeIf(pid -> this.activePitWatchSpot(pid) == null);
   }

   private void ejectNonPrisonerPlayers() {
      if (this.jailed.isEmpty() && this.npcJailed.isEmpty()) {
         return;
      }

      for (Player player : this.plugin.getServer().getOnlinePlayers()) {
         UUID id = player.getUniqueId();
         if (player.isDead() || this.jailed.containsKey(id)) {
            continue;
         }

         Location loc = player.getLocation();
         boolean inside = false;

         for (JailService.JailRecord rec : this.jailed.values()) {
            if (isInsidePitInterior(rec.cell, rec.pitBackup, loc)) {
               inside = true;
               break;
            }
         }

         if (!inside) {
            for (JailService.NpcJailRecord rec : this.npcJailed.values()) {
               if (isInsidePitInterior(rec.cell, rec.pitBackup, loc)) {
                  inside = true;
                  break;
               }
            }
         }

         if (inside) {
            Location outside = this.pitEscapeStepTarget(loc);
            if (outside != null) {
               player.teleport(outside);
               player.sendActionBar(Component.text("Ejected from jail pit", NamedTextColor.GRAY));
            }
         }
      }
   }

   private void cleanupOrphanPits(long now) {
      if (this.pitRegistry.isEmpty()) {
         return;
      }

      Iterator<Entry<String, List<JailService.SavedBlock>>> iterator = this.pitRegistry.entrySet().iterator();

      while (iterator.hasNext()) {
         Entry<String, List<JailService.SavedBlock>> entry = iterator.next();
         List<JailService.SavedBlock> backup = entry.getValue();
         if (backup == null || backup.isEmpty()) {
            iterator.remove();
            this.forgetPitKey(entry.getKey());
            continue;
         }

         Location anchor = backup.get(0).location;
         World world = anchor.getWorld();
         if (world == null || !world.isChunkLoaded(anchor.getBlockX() >> 4, anchor.getBlockZ() >> 4)) {
            continue;
         }

         if (this.pitStillInUse(world, anchor)) {
            continue;
         }

         this.evictNonPrisonersFromPit(world, backup);
         restorePit(backup);
         iterator.remove();
         this.forgetPitKey(entry.getKey());
      }
   }

   private boolean pitStillInUse(World world, Location anchor) {
      for (JailService.JailRecord rec : this.jailed.values()) {
         if (rec.cell != null && rec.cell.getWorld() != null && rec.cell.getWorld().equals(world)
            && Math.abs(rec.cell.getBlockX() - anchor.getBlockX()) <= 6 && Math.abs(rec.cell.getBlockZ() - anchor.getBlockZ()) <= 6) {
            return true;
         }
      }

      for (JailService.NpcJailRecord rec : this.npcJailed.values()) {
         if (rec.cell != null && rec.cell.getWorld() != null && rec.cell.getWorld().equals(world)
            && Math.abs(rec.cell.getBlockX() - anchor.getBlockX()) <= 6 && Math.abs(rec.cell.getBlockZ() - anchor.getBlockZ()) <= 6) {
            return true;
         }
      }

      return false;
   }

   private void evictNonPrisonersFromPit(World world, List<JailService.SavedBlock> backup) {
      int minX = Integer.MAX_VALUE;
      int minY = Integer.MAX_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int maxY = Integer.MIN_VALUE;
      int maxZ = Integer.MIN_VALUE;

      for (JailService.SavedBlock sb : backup) {
         int x = sb.location.getBlockX();
         int y = sb.location.getBlockY();
         int z = sb.location.getBlockZ();
         minX = Math.min(minX, x);
         minY = Math.min(minY, y);
         minZ = Math.min(minZ, z);
         maxX = Math.max(maxX, x);
         maxY = Math.max(maxY, y);
         maxZ = Math.max(maxZ, z);
      }

      double cx = (minX + maxX + 1) * 0.5;
      double cy = (minY + maxY + 1) * 0.5;
      double cz = (minZ + maxZ + 1) * 0.5;
      double rx = Math.max(2.0, (maxX - minX) * 0.5 + 1.5);
      double ry = Math.max(2.0, (maxY - minY) * 0.5 + 1.5);
      double rz = Math.max(2.0, (maxZ - minZ) * 0.5 + 1.5);

      List<LivingEntity> present = new ArrayList<>();
      for (Entity e : world.getNearbyEntities(new Location(world, cx, cy, cz), rx, ry, rz)) {
         if (e instanceof LivingEntity le && !le.isDead()) {
            UUID id = le.getUniqueId();
            if (!this.jailed.containsKey(id) && !this.npcJailed.containsKey(id)) {
               present.add(le);
            }
         }
      }

      if (present.isEmpty()) {
         return;
      }

      Location exit = null;
      int bx = (int)Math.floor(cx);
      int bz = (int)Math.floor(cz);
      for (int[] off : new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
         int ex = bx + off[0];
         int ez = bz + off[1];
         if (!world.isChunkLoaded(ex >> 4, ez >> 4)) {
            continue;
         }

         int ey = ConstructionService.naturalGroundY(world, ex, ez);
         Block below = world.getBlockAt(ex, ey - 1, ez);
         Block feet = world.getBlockAt(ex, ey, ez);
         Block head = world.getBlockAt(ex, ey + 1, ez);
         if (below.getType().isSolid() && !below.isLiquid() && feet.isPassable() && !feet.isLiquid() && head.isPassable() && !head.isLiquid()) {
            exit = new Location(world, ex + 0.5, ey, ez + 0.5);
            break;
         }
      }

      if (exit == null) {
         int ex = bx + 3;
         if (!world.isChunkLoaded(ex >> 4, bz >> 4)) {
            return;
         }

         exit = new Location(world, ex + 0.5, ConstructionService.naturalGroundY(world, ex, bz), bz + 0.5);
      }

      for (LivingEntity le : present) {
         le.teleport(exit);
      }
   }

   private void forgetPitKey(String key) {
      if (this.store != null) {
         this.store.deleteRuntimeState("jail_pits", List.of(key));
      }
   }

   private List<JailService.SavedBlock> openCellEntry(World world, Location cellLoc) {
      List<JailService.SavedBlock> opened = new ArrayList<>();
      if (world != null && cellLoc != null) {
         int x = cellLoc.getBlockX();
         int y = cellLoc.getBlockY();
         int z = cellLoc.getBlockZ();
         int[][] offsets = new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {0, -1}, {0, 1}, {1, 0}, {-1, 0}};

         for (int[] off : offsets) {
            for (int dy = 0; dy <= 4; dy++) {
               Block gateBlock = world.getBlockAt(x + off[0], y + dy, z + off[1]);
               if (Tag.FENCE_GATES.isTagged(gateBlock.getType()) && gateBlock.getBlockData() instanceof Openable openable) {
                  if (!openable.isOpen()) {
                     opened.add(new JailService.SavedBlock(gateBlock.getLocation(), gateBlock.getBlockData().clone()));
                     openable.setOpen(true);
                     gateBlock.setBlockData(openable, true);
                  }

                  return opened;
               }
            }

            Block b0 = world.getBlockAt(x + off[0], y, z + off[1]);
            Block b1 = world.getBlockAt(x + off[0], y + 1, z + off[1]);
            if (b0.getType() == Material.IRON_BARS || Tag.DOORS.isTagged(b0.getType())) {
               opened.add(new JailService.SavedBlock(b0.getLocation(), b0.getBlockData().clone()));
               b0.setType(Material.AIR, false);
               if (b1.getType() == Material.IRON_BARS || Tag.DOORS.isTagged(b1.getType())) {
                  opened.add(new JailService.SavedBlock(b1.getLocation(), b1.getBlockData().clone()));
                  b1.setType(Material.AIR, false);
               }

               return opened;
            }
         }

         return opened;
      } else {
         return opened;
      }
   }

   private void openNearbyCellDoors(Location cellLoc) {
      if (cellLoc != null && cellLoc.getWorld() != null) {
         World w = cellLoc.getWorld();
         int x = cellLoc.getBlockX();
         int y = cellLoc.getBlockY();
         int z = cellLoc.getBlockZ();

         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               for (int dy = 0; dy <= 4; dy++) {
                  Block b = w.getBlockAt(x + dx, y + dy, z + dz);
                  if (b.getBlockData() instanceof Openable openable && !openable.isOpen()) {
                     openable.setOpen(true);
                     b.setBlockData(openable, true);
                  }
               }
            }
         }
      }
   }

   private static Location findHoldingCell(World world, BuildFootprint fp) {
      int y = fp.baseY() + 1;
      Location best = null;
      int bestScore = -1;
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

      for (int x = fp.minX() + 1; x <= fp.maxX() - 1; x++) {
         for (int z = fp.minZ() + 1; z <= fp.maxZ() - 1; z++) {
            if (world.isChunkLoaded(x >> 4, z >> 4)) {
               Block feet = world.getBlockAt(x, y, z);
               Block head = world.getBlockAt(x, y + 1, z);
               boolean standable = feet.isPassable() && !feet.isLiquid() && head.isPassable();
               boolean bedStandable = feet.getType().name().endsWith("_BED") && head.isPassable();
               if (standable || bedStandable) {
                  int bars = 0;
                  int solidWalls = 0;

                  for (int[] d : dirs) {
                     Material side = world.getBlockAt(x + d[0], y, z + d[1]).getType();
                     if (side == Material.IRON_BARS || Tag.FENCES.isTagged(side) || Tag.FENCE_GATES.isTagged(side)) {
                        bars++;
                     } else if (side.isSolid() && !side.name().endsWith("_BED")) {
                        solidWalls++;
                     }
                  }

                  if (bars != 0 && bars + solidWalls >= 2) {
                     int score = bars * 10 + solidWalls * 3 + (standable ? 5 : 0);
                     if (score > bestScore) {
                        bestScore = score;
                        best = new Location(world, x + 0.5, bedStandable ? y + 0.6 : y, z + 0.5);
                     }
                  }
               }
            }
         }
      }

      return best;
   }

   private static void applyCellFatigue(Player player, int ticks) {
      player.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, ticks, 1, false, false, true));
   }

   public Location activePitWatchSpot(long polityId) {
      Location cell = null;

      for (JailService.JailRecord rec : this.jailed.values()) {
         if (rec.polityId == polityId && rec.cell != null && !rec.pitBackup.isEmpty()) {
            cell = rec.cell;
            break;
         }
      }

      if (cell == null) {
         for (JailService.NpcJailRecord rec : this.npcJailed.values()) {
            if (rec.polityId == polityId && rec.cell != null && !rec.pitBackup.isEmpty()) {
               cell = rec.cell;
               break;
            }
         }
      }

      if (cell != null && cell.getWorld() != null) {
         World w = cell.getWorld();
         int[][] outsideOffsets = new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}};

         for (int[] off : outsideOffsets) {
            int wx = cell.getBlockX() + off[0];
            int wz = cell.getBlockZ() + off[1];
            if (w.isChunkLoaded(wx >> 4, wz >> 4)) {
               int wy = ConstructionService.naturalGroundY(w, wx, wz);
               Block below = w.getBlockAt(wx, wy - 1, wz);
               Block feet = w.getBlockAt(wx, wy, wz);
               Block head = w.getBlockAt(wx, wy + 1, wz);
               if (below.getType().isSolid() && !below.isLiquid() && feet.isPassable() && !feet.isLiquid() && head.isPassable() && !head.isLiquid()) {
                  return new Location(w, wx + 0.5, wy, wz + 0.5);
               }
            }
         }

         int wx = cell.getBlockX() + 3;
         int wz = cell.getBlockZ();
         if (!w.isChunkLoaded(wx >> 4, wz >> 4)) {
            return null;
         }

         int fallbackY = ConstructionService.naturalGroundY(w, wx, wz);
         Block fallbackBelow = w.getBlockAt(wx, fallbackY - 1, wz);
         Block fallbackFeet = w.getBlockAt(wx, fallbackY, wz);
         Block fallbackHead = w.getBlockAt(wx, fallbackY + 1, wz);
         if (fallbackBelow.getType().isSolid() && !fallbackBelow.isLiquid() && fallbackFeet.isPassable() && !fallbackFeet.isLiquid() && fallbackHead.isPassable() && !fallbackHead.isLiquid()) {
            return new Location(w, wx + 0.5, fallbackY, wz + 0.5);
         }

         return null;
      } else {
         return null;
      }
   }

   public boolean isDesignatedPitWarden(long polityId, UUID guardId, List<Villager> candidates) {
      if (guardId != null && candidates != null && !candidates.isEmpty()) {
         Location pitWatch = this.activePitWatchSpot(polityId);
         if (pitWatch == null) {
            this.pitWardens.remove(polityId);
            return false;
         }

         UUID current = this.pitWardens.get(polityId);
         if (current != null) {
            for (Villager c : candidates) {
               if (!c.isDead() && c.isAdult() && current.equals(c.getUniqueId())) {
                  return current.equals(guardId);
               }
            }
         }

         Villager chosen = null;
         double bestDistSq = Double.MAX_VALUE;

         for (Villager c : candidates) {
            if (!c.isDead() && c.isAdult()) {
               double d = c.getWorld().equals(pitWatch.getWorld()) ? c.getLocation().distanceSquared(pitWatch) : Double.MAX_VALUE;
               if (chosen == null || d + 1.0 < bestDistSq || Math.abs(d - bestDistSq) <= 1.0 && c.getUniqueId().compareTo(chosen.getUniqueId()) < 0) {
                  chosen = c;
                  bestDistSq = d;
               }
            }
         }

         if (chosen == null) {
            return false;
         }

         this.pitWardens.put(polityId, chosen.getUniqueId());
         return chosen.getUniqueId().equals(guardId);
      } else {
         return false;
      }
   }

   public boolean isNearActiveJailPit(Location loc, double margin) {
      if (loc != null && loc.getWorld() != null) {
         for (JailService.JailRecord rec : this.jailed.values()) {
            if (matchesPitArea(rec.cell, rec.pitBackup, loc, margin, 8.0)) {
               return true;
            }
         }

         for (JailService.NpcJailRecord rec : this.npcJailed.values()) {
            if (matchesPitArea(rec.cell, rec.pitBackup, loc, margin, 8.0)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public static boolean isPitRescuable(String entityType) {
      return "Villager".equals(entityType) || "IronGolem".equals(entityType);
   }

   public boolean isNonPrisonerInsidePit(Entity entity) {
      if (entity == null) {
         return false;
      }

      UUID id = entity.getUniqueId();
      if (!this.jailed.containsKey(id) && !this.npcJailed.containsKey(id)) {
         Location loc = entity.getLocation();
         if (loc.getWorld() == null) {
            return false;
         }

         for (JailService.JailRecord rec : this.jailed.values()) {
            if (isInsidePitInterior(rec.cell, rec.pitBackup, loc)) {
               return true;
            }
         }

         for (JailService.NpcJailRecord rec : this.npcJailed.values()) {
            if (isInsidePitInterior(rec.cell, rec.pitBackup, loc)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public Location pitEscapeStepTarget(Location inside) {
      if (inside != null && inside.getWorld() != null) {
         Location cell = null;

         for (JailService.JailRecord rec : this.jailed.values()) {
            if (matchesPitArea(rec.cell, rec.pitBackup, inside, 3.0, 6.0)) {
               cell = rec.cell;
               break;
            }
         }

         if (cell == null) {
            for (JailService.NpcJailRecord rec : this.npcJailed.values()) {
               if (matchesPitArea(rec.cell, rec.pitBackup, inside, 3.0, 6.0)) {
                  cell = rec.cell;
                  break;
               }
            }
         }

         if (cell != null && cell.getWorld() != null) {
            this.openNearbyCellDoors(cell);
            World w = cell.getWorld();
            int[][] exits = new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}};

            for (int[] off : exits) {
               int ex = cell.getBlockX() + off[0];
               int ez = cell.getBlockZ() + off[1];
               if (w.isChunkLoaded(ex >> 4, ez >> 4)) {
                  int ey = ConstructionService.naturalGroundY(w, ex, ez);
                  if (w.getBlockAt(ex, ey - 1, ez).getType().isSolid() && w.getBlockAt(ex, ey, ez).isPassable() && w.getBlockAt(ex, ey + 1, ez).isPassable()) {
                     return new Location(w, ex + 0.5, ey, ez + 0.5);
                  }
               }
            }

            int ex = cell.getBlockX() + 3;
            int ez = cell.getBlockZ();
            return new Location(w, ex + 0.5, ConstructionService.naturalGroundY(w, ex, ez), ez + 0.5);
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static boolean matchesPitArea(Location cell, List<JailService.SavedBlock> pitBackup, Location loc, double margin, double maxDy) {
      if (cell != null && cell.getWorld() != null && pitBackup != null && !pitBackup.isEmpty()) {
         return !cell.getWorld().equals(loc.getWorld())
            ? false
            : Math.abs(loc.getX() - cell.getX()) <= margin && Math.abs(loc.getZ() - cell.getZ()) <= margin && Math.abs(loc.getY() - cell.getY()) <= maxDy;
      } else {
         return false;
      }
   }

   private static boolean isInsidePitInterior(Location cell, List<JailService.SavedBlock> pitBackup, Location loc) {
      if (cell != null && cell.getWorld() != null && pitBackup != null && !pitBackup.isEmpty()) {
         return !cell.getWorld().equals(loc.getWorld())
            ? false
            : Math.abs(loc.getX() - cell.getX()) <= 2.15
               && Math.abs(loc.getZ() - cell.getZ()) <= 2.15
               && loc.getY() >= cell.getY() - 1.5
               && loc.getY() <= cell.getY() + 3.25;
      } else {
         return false;
      }
   }

   private Location buildPitJail(World world, Polity polity, List<JailService.SavedBlock> backup) {
      Location site = this.findClearPitSite(world, polity);
      if (site == null) {
         return null;
      }

      int px = site.getBlockX();
      int groundY = site.getBlockY();
      int pz = site.getBlockZ();
      int minY = world.getMinHeight() + 1;
      int pitFloorY = Math.max(minY, groundY - 3);

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            Block floor = world.getBlockAt(px + dx, pitFloorY - 1, pz + dz);
            if (!floor.getType().isSolid()) {
               backup.add(new JailService.SavedBlock(floor.getLocation(), floor.getBlockData().clone()));
               floor.setType(Material.DIRT, false);
            }

            for (int y = pitFloorY; y <= groundY + 1; y++) {
               Block b = world.getBlockAt(px + dx, y, pz + dz);
               if (!b.getType().isAir()) {
                  backup.add(new JailService.SavedBlock(b.getLocation(), b.getBlockData().clone()));
                  b.setType(Material.AIR, false);
               }
            }
         }
      }

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
               int x = px + dx;
               int z = pz + dz;
               if (world.isChunkLoaded(x >> 4, z >> 4)) {
                  int localGroundY = ConstructionService.naturalGroundY(world, x, z);
                  int rimY = Math.max(localGroundY, groundY);

                  for (int sy = Math.min(localGroundY - 1, pitFloorY); sy <= rimY - 1; sy++) {
                     Block support = world.getBlockAt(x, sy, z);
                     if (!support.getType().isSolid() || support.isLiquid()) {
                        backup.add(new JailService.SavedBlock(support.getLocation(), support.getBlockData().clone()));
                        support.setType(Material.DIRT, false);
                     }
                  }

                  Block b = world.getBlockAt(x, rimY, z);
                  int barrierY = b.getType().isSolid() && !b.isPassable() && !Tag.LEAVES.isTagged(b.getType()) ? rimY + 1 : rimY;
                  Block barrier = world.getBlockAt(x, barrierY, z);
                  backup.add(new JailService.SavedBlock(barrier.getLocation(), barrier.getBlockData().clone()));
                  if (dx == 2 && dz == 0) {
                     barrier.setType(Material.OAK_FENCE_GATE, true);
                     if (barrier.getBlockData() instanceof Gate gate) {
                        gate.setFacing(BlockFace.EAST);
                        gate.setOpen(false);
                        barrier.setBlockData(gate, true);
                     }
                  } else {
                     barrier.setType(Material.OAK_FENCE, true);
                  }

                  Block aboveRim = world.getBlockAt(x, rimY + 1, z);
                  if (!aboveRim.getType().isAir() && aboveRim.isPassable() && !aboveRim.isLiquid()) {
                     backup.add(new JailService.SavedBlock(aboveRim.getLocation(), aboveRim.getBlockData().clone()));
                     aboveRim.setType(Material.AIR, false);
                  }
               }
            }
         }
      }

      Location cell = new Location(world, px + 0.5, pitFloorY, pz + 0.5);
      this.registerPit(cell, backup);
      return cell;
   }

   private static String pitKey(Location cell) {
      return cell.getWorld().getUID() + ":" + cell.getBlockX() + ":" + cell.getBlockY() + ":" + cell.getBlockZ();
   }

   private void registerPit(Location cell, List<JailService.SavedBlock> backup) {
      if (cell != null && cell.getWorld() != null && backup != null && !backup.isEmpty()) {
         String key = pitKey(cell);
         this.pitRegistry.put(key, new ArrayList<>(backup));
         if (this.store != null) {
            this.store.saveRuntimeState("jail_pits", Map.of(key, this.encodePit(backup)));
         }
      }
   }

   private void unregisterPit(Location cell) {
      if (cell != null && cell.getWorld() != null) {
         String key = pitKey(cell);
         if (this.pitRegistry.remove(key) != null && this.store != null) {
            this.store.deleteRuntimeState("jail_pits", List.of(key));
         }
      }
   }

   private Location findClearPitSite(World world, Polity polity) {
      int cx = (polity.centerChunkX() << 4) + 8;
      int cz = (polity.centerChunkZ() << 4) + 8;
      int[] radii = new int[]{7, 10, 14, 18};

      for (int r : radii) {
         for (int dx = -r; dx <= r; dx += 4) {
            for (int dz = -r; dz <= r; dz += 4) {
               if (Math.abs(dx) == r || Math.abs(dz) == r) {
                  int x = cx + dx;
                  int z = cz + dz;
                  if (world.isChunkLoaded(x >> 4, z >> 4)
                     && !this.overlapsActiveJail(world, x, z, 5)
                     && !this.overlapsFootprint(polity.id(), x - 2, z - 2, x + 2, z + 2)) {
                     int gy = ConstructionService.naturalGroundY(world, x, z);
                     if (isPitAreaClear(world, x, gy, z)) {
                        return new Location(world, x, gy, z);
                     }
                  }
               }
            }
         }
      }

      for (int slot = 1; slot <= 8; slot++) {
         double angle = slot * (Math.PI / 4);
         int x = cx + (int)Math.round(Math.cos(angle) * 10.0);
         int z = cz + (int)Math.round(Math.sin(angle) * 10.0);
         if (world.isChunkLoaded(x >> 4, z >> 4)
            && !this.overlapsActiveJail(world, x, z, 5)
            && !this.overlapsFootprint(polity.id(), x - 2, z - 2, x + 2, z + 2)) {
            int gy = ConstructionService.naturalGroundY(world, x, z);
            if (isPitAreaClear(world, x, gy, z)) {
               return new Location(world, x, gy, z);
            }
         }
      }

      return null;
   }

   private boolean overlapsActiveJail(World world, int x, int z, int pad) {
      for (JailService.JailRecord rec : this.jailed.values()) {
         if (rec.cell != null && world.equals(rec.cell.getWorld()) && Math.abs(rec.cell.getBlockX() - x) <= pad && Math.abs(rec.cell.getBlockZ() - z) <= pad) {
            return true;
         }
      }

      for (JailService.NpcJailRecord rec : this.npcJailed.values()) {
         if (rec.cell != null && world.equals(rec.cell.getWorld()) && Math.abs(rec.cell.getBlockX() - x) <= pad && Math.abs(rec.cell.getBlockZ() - z) <= pad) {
            return true;
         }
      }

      return false;
   }

   private boolean overlapsFootprint(long polityId, int minX, int minZ, int maxX, int maxZ) {
      for (BuildFootprint fp : this.construction.footprintsOf(polityId)) {
         if (fp.overlaps(minX, minZ, maxX, maxZ, 1)) {
            return true;
         }
      }

      return false;
   }

   private static boolean isPitAreaClear(World world, int cx, int gy, int cz) {
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            int x = cx + dx;
            int z = cz + dz;
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
               return false;
            }

            if (Math.abs(ConstructionService.naturalGroundY(world, x, z) - gy) > 2) {
               return false;
            }

            for (int dy = -1; dy <= 3; dy++) {
               Material m = world.getBlockAt(x, gy + dy, z).getType();
               if (m == Material.WATER
                  || m == Material.LAVA
                  || m == Material.CHEST
                  || m == Material.BARREL
                  || m == Material.TRAPPED_CHEST
                  || m == Material.BELL
                  || m == Material.LECTERN
                  || m == Material.OBSIDIAN
                  || Tag.BEDS.isTagged(m)
                  || Tag.DOORS.isTagged(m)
                  || Tag.ALL_SIGNS.isTagged(m)
                  || Tag.PLANKS.isTagged(m)
                  || m == Material.DIRT_PATH
                  || Tag.FENCES.isTagged(m)
                  || Tag.WALLS.isTagged(m)
                  || m == Material.LANTERN
                  || m == Material.SOUL_LANTERN) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   private void schedulePitRestore(List<JailService.SavedBlock> backup, Location center, long delayMs) {
      if (backup != null && !backup.isEmpty()) {
         this.pendingPitRestores
            .add(
               new JailService.PendingPitRestore(
                  new ArrayList<>(backup), center != null ? center.clone() : null, System.currentTimeMillis() + Math.max(0L, delayMs)
               )
            );
      }
   }

   private List<JailService.SavedBlock> placePitExitLadder(Location cell, List<JailService.SavedBlock> existingBackup) {
      if (existingBackup != null && !existingBackup.isEmpty() && cell != null && cell.getWorld() != null) {
         World w = cell.getWorld();
         int x = cell.getBlockX() + 1;
         int z = cell.getBlockZ();
         int floorY = cell.getBlockY();
         List<JailService.SavedBlock> merged = new ArrayList<>(existingBackup);

         for (int dy = 0; dy <= 3; dy++) {
            int y = floorY + dy;
            if (w.isChunkLoaded(x >> 4, z >> 4)) {
               Block b = w.getBlockAt(x, y, z);
               if (b.getType().isAir() || b.isPassable()) {
                  Block backing = w.getBlockAt(x + 1, y, z);
                  if (backing.getType().isSolid()) {
                     merged.add(new JailService.SavedBlock(b.getLocation(), b.getBlockData().clone()));
                     b.setType(Material.LADDER, false);
                     if (b.getBlockData() instanceof Ladder ladder) {
                        ladder.setFacing(BlockFace.WEST);
                        b.setBlockData(ladder, false);
                     }
                  }
               }
            }
         }

         return merged;
      } else {
         return existingBackup;
      }
   }

   private void tickPendingPitRestores(long now) {
      if (!this.pendingPitRestores.isEmpty()) {
         this.pendingPitRestores.removeIf(pending -> {
            if (now < pending.readyAt) {
               return false;
            }

            int minX = Integer.MAX_VALUE;
            int minY = Integer.MAX_VALUE;
            int minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int maxY = Integer.MIN_VALUE;
            int maxZ = Integer.MIN_VALUE;
            World w = null;

            for (JailService.SavedBlock sb : pending.backup) {
               if (sb.location.getWorld() != null) {
                  w = sb.location.getWorld();
                  int x = sb.location.getBlockX();
                  int y = sb.location.getBlockY();
                  int z = sb.location.getBlockZ();
                  if (x < minX) {
                     minX = x;
                  }

                  if (y < minY) {
                     minY = y;
                  }

                  if (z < minZ) {
                     minZ = z;
                  }

                  if (x > maxX) {
                     maxX = x;
                  }

                  if (y > maxY) {
                     maxY = y;
                  }

                  if (z > maxZ) {
                     maxZ = z;
                  }
               }
            }

            if (w == null) {
               return true;
            }

            if (!w.isChunkLoaded(minX + maxX >> 1 >> 4, minZ + maxZ >> 1 >> 4)) {
               return false;
            }

            double cx = (minX + maxX + 1) * 0.5;
            double cy = (minY + maxY + 1) * 0.5;
            double cz = (minZ + maxZ + 1) * 0.5;
            double rx = Math.max(2.0, (maxX - minX) * 0.5 + 1.5);
            double ry = Math.max(2.0, (maxY - minY) * 0.5 + 1.5);
            double rz = Math.max(2.0, (maxZ - minZ) * 0.5 + 1.5);

            this.evictNonPrisonersFromPit(w, pending.backup);
            boolean occupied = false;

            for (Entity e : w.getNearbyEntities(new Location(w, cx, cy, cz), rx, ry, rz)) {
               if (e instanceof LivingEntity le && !le.isDead()) {
                  ejectFromPit(le, maxX, minZ, maxZ);
                  occupied = true;
               }
            }

            if (occupied) {
               return false;
            }

            restorePit(pending.backup);
            this.unregisterPit(pending.center);
            return true;
         });
      }
   }

   private static void ejectFromPit(LivingEntity le, int maxX, int minZ, int maxZ) {
      double targetX = maxX + 2.0;
      double targetZ = (minZ + maxZ + 1) * 0.5;
      double dx = targetX - le.getLocation().getX();
      double dz = targetZ - le.getLocation().getZ();
      double len = Math.sqrt(dx * dx + dz * dz);
      if (len > 1.0E-3) {
         dx /= len;
         dz /= len;
      }

      Vector velocity = le.getVelocity();
      if (le.isOnGround() || velocity.getY() < 0.2) {
         le.setVelocity(new Vector(dx * 0.18, 0.56, dz * 0.18));
         le.setFallDistance(0.0F);
      }
   }

   private static void restorePit(List<JailService.SavedBlock> backup) {
      if (backup != null && !backup.isEmpty()) {
         for (JailService.SavedBlock sb : backup) {
            World w = sb.location.getWorld();
            if (w != null && w.isChunkLoaded(sb.location.getBlockX() >> 4, sb.location.getBlockZ() >> 4)) {
               sb.location.getBlock().setBlockData(sb.data, false);
            }
         }
      }
   }

   private String encodePit(List<JailService.SavedBlock> backup) {
      if (backup != null && !backup.isEmpty()) {
         StringBuilder sb = new StringBuilder();

         for (int i = 0; i < backup.size(); i++) {
            JailService.SavedBlock sbBlock = backup.get(i);
            World w = sbBlock.location.getWorld();
            if (w != null) {
               if (sb.length() > 0) {
                  sb.append('\n');
               }

               sb.append(w.getUID())
                  .append('|')
                  .append(sbBlock.location.getBlockX())
                  .append('|')
                  .append(sbBlock.location.getBlockY())
                  .append('|')
                  .append(sbBlock.location.getBlockZ())
                  .append('|')
                  .append(sbBlock.data.getAsString());
            }
         }

         return sb.toString();
      } else {
         return "";
      }
   }

   private String encodeNpcPit(List<JailService.SavedBlock> backup, List<JailService.SavedBlock> doorway) {
      String pit = this.encodePit(backup);
      String door = this.encodeDoorway(doorway);
      if (pit.isEmpty()) {
         return door;
      }

      return door.isEmpty() ? pit : pit + "\n" + door;
   }

   private String encodeDoorway(List<JailService.SavedBlock> doorway) {
      if (doorway == null || doorway.isEmpty()) {
         return "";
      }

      StringBuilder sb = new StringBuilder();

      for (JailService.SavedBlock sbBlock : doorway) {
         World w = sbBlock.location.getWorld();
         if (w != null) {
            if (sb.length() > 0) {
               sb.append('\n');
            }

            sb.append("E:")
               .append(w.getUID())
               .append('|')
               .append(sbBlock.location.getBlockX())
               .append('|')
               .append(sbBlock.location.getBlockY())
               .append('|')
               .append(sbBlock.location.getBlockZ())
               .append('|')
               .append(sbBlock.data.getAsString());
         }
      }

      return sb.toString();
   }

   private List<JailService.SavedBlock> decodeDoorway(String encoded) {
      List<JailService.SavedBlock> list = new ArrayList<>();
      if (encoded != null && !encoded.isBlank()) {
         for (String line : encoded.split("\n")) {
            if (line.startsWith("E:")) {
               this.decodeBlocks(list, line.substring(2));
            }
         }
      }

      return list;
   }

   private List<JailService.SavedBlock> decodePit(String encoded) {
      List<JailService.SavedBlock> list = new ArrayList<>();
      if (encoded != null && !encoded.isBlank()) {
         for (String line : encoded.split("\n")) {
            if (!line.startsWith("E:")) {
               this.decodeBlocks(list, line);
            }
         }
      }

      return list;
   }

   private void decodeBlocks(List<JailService.SavedBlock> list, String line) {
      String[] parts = line.split("\\|", 5);
      if (parts.length >= 5) {
         try {
            World w = this.plugin.getServer().getWorld(UUID.fromString(parts[0]));
            if (w != null) {
               int x = Integer.parseInt(parts[1]);
               int y = Integer.parseInt(parts[2]);
               int z = Integer.parseInt(parts[3]);
               BlockData data = this.plugin.getServer().createBlockData(parts[4]);
               list.add(new JailService.SavedBlock(new Location(w, x, y, z), data));
            }
         } catch (IllegalArgumentException var13) {
         }
      }
   }

   private record JailRecord(long polityId, Location cell, long expiresAt, String charges, List<JailService.SavedBlock> pitBackup) {
   }

   public record LaborDuty(long polityId, UUID prisonerId, Location site, boolean arrived, boolean fleeing) {
   }

   private record LaborRecord(
      long polityId,
      Location site,
      boolean isLogs,
      int quota,
      int progress,
      long travelDeadline,
      long expiresAt,
      boolean arrived,
      String charges,
      UUID assignedGuardId,
      boolean fleeing,
      long lastGuardSightAt
   ) {
   }

   private record LaborSite(Location loc, boolean isLogs) {
   }

   private record NpcJailRecord(
      long polityId,
      Location cell,
      long expiresAt,
      OffenseType offense,
      List<JailService.SavedBlock> pitBackup,
      boolean seated,
      List<JailService.SavedBlock> entryDoorway
   ) {
   }

   private record PendingPitRestore(List<JailService.SavedBlock> backup, Location center, long readyAt) {
   }

   private record SavedBlock(Location location, BlockData data) {
   }
}
