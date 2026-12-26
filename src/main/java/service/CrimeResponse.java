package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.OffenseType;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.WantedEntry;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Iterator;
import java.util.HashSet;
import java.util.Map;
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
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public final class CrimeResponse {
   private final JavaPlugin plugin;
   private final PolityRegistry registry;
   private final WantedLedger wanted;
   private final RoleService roles;
   private SignBoardService signBoard;
   private JailService jail;
   private PoliticsService politics;
   private PolityStore store;
   private StandingLedger standing;
   private SettlementLedger settlements;
   private ConstructionService construction;
   private final Map<Long, Long> lastAlarmAt = new HashMap<>();
   private final Map<Long, Long> lastEscapedAlertAt = new HashMap<>();
   private final Map<Long, Long> recentCrimePressure = new HashMap<>();
   private final Map<UUID, Long> lastMoveOrderAt = new HashMap<>();
   private final Map<String, Long> lastCurfewAt = new HashMap<>();
   private final Map<String, Long> lastTitleAt = new HashMap<>();
   private final Map<String, String> lastTitleMode = new HashMap<>();
   private final Map<String, Integer> lastHornHeatTier = new HashMap<>();
   private final Set<String> firstAlertShown = new HashSet<>();
   private final Map<String, Long> lastHintAt = new HashMap<>();
   private final Map<UUID, CrimeResponse.NpcWanted> wantedVillagers = new HashMap<>();
   private final Map<String, Long> suspectPursuitStartedAt = new HashMap<>();
   private final Set<String> suspectResisted = new HashSet<>();
   private static final String GATE_STATE_NAMESPACE = "alarm_gates";
   private final Map<String, CrimeResponse.LockedGate> lockedGates = new HashMap<>();
   private boolean gatesRestored;
   private int fugitiveSweepTicker;

   public CrimeResponse(JavaPlugin plugin, PolityRegistry registry, WantedLedger wanted, RoleService roles) {
      this.plugin = plugin;
      this.registry = registry;
      this.wanted = wanted;
      this.roles = roles;
   }

   public void setSignBoard(SignBoardService signBoard) {
      this.signBoard = signBoard;
   }

   public void setJail(JailService jail) {
      this.jail = jail;
   }

   public void setPolitics(PoliticsService politics) {
      this.politics = politics;
   }

   public void setStore(PolityStore store) {
      this.store = store;
   }

   public void setStanding(StandingLedger standing) {
      this.standing = standing;
   }

   public void setSettlements(SettlementLedger settlements) {
      this.settlements = settlements;
   }

   public void setConstruction(ConstructionService construction) {
      this.construction = construction;
   }

   public CrimeResponse.ReparationPlan reparationsFor(Polity polity, UUID playerId) {
      if (!this.plugin.getConfig().getBoolean("crime.reparations-enabled", true)) {
         return null;
      }

      if (this.jail == null || !this.jail.isEscapedConvict(polity.id(), playerId) && !this.jail.isJailed(playerId) && !this.jail.isInLabor(playerId)) {
         if (this.standing != null && this.standing.crime(polity, playerId) >= 2) {
            return null;
         }

         CrimeResponse.ReparationPlan base = baseReparations(this.wanted.chargesOf(polity.id(), playerId));
         if (base == null) {
            return null;
         }

         double govMult = this.settlements != null ? this.settlements.get(polity).government().reparationMultiplier() : 1.0;
         double courtMult = this.construction != null && this.construction.countCompleted(polity.id(), "courthouse") > 0 ? 0.8 : 1.0;
         int amt = Math.max(1, (int)Math.round(base.amount() * govMult * courtMult));
         return new CrimeResponse.ReparationPlan(base.material(), amt);
      } else {
         return null;
      }
   }

   public static CrimeResponse.ReparationPlan baseReparations(Map<OffenseType, Integer> charges) {
      if (charges == null || charges.isEmpty()) {
         return null;
      }

      OffenseType heaviest = null;
      int totalHeat = 0;

      for (Entry<OffenseType, Integer> e : charges.entrySet()) {
         OffenseType ot = e.getKey();
         if (!ot.isReparable()) {
            return null;
         }

         totalHeat += ot.heat() * e.getValue();
         if (heaviest == null || ot.heat() > heaviest.heat()) {
            heaviest = ot;
         }
      }

      if (heaviest == null) {
         return null;
      }

      Material mat;
      int amt;
      switch (heaviest) {
         case CROP_TRAMPLING:
         case LIVESTOCK_HARM:
            mat = Material.BREAD;
            amt = Math.min(24, 4 + totalHeat * 2);
            break;
         case PETTY_THEFT:
         case LOITERING:
         case NOISE_DISTURBANCE:
         case CURFEW_BREAK:
         case TRESPASS:
            mat = Material.BREAD;
            amt = Math.min(24, 4 + totalHeat * 2);
            break;
         case VANDALISM:
         case ILLEGAL_BUILDING:
            mat = Material.COBBLESTONE;
            amt = Math.min(48, 12 + totalHeat * 4);
            break;
         case BANNER_THEFT:
         case ARSON:
            mat = Material.OAK_LOG;
            amt = Math.min(36, 8 + totalHeat * 4);
            break;
         case ASSAULT:
            mat = Material.IRON_INGOT;
            amt = Math.min(16, 2 + totalHeat * 2);
            break;
         case ROBBERY:
         case BURGLARY:
         case CARAVAN_THEFT:
         case ASSAULT_LEADER:
            mat = Material.EMERALD;
            amt = Math.min(16, 2 + totalHeat);
            break;
         default:
            mat = Material.BREAD;
            amt = 6;
      }

      return new CrimeResponse.ReparationPlan(mat, amt);
   }

   public void clearOnReparationsPaid(Polity polity, UUID playerId) {
      this.wanted.clear(polity.id(), playerId);
      this.clearSuspectState(polity.id(), playerId);
      if (this.signBoard != null) {
         this.signBoard.refreshPolity(polity);
      }
   }

   public void clearSuspectState(long polityId, UUID playerId) {
      String key = polityId + ":" + playerId;
      this.suspectPursuitStartedAt.remove(key);
      this.suspectResisted.remove(key);
      this.lastTitleAt.remove(key);
      this.lastTitleMode.remove(key);
      this.lastHornHeatTier.remove(key);
      this.firstAlertShown.remove(key);
      this.lastHintAt.entrySet().removeIf(e -> e.getKey().startsWith(key + ":"));
   }

   public int drainCrimePressure(long polityId) {
      Long value = this.recentCrimePressure.remove(polityId);
      return value == null ? 0 : value.intValue();
   }

   public boolean isWantedVillager(UUID villagerId) {
      CrimeResponse.NpcWanted w = this.wantedVillagers.get(villagerId);
      return w != null && System.currentTimeMillis() < w.expiresAt;
   }

   public OffenseType wantedVillagerOffense(UUID villagerId) {
      CrimeResponse.NpcWanted w = this.wantedVillagers.get(villagerId);
      return w == null ? OffenseType.ASSAULT : w.offense;
   }

   public boolean shouldArrest(long polityId, UUID playerId) {
      return decideArrest(
         this.jail != null && this.plugin.getConfig().getBoolean("crime.jail-enabled", true),
         this.jail != null && this.jail.isEscapedConvict(polityId, playerId),
         this.wanted.hasLethalOffense(polityId, playerId),
         this.wanted.chargesOf(polityId, playerId).containsKey(OffenseType.INVOLUNTARY_MANSLAUGHTER),
         this.wanted.totalHeat(polityId, playerId),
         this.plugin.getConfig().getInt("crime.jail-lethal-heat-threshold", 5)
      );
   }

   public static boolean decideArrest(
      boolean jailEnabled, boolean escapedConvict, boolean lethalOffense, boolean involuntaryManslaughter, int totalHeat, int lethalHeatThreshold
   ) {
      if (!jailEnabled || escapedConvict || lethalOffense) {
         return false;
      }

      if (involuntaryManslaughter) {
         return true;
      }

      return totalHeat < Math.max(1, lethalHeatThreshold);
   }

   public boolean shouldHorseGuardKill(long polityId, UUID playerId) {
      if (this.jail != null && this.jail.isEscapedConvict(polityId, playerId)) {
         return true;
      }

      if (!this.shouldArrest(polityId, playerId)) {
         return true;
      }

      String key = polityId + ":" + playerId;
      if (this.suspectResisted.contains(key)) {
         return true;
      }

      Long started = this.suspectPursuitStartedAt.get(key);
      long resistMs = Math.max(6L, this.plugin.getConfig().getLong("crime.horse-guard-resist-seconds", 18L)) * 1000L;
      return started != null && System.currentTimeMillis() - started >= resistMs;
   }

   public void markSuspectResisted(long polityId, UUID playerId) {
      this.suspectResisted.add(polityId + ":" + playerId);
   }

   public void trackPursuitStart(long polityId, UUID playerId) {
      this.suspectPursuitStartedAt.putIfAbsent(polityId + ":" + playerId, System.currentTimeMillis());
   }

   public void reportVillagerCrime(Polity polity, Villager criminal, OffenseType offense, Location where) {
      this.reportVillagerCrime(polity, criminal, offense, where, null);
   }

   public void reportVillagerCrime(Polity polity, Villager criminal, OffenseType offense, Location where, String motive) {
      if (!this.roles.hasRole(criminal, RoleType.MILITIA, polity.id()) && !this.roles.hasRole(criminal, RoleType.HORSE_GUARD, polity.id())) {
         long now = System.currentTimeMillis();
         this.wantedVillagers.put(criminal.getUniqueId(), new CrimeResponse.NpcWanted(polity.id(), offense, now + 60000L));
         this.recentCrimePressure.merge(polity.id(), (long)offense.heat(), Long::sum);
         if (this.store != null) {
            String cname = criminal.getCustomName() != null ? criminal.getCustomName() : "Villager";
            String detail = cname + " committed " + offense.label() + (motive != null && !motive.isBlank() ? " [" + motive + "]" : "");
            this.store.logEvent(polity.id(), "NPC_CRIME", detail);
         }

         World w = where.getWorld();
         if (w != null) {
            w.playSound(where, Sound.BLOCK_BELL_USE, 0.9F, 0.95F);
            w.spawnParticle(Particle.ANGRY_VILLAGER, criminal.getEyeLocation().add(0.0, 0.3, 0.0), 4, 0.25, 0.25, 0.25, 0.0);
         }
      }
   }

   public void offense(Polity polity, Player player, Location where, OffenseType offense) {
      long now = System.currentTimeMillis();
      this.wanted.recordOffense(polity.id(), player.getUniqueId(), offense, now, this.wantedMillis());
      this.recentCrimePressure.merge(polity.id(), (long)offense.heat(), Long::sum);
      this.showCompactWanted(player, polity, true);
      CrimeResponse.ReparationPlan rep = this.reparationsFor(polity, player.getUniqueId());
      String keyBase = polity.id() + ":" + player.getUniqueId();
      boolean immediateJail = offense.requiresImmediateJail() || this.jail != null && this.jail.isEscapedConvict(polity.id(), player.getUniqueId());
      boolean repeatLaborApplies = !immediateJail
         && this.plugin.getConfig().getBoolean("crime.labor-enabled", true)
         && this.standing != null
         && this.standing.crime(polity, player.getUniqueId()) >= 2;
      if (rep != null) {
         String hKey = keyBase + ":rep";
         if (now - this.lastHintAt.getOrDefault(hKey, 0L) >= 25000L) {
            this.lastHintAt.put(hKey, now);
            player.sendMessage(
               Component.text(
                  "["
                     + polity.name()
                     + "] First offense! Bring "
                     + rep.amount()
                     + "x "
                     + formatMaterial(rep.material())
                     + " and run /polity repay to settle it.",
                  NamedTextColor.YELLOW
               )
            );
         }
      } else if (offense == OffenseType.INVOLUNTARY_MANSLAUGHTER) {
         String hKey = keyBase + ":jail";
         if (now - this.lastHintAt.getOrDefault(hKey, 0L) >= 25000L) {
            this.lastHintAt.put(hKey, now);
            player.sendMessage(
               Component.text("[" + polity.name() + "] Involuntary Manslaughter: guards are arresting you to jail.", NamedTextColor.RED)
            );
         }
      } else if (repeatLaborApplies) {
         String hKey = keyBase + ":labor";
         if (now - this.lastHintAt.getOrDefault(hKey, 0L) >= 25000L) {
            this.lastHintAt.put(hKey, now);
            player.sendMessage(
               Component.text("[" + polity.name() + "] Repeat offense: forced outside forest/mine labor applies on arrest.", NamedTextColor.GOLD)
            );
         }
      }

      if (this.signBoard != null) {
         this.signBoard.refreshPolity(polity);
      }

      World world = where.getWorld();
      if (world != null) {
         boolean chronicleTheft = offense == OffenseType.CHRONICLE_THEFT;
         boolean lethal = chronicleTheft || !this.shouldArrest(polity.id(), player.getUniqueId());
         int totalHeat = this.wanted.totalHeat(polity.id(), player.getUniqueId());
         int hornTier = !chronicleTheft && offense != OffenseType.REGICIDE && !lethal ? (totalHeat >= 10 ? 2 : (totalHeat >= 6 ? 1 : 0)) : 3;
         int prevHornTier = this.lastHornHeatTier.getOrDefault(keyBase, 0);
         boolean escalateHorn = hornTier > prevHornTier;
         if (escalateHorn) {
            this.lastHornHeatTier.put(keyBase, hornTier);
         }

         long lastAlarm = this.lastAlarmAt.getOrDefault(polity.id(), 0L);
         if (chronicleTheft || escalateHorn || now - lastAlarm >= 5000L) {
            this.lastAlarmAt.put(polity.id(), now);
            world.playSound(where, Sound.BLOCK_BELL_USE, chronicleTheft ? 2.0F : 0.9F, chronicleTheft ? 0.55F : 0.85F);
            if (escalateHorn && hornTier >= 1) {
               world.playSound(
                  where,
                  Sound.ITEM_GOAT_HORN_SOUND_0,
                  hornTier >= 3 ? 1.5F : (hornTier == 2 ? 1.1F : 0.8F),
                  hornTier >= 3 ? 0.6F : (hornTier == 2 ? 0.78F : 0.92F)
               );
            }

            if (this.plugin.getConfig().getBoolean("crime.lock-gates-on-alarm", true)) {
               this.closeNearbyGates(world, polity, chronicleTheft ? 48 : 36);
            }
         }

         double radius = chronicleTheft ? 96.0 : this.responseRadius();
         double chaseSpeed = chronicleTheft ? Math.min(0.75, this.militiaChaseSpeed() + 0.06) : this.militiaChaseSpeed();
         Location center = centerOf(polity, world);
         if (chronicleTheft) {
            String alert = "[PolityCraft][ALARM] " + player.getName() + " took the Chronicle of " + polity.name() + "; all guards alerted";

            for (Player p : world.getPlayers()) {
               if (this.registry.at(p.getLocation()).filter(x -> x.id() == polity.id()).isPresent()
                  || this.registry.near(p.getLocation(), 28).filter(x -> x.id() == polity.id()).isPresent()) {
                  p.sendMessage(Component.text(alert, NamedTextColor.DARK_RED));
               }
            }
         }

         for (Entity entity : world.getNearbyEntities(where, radius, Math.max(20.0, radius / 2.0), radius)) {
            if (entity instanceof IronGolem golem && this.isVillageDefender(golem, polity)) {
               if (lethal) {
                  golem.setTarget(player);
               } else {
                  golem.getPathfinder().moveTo(player.getLocation(), 0.78);
               }
            } else if (entity instanceof Villager villager) {
               if (this.roles.hasRole(villager, RoleType.HORSE_GUARD, polity.id())) {
                  Mob mover = (Mob)(villager.getVehicle() instanceof Mob vm ? vm : villager);
                  mover.getPathfinder().moveTo(player.getLocation(), villager.getVehicle() instanceof Mob ? 1.32 : chaseSpeed);
                  this.lastMoveOrderAt.put(mover.getUniqueId(), now);
               } else if (this.roles.hasRole(villager, RoleType.MILITIA, polity.id())) {
                  villager.getPathfinder().moveTo(player.getLocation(), chaseSpeed);
                  this.lastMoveOrderAt.put(villager.getUniqueId(), now);
               } else if (chronicleTheft && where.distanceSquared(villager.getLocation()) <= 256.0) {
                  gazeAt(villager, player);
                  villager.getPathfinder().moveTo(center, 0.56);
               } else if (where.distanceSquared(villager.getLocation()) <= 64.0) {
                  gazeAt(villager, player);
               }
            }
         }
      }
   }

   public void continuing(Polity polity, Player player, Location where, OffenseType offense) {
      this.wanted.recordOffense(polity.id(), player.getUniqueId(), offense, System.currentTimeMillis(), this.wantedMillis());
      this.showCompactWanted(player, polity, false);
      if (this.signBoard != null) {
         this.signBoard.refreshPolity(polity);
      }

      double radius = this.responseRadius();
      double chaseSpeed = this.militiaChaseSpeed();
      boolean lethal = !this.shouldArrest(polity.id(), player.getUniqueId());
      World world = where.getWorld();
      if (world != null) {
         long now = System.currentTimeMillis();

         for (Entity entity : world.getNearbyEntities(where, radius, Math.max(16.0, radius / 2.0), radius)) {
            if (entity instanceof IronGolem golem && this.isVillageDefender(golem, polity)) {
               if (lethal) {
                  golem.setTarget(player);
               } else {
                  golem.getPathfinder().moveTo(player.getLocation(), 0.78);
               }
            } else if (entity instanceof Villager villager) {
               if (this.roles.hasRole(villager, RoleType.HORSE_GUARD, polity.id())) {
                  Mob mover = (Mob)(villager.getVehicle() instanceof Mob vm ? vm : villager);
                  if (!mover.getPathfinder().hasPath() || now - this.lastMoveOrderAt.getOrDefault(mover.getUniqueId(), 0L) >= 750L) {
                     this.lastMoveOrderAt.put(mover.getUniqueId(), now);
                     mover.getPathfinder().moveTo(player.getLocation(), villager.getVehicle() instanceof Mob ? 1.32 : chaseSpeed);
                  }
               } else if (this.roles.hasRole(villager, RoleType.MILITIA, polity.id())
                  && (!villager.getPathfinder().hasPath() || now - this.lastMoveOrderAt.getOrDefault(villager.getUniqueId(), 0L) >= 750L)) {
                  this.lastMoveOrderAt.put(villager.getUniqueId(), now);
                  villager.getPathfinder().moveTo(player.getLocation(), chaseSpeed);
               }
            }
         }
      }
   }

   private void showCompactWanted(Player player, Polity polity, boolean allowTitle) {
      long now = System.currentTimeMillis();
      String charges = this.wanted.compactSummary(polity.id(), player.getUniqueId());
      long secs = this.wanted.remainingMillis(polity.id(), player.getUniqueId(), now) / 1000L;
      boolean arrest = this.shouldArrest(polity.id(), player.getUniqueId());
      String mode = arrest ? "Arrest" : "Lethal";
      String key = polity.id() + ":" + player.getUniqueId();
      boolean firstTime = !this.firstAlertShown.contains(key);
      boolean escalatedToLethal = !arrest && !"Lethal".equals(this.lastTitleMode.get(key));
      if (allowTitle && (firstTime || escalatedToLethal)) {
         this.firstAlertShown.add(key);
         this.lastTitleAt.put(key, now);
         this.lastTitleMode.put(key, mode);
         player.showTitle(
            Title.title(
               Component.text(
                  escalatedToLethal ? "LETHAL · " + polity.name() : "Wanted · " + polity.name(),
                  escalatedToLethal ? NamedTextColor.DARK_RED : NamedTextColor.RED
               ),
               Component.text(charges + " · " + mode, arrest ? NamedTextColor.GOLD : NamedTextColor.DARK_RED),
               Times.times(Duration.ofMillis(80L), Duration.ofSeconds(2L), Duration.ofMillis(350L))
            )
         );
      }

      player.sendActionBar(
         Component.text("WANTED " + polity.name() + " | " + secs + "s | " + charges + " (" + mode + ")", arrest ? NamedTextColor.GOLD : NamedTextColor.RED)
      );
   }

   public void tick() {
      long now = System.currentTimeMillis();
      this.restoreLockedGates();
      this.reopenLockedGates(now);
      if ((this.fugitiveSweepTicker++ & 31) == 0) {
         this.sweepFugitives(now);
      }

      for (WantedEntry cleared : this.wanted.clearExpired(now)) {
         String clearedKey = cleared.polityId() + ":" + cleared.playerId();
         this.suspectPursuitStartedAt.remove(clearedKey);
         this.suspectResisted.remove(clearedKey);
         this.firstAlertShown.remove(clearedKey);
         this.lastHornHeatTier.remove(clearedKey);
         this.lastTitleMode.remove(clearedKey);
         this.lastTitleAt.remove(clearedKey);
         this.announceCleared(cleared);
         if (this.signBoard != null) {
            this.registry.byId(cleared.polityId()).ifPresent(this.signBoard::refreshPolity);
         }
      }

      for (Entry<UUID, CrimeResponse.NpcWanted> e : new HashMap<>(this.wantedVillagers).entrySet()) {
         UUID vid = e.getKey();
         CrimeResponse.NpcWanted nw = e.getValue();
         if (now >= nw.expiresAt) {
            this.wantedVillagers.remove(vid);
         } else {
            Entity ent = this.plugin.getServer().getEntity(vid);
            Polity polity = this.registry.byId(nw.polityId).orElse(null);
            if (ent instanceof Villager criminal && !criminal.isDead() && polity != null) {
               if (this.jail != null && this.jail.isVillagerJailed(vid)) {
                  this.wantedVillagers.remove(vid);
               } else {
                  World w = criminal.getWorld();

                  for (Entity near : w.getNearbyEntities(criminal.getLocation(), 38.0, 12.0, 38.0)) {
                     if (near instanceof Villager guard
                        && !guard.equals(criminal)
                        && (this.roles.hasRole(guard, RoleType.MILITIA, polity.id()) || this.roles.hasRole(guard, RoleType.HORSE_GUARD, polity.id()))) {
                        boolean mounted = this.roles.hasRole(guard, RoleType.HORSE_GUARD, polity.id());
                        double dSq = guard.getLocation().distanceSquared(criminal.getLocation());
                        if (dSq <= (mounted ? 12.25 : 9.0) && this.jail != null) {
                           this.wantedVillagers.remove(vid);
                           this.jail.arrestVillager(polity, criminal, nw.offense);
                           break;
                        }

                        Mob mover = (Mob)(guard.getVehicle() instanceof Mob m ? m : guard);
                        long lastOrder = this.lastMoveOrderAt.getOrDefault(mover.getUniqueId(), 0L);
                        long minGap = mover.getPathfinder().hasPath() ? 4000L : 750L;
                        if (now - lastOrder >= minGap) {
                           this.lastMoveOrderAt.put(mover.getUniqueId(), now);
                           mover.getPathfinder().moveTo(criminal.getLocation(), mounted ? 1.25 : this.militiaChaseSpeed());
                        }
                     }
                  }
               }
            } else {
               this.wantedVillagers.remove(vid);
            }
         }
      }

      if (this.politics != null) {
         for (Polity polity : this.registry.all()) {
            if (this.politics.isRioting(polity.id())) {
               World w = this.plugin.getServer().getWorld(polity.worldId());
               if (w != null) {
                  Location center = centerOf(polity, w);
                  long secs = this.politics.remainingRiotSeconds(polity.id());

                  for (Player p : w.getPlayers()) {
                     if (p.getLocation().distanceSquared(center) <= 4096.0) {
                        p.sendActionBar(Component.text("RIOT in " + polity.name() + " | " + secs + "s", NamedTextColor.DARK_RED));
                     }
                  }
               }
            }
         }
      }

      for (WantedEntry entry : this.wanted.active(now)) {
         Polity polity = this.registry.byId(entry.polityId()).orElse(null);
         if (polity == null) {
            this.wanted.clear(entry.polityId(), entry.playerId());
         } else {
            Player player = this.plugin.getServer().getPlayer(entry.playerId());
            if (player != null
               && !player.isDead()
               && player.getGameMode() != GameMode.CREATIVE
               && player.getGameMode() != GameMode.SPECTATOR
               && player.getWorld().getUID().equals(polity.worldId())
               && (this.jail == null || !this.jail.isJailed(player.getUniqueId()))) {
               long secs = this.wanted.remainingMillis(polity.id(), player.getUniqueId(), now) / 1000L;
               String charges = this.wanted.compactSummary(polity.id(), player.getUniqueId());
               boolean arrest = this.shouldArrest(polity.id(), player.getUniqueId());
               player.sendActionBar(
                  Component.text(
                     "WANTED " + polity.name() + " | " + secs + "s | " + charges + (arrest ? " (Arrest)" : " (Lethal)"),
                     arrest ? NamedTextColor.GOLD : NamedTextColor.RED
                  )
               );
               this.pursue(polity, player, now, arrest);
            }
         }
      }

      this.checkEscapedConvicts(now);
      this.checkCurfew(now);
      if (this.lastHintAt.size() > 256) {
         this.lastHintAt.entrySet().removeIf(e -> now - e.getValue() > 100000L);
      }
   }

   private void checkEscapedConvicts(long now) {
      if (this.jail != null) {
         for (Polity polity : this.registry.all()) {
            World w = this.plugin.getServer().getWorld(polity.worldId());
            if (w != null) {
               for (Player p : w.getPlayers()) {
                  if (!p.isDead()
                     && p.getGameMode() != GameMode.CREATIVE
                     && p.getGameMode() != GameMode.SPECTATOR
                     && !this.jail.isJailed(p.getUniqueId())
                     && !this.jail.isInLabor(p.getUniqueId())
                     && this.jail.isEscapedConvict(polity.id(), p.getUniqueId())) {
                     boolean insideOrNear = this.registry.at(p.getLocation()).filter(x -> x.id() == polity.id()).isPresent()
                        || this.registry.near(p.getLocation(), 16).filter(x -> x.id() == polity.id()).isPresent();
                     if (insideOrNear) {
                        long lastAlert = this.lastEscapedAlertAt.getOrDefault(polity.id(), 0L);
                        if (now - lastAlert >= 15000L) {
                           this.lastEscapedAlertAt.put(polity.id(), now);
                           this.markSuspectResisted(polity.id(), p.getUniqueId());
                           this.wanted.mark(polity.id(), p.getUniqueId(), now, this.wantedMillis());
                           w.playSound(p.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_0, 1.5F, 0.65F);
                           w.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1.6F, 0.6F);
                           p.showTitle(
                              Title.title(
                                 Component.text("ESCAPED CONVICT SPOTTED", NamedTextColor.DARK_RED),
                                 Component.text(polity.name() + " guards are pursuing you.", NamedTextColor.RED),
                                 Times.times(Duration.ofMillis(80L), Duration.ofSeconds(2L), Duration.ofMillis(350L))
                              )
                           );
                           if (this.store != null) {
                              this.store.logEvent(polity.id(), "ESCAPED_RETURNED", "[ESCAPED] " + p.getName() + " returned; pursuit");
                           }
                        }

                        this.pursue(polity, p, now, false);
                     }
                  }
               }
            }
         }
      }
   }

   private static String formatMaterial(Material mat) {
      String[] parts = mat.name().toLowerCase().split("_");
      StringBuilder sb = new StringBuilder();

      for (String part : parts) {
         if (!part.isEmpty()) {
            if (sb.length() > 0) {
               sb.append(' ');
            }

            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
         }
      }

      return sb.toString();
   }

   public static boolean isCurfewTick(long worldTime) {
      long tod = worldTime % 24000L;
      return tod >= 14000L && tod <= 22000L;
   }

   private void checkCurfew(long now) {
      if (this.plugin.getConfig().getBoolean("crime.curfew-enabled", true)) {
         for (Polity polity : this.registry.all()) {
            World w = this.plugin.getServer().getWorld(polity.worldId());
            if (w != null) {
               if (isCurfewTick(w.getTime())) {
                  Location center = centerOf(polity, w);

                  for (Player p : w.getPlayers()) {
                     if ((p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)
                        && (this.jail == null || !this.jail.isJailed(p.getUniqueId()))
                        && !(p.getLocation().distanceSquared(center) > 324.0)
                        && !this.wanted.isWanted(polity.id(), p.getUniqueId(), now)) {
                        String key = polity.id() + ":" + p.getUniqueId();
                        if (now - this.lastCurfewAt.getOrDefault(key, 0L) >= 90000L) {
                           boolean sawGuard = w.getNearbyEntities(p.getLocation(), 16.0, 8.0, 16.0)
                              .stream()
                              .anyMatch(
                                 e -> e instanceof IronGolem g && this.isVillageDefender(g, polity)
                                    || e instanceof Villager v && this.roles.hasRole(v, RoleType.MILITIA, polity.id())
                              );
                           if (sawGuard) {
                              this.lastCurfewAt.put(key, now);
                              this.offense(polity, p, p.getLocation(), OffenseType.CURFEW_BREAK);
                           }
                        }
                     }
                  }
               }
            }
         }

         if (this.lastCurfewAt.size() > 512) {
            this.lastCurfewAt.entrySet().removeIf(e -> now - e.getValue() > 180000L);
         }
      }
   }

   public void clearOnDeath(Player player) {
      if (this.jail != null) {
         this.jail.releaseOnDeath(player.getUniqueId());
      }

      String suffix = ":" + player.getUniqueId();
      this.lastTitleAt.keySet().removeIf(k -> k.endsWith(suffix));
      this.lastTitleMode.keySet().removeIf(k -> k.endsWith(suffix));
      this.lastHornHeatTier.keySet().removeIf(k -> k.endsWith(suffix));
      this.firstAlertShown.removeIf(k -> k.endsWith(suffix));
      this.lastHintAt.keySet().removeIf(k -> k.contains(suffix + ":"));

      for (WantedEntry cleared : this.wanted.clearPlayer(player.getUniqueId())) {
         this.suspectPursuitStartedAt.remove(cleared.polityId() + ":" + cleared.playerId());
         this.suspectResisted.remove(cleared.polityId() + ":" + cleared.playerId());
         this.announceCleared(cleared);
         if (this.signBoard != null) {
            this.registry.byId(cleared.polityId()).ifPresent(this.signBoard::refreshPolity);
         }
      }
   }

   public void announceCleared(WantedEntry entry) {
      Player player = this.plugin.getServer().getPlayer(entry.playerId());
      if (player != null) {
         String name = this.registry.byId(entry.polityId()).map(Polity::name).orElse("#" + entry.polityId());
         player.sendActionBar(Component.text("WANTED cleared: " + name, NamedTextColor.GRAY));
      }
   }

   private void pursue(Polity polity, Player player, long now, boolean arrestMode) {
      double radius = this.pursuitRadius();
      double leash = this.leashBlocks();
      double leashSq = leash * leash;
      double chaseSpeed = this.militiaChaseSpeed();
      Location at = player.getLocation();
      World world = at.getWorld();
      if (world != null) {
         Location center = centerOf(polity, world);

         for (Entity entity : world.getNearbyEntities(at, radius, Math.max(16.0, radius / 2.0), radius)) {
            if (entity instanceof Mob mob) {
               boolean golem = mob instanceof IronGolem g && this.isVillageDefender(g, polity);
               boolean militia = mob instanceof Villager v && this.roles.hasRole(v, RoleType.MILITIA, polity.id());
               boolean horseGuard = mob instanceof Villager hv && this.roles.hasRole(hv, RoleType.HORSE_GUARD, polity.id());
               if (golem || militia || horseGuard) {
                  Mob mover = horseGuard && mob.getVehicle() instanceof Mob vm ? vm : mob;
                  if (this.jail != null && this.jail.isNonPrisonerInsidePit(mover)) {
                     Location stepOut = this.jail.pitEscapeStepTarget(mover.getLocation());
                     if (stepOut != null && now - this.lastMoveOrderAt.getOrDefault(mover.getUniqueId(), 0L) >= 750L) {
                        this.lastMoveOrderAt.put(mover.getUniqueId(), now);
                        mover.getPathfinder().moveTo(stepOut, 0.72);
                     }

                     continue;
                  }

                  if (mover.getLocation().distanceSquared(center) > leashSq) {
                     if (mob.getTarget() == player) {
                        mob.setTarget(null);
                     }

                     if (now - this.lastMoveOrderAt.getOrDefault(mover.getUniqueId(), 0L) >= 750L) {
                        this.lastMoveOrderAt.put(mover.getUniqueId(), now);
                        mover.getPathfinder().moveTo(center, horseGuard ? 1.25 : (militia ? 0.56 : 0.72));
                     }
                  } else {
                     if (horseGuard) {
                        this.trackPursuitStart(polity.id(), player.getUniqueId());
                     }

                     double distSq = mover.getLocation().distanceSquared(at);
                     boolean effectiveArrest = horseGuard ? !this.shouldHorseGuardKill(polity.id(), player.getUniqueId()) : arrestMode;
                     if ((golem || horseGuard || militia) && effectiveArrest && this.jail != null && distSq <= (horseGuard ? 12.25 : 9.0)) {
                        mob.setTarget(null);
                        if (this.jail.arrest(polity, player)) {
                           if (this.signBoard != null) {
                              this.signBoard.refreshPolity(polity);
                           }

                           return;
                        }

                        if (horseGuard) {
                           this.markSuspectResisted(polity.id(), player.getUniqueId());
                        }
                     }

                     if (golem) {
                        if (!arrestMode && mob.getTarget() != player) {
                           mob.setTarget(player);
                        } else if (arrestMode && mob.getTarget() == player) {
                           mob.setTarget(null);
                        }
                     }

                     if (distSq > 6.25) {
                        long lastOrder = this.lastMoveOrderAt.getOrDefault(mover.getUniqueId(), 0L);
                        if (!mover.getPathfinder().hasPath() || now - lastOrder >= 750L) {
                           this.lastMoveOrderAt.put(mover.getUniqueId(), now);
                           mover.getPathfinder().moveTo(at, horseGuard ? 1.32 : (militia ? chaseSpeed : 0.78));
                        }
                     }
                  }
               }
            }
         }

         if (this.lastMoveOrderAt.size() > 512) {
            this.lastMoveOrderAt.entrySet().removeIf(e -> now - e.getValue() > 60000L);
         }
      }
   }

   private void closeNearbyGates(World world, Polity polity, int radius) {
      Location center = centerOf(polity, world);
      int cx = center.getBlockX();
      int cy = center.getBlockY();
      int cz = center.getBlockZ();
      long reopenAt = System.currentTimeMillis()
         + Math.max(1L, this.plugin.getConfig().getLong("crime.alarm-lock-seconds", 30L)) * 1000L;
      boolean changed = false;

      for (int dx = -radius; dx <= radius; dx++) {
         for (int dz = -radius; dz <= radius; dz++) {
            if (world.isChunkLoaded(cx + dx >> 4, cz + dz >> 4)) {
               for (int dy = -6; dy <= 6; dy++) {
                  Block block = world.getBlockAt(cx + dx, cy + dy, cz + dz);
                  if (Tag.FENCE_GATES.isTagged(block.getType()) && block.getBlockData() instanceof Openable openable && openable.isOpen()) {
                     openable.setOpen(false);
                     block.setBlockData(openable, false);
                     String key = world.getUID() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
                     this.lockedGates.put(key, new CrimeResponse.LockedGate(world.getUID(), block.getX(), block.getY(), block.getZ(), reopenAt));
                     changed = true;
                  }
               }
            }
         }
      }

      if (changed) {
         this.persistLockedGates();
      }
   }

   private void persistLockedGates() {
      if (this.store == null) {
         return;
      }

      Map<String, String> entries = new HashMap<>();
      for (Entry<String, CrimeResponse.LockedGate> entry : this.lockedGates.entrySet()) {
         entries.put(entry.getKey(), String.valueOf(entry.getValue().reopenAt()));
      }

      if (!entries.isEmpty()) {
         this.store.saveRuntimeState(GATE_STATE_NAMESPACE, entries);
      }
   }

   private void restoreLockedGates() {
      if (this.gatesRestored || this.store == null) {
         return;
      }

      this.gatesRestored = true;

      try {
         for (Entry<String, String> entry : this.store.loadRuntimeState(GATE_STATE_NAMESPACE).entrySet()) {
            String[] parts = entry.getKey().split(":");
            if (parts.length != 4) {
               this.store.deleteRuntimeState(GATE_STATE_NAMESPACE, List.of(entry.getKey()));
               continue;
            }

            try {
               UUID worldId = UUID.fromString(parts[0]);
               int x = Integer.parseInt(parts[1]);
               int y = Integer.parseInt(parts[2]);
               int z = Integer.parseInt(parts[3]);
               long reopenAt = Long.parseLong(entry.getValue());
               this.lockedGates.putIfAbsent(entry.getKey(), new CrimeResponse.LockedGate(worldId, x, y, z, reopenAt));
            } catch (IllegalArgumentException unreadable) {
               this.store.deleteRuntimeState(GATE_STATE_NAMESPACE, List.of(entry.getKey()));
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not restore alarm-locked gates: " + exception.getMessage());
      }
   }

   private void reopenLockedGates(long now) {
      if (!this.lockedGates.isEmpty()) {
         Iterator<Entry<String, CrimeResponse.LockedGate>> iterator = this.lockedGates.entrySet().iterator();
         List<String> reopened = new ArrayList<>();

         while (iterator.hasNext()) {
            Entry<String, CrimeResponse.LockedGate> current = iterator.next();
            CrimeResponse.LockedGate gate = current.getValue();
            if (now >= gate.reopenAt()) {
               World world = this.plugin.getServer().getWorld(gate.worldId());
               if (world == null) {
                  iterator.remove();
                  reopened.add(current.getKey());
               } else if (world.isChunkLoaded(gate.x() >> 4, gate.z() >> 4)) {
                  Block block = world.getBlockAt(gate.x(), gate.y(), gate.z());
                  if (Tag.FENCE_GATES.isTagged(block.getType()) && block.getBlockData() instanceof Openable openable && !openable.isOpen()) {
                     openable.setOpen(true);
                     block.setBlockData(openable, false);
                  }

                  iterator.remove();
                  reopened.add(current.getKey());
               }
            }
         }

         if (!reopened.isEmpty() && this.store != null) {
            this.store.deleteRuntimeState(GATE_STATE_NAMESPACE, reopened);
         }
      }
   }

   private boolean isVillageDefender(IronGolem golem, Polity polity) {
      return this.roles.hasRole(golem, RoleType.GUARD, polity.id())
         ? true
         : this.roles.polityOf(golem).isEmpty() && this.registry.at(golem.getLocation()).filter(polity::equals).isPresent();
   }

   private static Location centerOf(Polity polity, World world) {
      int x = (polity.centerChunkX() << 4) + 8;
      int z = (polity.centerChunkZ() << 4) + 8;
      int y = world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ()) ? ConstructionService.naturalGroundY(world, x, z) : 64;
      return new Location(world, x + 0.5, y, z + 0.5);
   }

   private long wantedMillis() {
      return Math.max(10L, this.plugin.getConfig().getLong("crime.wanted-seconds", 180L)) * 1000L;
   }

   private double responseRadius() {
      return Math.max(8.0, this.plugin.getConfig().getDouble("crime.response-radius", 52.0));
   }

   private double pursuitRadius() {
      return Math.max(8.0, this.plugin.getConfig().getDouble("crime.pursuit-radius", 64.0));
   }

   private double leashBlocks() {
      return Math.max(16.0, this.plugin.getConfig().getDouble("crime.guard-leash-blocks", 52.0));
   }

   private double militiaChaseSpeed() {
      return Math.max(0.45, Math.min(0.75, this.plugin.getConfig().getDouble("crime.militia-chase-speed", 0.68)));
   }

   private void sweepFugitives(long now) {
      if (this.roles != null && this.registry != null) {
         for (Polity polity : this.registry.all()) {
            World w = this.plugin.getServer().getWorld(polity.worldId());
            if (w != null) {
               for (Villager v : w.getEntitiesByClass(Villager.class)) {
                  if (!v.isDead()
                     && this.roles.isFugitive(v)
                     && this.roles.polityOf(v).orElse(-1L) == polity.id()
                     && (this.jail == null || !this.jail.isVillagerJailed(v.getUniqueId()))) {
                     this.wantedVillagers.putIfAbsent(v.getUniqueId(), new CrimeResponse.NpcWanted(polity.id(), OffenseType.JAILBREAK, now + 30000L));
                  }
               }
            }
         }
      }
   }

   private static void gazeAt(Villager villager, Player player) {
      Vector dir = player.getEyeLocation().toVector().subtract(villager.getEyeLocation().toVector());
      float yaw = (float)Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
      float pitch = (float)Math.toDegrees(-Math.atan2(dir.getY(), Math.hypot(dir.getX(), dir.getZ())));
      villager.setRotation(yaw, pitch);
   }

   private record NpcWanted(long polityId, OffenseType offense, long expiresAt) {
   }

   private record LockedGate(UUID worldId, int x, int y, int z, long reopenAt) {
   }

   public record ReparationPlan(Material material, int amount) {
   }
}
