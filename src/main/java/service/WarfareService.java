package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.ChunkPos;
import dev.politycraft.model.Polity;
import dev.politycraft.model.Relation;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.SettlementState;
import dev.politycraft.model.StructureBlock;
import dev.politycraft.model.WarState;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public final class WarfareService {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final RelationsLedger relations;
   private final SettlementLedger settlements;
   private final RoleService roles;
   private final ConstructionService construction;
   private final StorageService storage;
   private final HeraldryService heraldry;
   private final ChunkTicketManager tickets;
   private SignBoardService signBoard;
   private PoliticsService politics;
   private ChronicleService chronicle;
   private final Set<Long> cascadeWarGuard = ConcurrentHashMap.newKeySet();
   private final Map<String, WarState> activeWars = new ConcurrentHashMap<>();
   private final Map<UUID, Long> lastOrders = new HashMap<>();
   private final Map<UUID, Long> lastMilitiaAttack = new HashMap<>();
   private final Map<String, Integer> breachHits = new HashMap<>();
   private final Map<String, Long> lastBreachHitAt = new HashMap<>();
   private final Map<String, Integer> bellCaptureHits = new HashMap<>();
   private final Map<String, Long> bellCaptureCooldown = new HashMap<>();
   private final Map<String, Long> lastBellStrikeAt = new HashMap<>();
   private final Map<String, Long> lastWearinessAt = new HashMap<>();
   private final Map<String, Long> lastBreachAt = new HashMap<>();
   private final Map<Long, Location> bellSeat = new HashMap<>();
   private final Map<Long, Long> bellSeatAt = new HashMap<>();
   private long tick;
   private IndustryService industry;

   public void setIndustry(IndustryService industry) {
      this.industry = industry;
   }

   public void setSignBoard(SignBoardService signBoard) {
      this.signBoard = signBoard;
   }

   public void setPolitics(PoliticsService politics) {
      this.politics = politics;
   }

   public void setChronicle(ChronicleService chronicle) {
      this.chronicle = chronicle;
   }

   public WarfareService(
      JavaPlugin plugin,
      PolityStore store,
      PolityRegistry registry,
      RelationsLedger relations,
      SettlementLedger settlements,
      RoleService roles,
      ConstructionService construction,
      StorageService storage,
      HeraldryService heraldry,
      ChunkTicketManager tickets
   ) throws SQLException {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.relations = relations;
      this.settlements = settlements;
      this.roles = roles;
      this.construction = construction;
      this.storage = storage;
      this.heraldry = heraldry;
      this.tickets = tickets;

      for (WarState war : store.loadWars()) {
         this.activeWars.put(pairKey(war.firstPolityId(), war.secondPolityId()), war);
      }
   }

   public Collection<WarState> activeWars() {
      return List.copyOf(this.activeWars.values());
   }

   public Optional<WarState> between(long firstId, long secondId) {
      return Optional.ofNullable(this.activeWars.get(pairKey(firstId, secondId)));
   }

   public boolean isAtWarAny(long polityId) {
      return this.activeWars.values().stream().anyMatch(w -> w.firstPolityId() == polityId || w.secondPolityId() == polityId);
   }

   public void declareWar(Polity attacker, Polity defender) throws SQLException {
      this.declareWar(attacker, defender, true);
   }

   private void declareWar(Polity attacker, Polity defender, boolean charge) throws SQLException {
      if (attacker.id() == defender.id()) {
         throw new IllegalArgumentException("Cannot war self");
      }

      if (!attacker.worldId().equals(defender.worldId())) {
         throw new IllegalArgumentException("Cannot declare war across worlds");
      }

      if (this.activeWars.containsKey(pairKey(attacker.id(), defender.id()))) {
         throw new IllegalArgumentException("Already at war");
      }

      int declarationCost = charge ? Math.max(0, this.plugin.getConfig().getInt("war.declaration-cost-coins", 20)) : 0;
      if (declarationCost > 0) {
         Polity latestAttacker = this.registry.byId(attacker.id()).orElse(attacker);
         if (latestAttacker.treasury() < declarationCost) {
            throw new IllegalArgumentException("Declaring war costs " + declarationCost + " coins (treasury " + latestAttacker.treasury() + ")");
         }

         this.changeTreasury(latestAttacker, -declarationCost);
      }

      Relation preRel = this.relations.get(attacker.id(), defender.id());
      boolean treachery = preRel.trust() >= 25;
      this.relations.declareWar(attacker.id(), defender.id());
      WarState war = new WarState(
         Math.min(attacker.id(), defender.id()),
         Math.max(attacker.id(), defender.id()),
         attacker.id(),
         defender.id(),
         0,
         0,
         0,
         0,
         0,
         System.currentTimeMillis(),
         0L
      );
      this.store.saveWar(war);
      this.activeWars.put(pairKey(attacker.id(), defender.id()), war);
      this.tickets.rebalance();
      this.store.logEvent(attacker.id(), "WAR_DECLARE", defender.name());
      this.store.logEvent(defender.id(), "WAR_INCOMING", attacker.name());
      SettlementState defState = this.settlements.get(defender);
      this.settlements
         .replace(
            defState.withStability(Math.max(0, defState.stability() - 5), Math.min(100, defState.unrest() + 10))
               .withApproval(Math.max(0, defState.approval() - 4))
         );
      if (treachery) {
         SettlementState atkState = this.settlements.get(attacker);
         this.settlements
            .replace(
               atkState.withStability(Math.max(0, atkState.stability() - 8), Math.min(100, atkState.unrest() + 8))
                  .withApproval(Math.max(0, atkState.approval() - 10))
            );
         this.store.logEvent(attacker.id(), "WAR_TREACHERY", "Broke treaty with " + defender.name());
      }

      World world = this.plugin.getServer().getWorld(attacker.worldId());
      if (world != null && world.isChunkLoaded(attacker.centerChunkX(), attacker.centerChunkZ())) {
         world.playSound(center(attacker, world), Sound.ITEM_GOAT_HORN_SOUND_0, 1.5F, 0.7F);
      }

      boolean topLevelCall = this.cascadeWarGuard.add(defender.id());

      try {
         long now = System.currentTimeMillis();
         int maxDist = Math.max(6, this.plugin.getConfig().getInt("war.max-war-distance-chunks", 64)) + 10;
         long maxSq = (long)maxDist * maxDist;

         for (Polity ally : this.registry.all()) {
            if (ally.id() != attacker.id()
               && ally.id() != defender.id()
               && ally.worldId().equals(defender.worldId())
               && (this.politics == null || !this.politics.isRuined(ally.id()))) {
               Relation allyToDef = this.relations.get(ally.id(), defender.id());
               boolean alliedPact = this.relations.hasTreaty(ally.id(), defender.id(), dev.politycraft.model.Treaty.ALLIANCE);
               if (alliedPact || allyToDef.trust() >= 60) {
                  this.relations.adjustTrust(ally.id(), attacker.id(), -35);
                  this.store.logEvent(ally.id(), "ALLY_CONDEMNED", attacker.name() + " attacked " + defender.name());
                  SettlementState allyState = this.settlements.get(ally);
                  if (allyState.food() >= 24 && this.settlements.spend(ally, Map.of("food", 8))) {
                     this.settlements.deposit(defender, "food", 8);
                     this.store.logEvent(defender.id(), "ALLY_AID", "Received food aid from " + ally.name());
                  }

                  if (topLevelCall
                     && this.plugin.getConfig().getBoolean("war.enabled", true)
                     && !this.isAtWarAny(ally.id())
                     && (alliedPact || allyToDef.trust() >= 70)
                     && this.relations.canDeclareWar(ally.id(), attacker.id(), now)) {
                     long dx = (long)ally.centerChunkX() - attacker.centerChunkX();
                     long dz = (long)ally.centerChunkZ() - attacker.centerChunkZ();
                     if (dx * dx + dz * dz <= maxSq && this.cascadeWarGuard.add(ally.id())) {
                        try {
                           this.store.logEvent(ally.id(), "ALLIANCE_HONORED", "Defending " + defender.name() + " vs " + attacker.name());
                           this.relations.adjustTrust(ally.id(), defender.id(), 8);
                           this.declareWar(ally, attacker, false);
                        } catch (SQLException | IllegalArgumentException exception) {
                           this.plugin.getLogger().warning("Alliance war declaration failed for " + ally.name() + ": " + exception.getMessage());
                        } finally {
                           this.cascadeWarGuard.remove(ally.id());
                        }
                     }
                  }

                  if (this.signBoard != null) {
                     this.signBoard.refreshPolity(ally);
                  }
               }
            }
         }
      } finally {
         if (topLevelCall) {
            this.cascadeWarGuard.remove(defender.id());
         }
      }

      if (this.chronicle != null) {
         this.chronicle.refreshPolity(attacker);
         this.chronicle.refreshPolity(defender);
      }

      if (this.signBoard != null) {
         this.signBoard.refreshPolity(attacker);
         this.signBoard.refreshPolity(defender);
      }
   }

   public void endWar(long firstId, long secondId, String reason) throws SQLException {
      long cooldown = Math.max(60L, this.plugin.getConfig().getLong("war.peace-cooldown-seconds", 1200L)) * 1000L;
      long until = System.currentTimeMillis() + cooldown;
      this.relations.endWar(firstId, secondId, until);
      String key = pairKey(firstId, secondId);
      this.activeWars.remove(key);
      this.clearPairState(key);
      this.store.deleteWar(firstId, secondId);
      this.tickets.rebalance();
      this.store.logEvent(firstId, "PEACE_" + reason, "#" + secondId);
      this.store.logEvent(secondId, "PEACE_" + reason, "#" + firstId);
      Polity p1 = this.registry.byId(firstId).orElse(null);
      Polity p2 = this.registry.byId(secondId).orElse(null);
      if (this.politics != null) {
         if (p1 != null) {
            World w1 = this.plugin.getServer().getWorld(p1.worldId());
            this.politics.onDemandSatisfied(p1, w1, null, "END_WAR");
            this.politics.triggerCelebration(p1, w1, "Peace Treaty");
         }

         if (p2 != null) {
            World w2 = this.plugin.getServer().getWorld(p2.worldId());
            this.politics.onDemandSatisfied(p2, w2, null, "END_WAR");
            this.politics.triggerCelebration(p2, w2, "Peace Treaty");
         }
      }

      if (this.chronicle != null) {
         if (p1 != null) {
            this.chronicle.refreshPolity(p1);
         }

         if (p2 != null) {
            this.chronicle.refreshPolity(p2);
         }
      }

      if (this.signBoard != null) {
         if (p1 != null) {
            this.signBoard.refreshPolity(p1);
         }

         if (p2 != null) {
            this.signBoard.refreshPolity(p2);
         }
      }
   }

   public double exhaustionProgress(WarState war) {
      long maxMillis = Math.max(60L, this.plugin.getConfig().getLong("war.max-duration-seconds", 900L)) * 1000L;
      long elapsed = Math.max(0L, System.currentTimeMillis() - war.startedAt());
      return Math.min(1.0, (double)elapsed / maxMillis);
   }

   public void recordCasualty(long victimPolityId, long killerPolityId) {
      WarState war = this.activeWars.get(pairKey(victimPolityId, killerPolityId));
      if (war != null) {
         int killScore = this.plugin.getConfig().getInt("war.guard-kill-score", 12);
         WarState updated = war.addCasualty(victimPolityId).addScore(killerPolityId, killScore);
         this.saveAndCheckVictory(updated);
      }
   }

   public void recordBellCapture(Polity attacker, Polity defender) {
      String key = pairKey(attacker.id(), defender.id());
      long now = System.currentTimeMillis();
      if (now < this.bellCaptureCooldown.getOrDefault(key, 0L)) {
         return;
      }

      WarState war = this.activeWars.get(key);
      if (war != null) {
         long cooldown = Math.max(10L, this.plugin.getConfig().getLong("war.bell-capture-cooldown-seconds", 60L)) * 1000L;
         this.bellCaptureCooldown.put(key, now + cooldown);
         int bellScore = this.plugin.getConfig().getInt("war.bell-capture-score", 60);
         WarState updated = war.addScore(attacker.id(), bellScore);
         this.saveAndCheckVictory(updated);
      }
   }

   public void considerAutonomousWar(Polity attacker, String warPosture) {
      if (this.plugin.getConfig().getBoolean("war.enabled", true)) {
         if ("EXPANSIONIST".equals(warPosture)) {
            if (!this.isAtWarAny(attacker.id())) {
               int maxDist = Math.max(6, this.plugin.getConfig().getInt("war.max-war-distance-chunks", 64));
               long maxSq = (long)maxDist * maxDist;
               long now = System.currentTimeMillis();
               long foundingGraceMillis = Math.max(0L, this.plugin.getConfig().getLong("war.founding-grace-seconds", 180L)) * 1000L;
               int foodCost = this.plugin.getConfig().getInt("war.declaration-food-cost", 20);
               int ironCost = this.plugin.getConfig().getInt("war.declaration-iron-cost", 12);
               Polity target = this.registry
                  .all()
                  .stream()
                  .filter(other -> other.id() != attacker.id() && other.worldId().equals(attacker.worldId()))
                  .filter(other -> {
                     long dx = (long)other.centerChunkX() - attacker.centerChunkX();
                     long dz = (long)other.centerChunkZ() - attacker.centerChunkZ();
                     return dx * dx + dz * dz <= maxSq;
                  })
                  .filter(other -> this.relations.canDeclareWar(attacker.id(), other.id(), now))
                  .filter(other -> now - other.createdAt() >= foundingGraceMillis)
                  .filter(other -> this.relations.get(attacker.id(), other.id()).trust() <= 10)
                  .min(Comparator.comparingLong(other -> {
                     long dx = (long)other.centerChunkX() - attacker.centerChunkX();
                     long dz = (long)other.centerChunkZ() - attacker.centerChunkZ();
                     return dx * dx + dz * dz;
                  }))
                  .orElse(null);
               if (target != null) {
                  try {
                     int declarationCost = Math.max(0, this.plugin.getConfig().getInt("war.declaration-cost-coins", 20));
                     Polity latest = this.registry.byId(attacker.id()).orElse(attacker);
                     if (latest.treasury() < declarationCost) {
                        return;
                     }

                     if (!this.settlements.spend(attacker, Map.of("food", foodCost, "iron", ironCost))) {
                        return;
                     }

                     try {
                        this.declareWar(attacker, target);
                     } catch (SQLException | IllegalArgumentException exception) {
                        this.settlements.deposit(attacker, "food", foodCost);
                        this.settlements.deposit(attacker, "iron", ironCost);
                        throw exception;
                     }
                  } catch (SQLException | IllegalArgumentException exception) {
                     this.plugin.getLogger().warning("Autonomous war declaration failed: " + exception.getMessage());
                  }
               }
            }
         }
      }
   }

   public void tick() {
      this.tick += 20L;
      if (this.plugin.getConfig().getBoolean("war.enabled", true)) {
         long now = System.currentTimeMillis();
         long breachInterval = Math.max(1L, this.plugin.getConfig().getLong("war.breach-interval-seconds", 4L)) * 1000L;
         long maxWarMillis = Math.max(60L, this.plugin.getConfig().getLong("war.max-duration-seconds", 900L)) * 1000L;

         for (WarState war : List.copyOf(this.activeWars.values())) {
            if (now - war.startedAt() >= maxWarMillis) {
               try {
                  this.endWar(war.firstPolityId(), war.secondPolityId(), "EXHAUSTION");
               } catch (SQLException exception) {
                  this.plugin.getLogger().warning("War exhaustion truce failed: " + exception.getMessage());
               }
            } else {
               Polity first = this.registry.byId(war.firstPolityId()).orElse(null);
               Polity second = this.registry.byId(war.secondPolityId()).orElse(null);
               if (first != null && second != null && first.worldId().equals(second.worldId())) {
                  World world = this.plugin.getServer().getWorld(first.worldId());
                  if (world != null) {
                     String gateKey = pairKey(war.firstPolityId(), war.secondPolityId());
                     boolean allowBreach = now - this.lastBreachAt.getOrDefault(gateKey, 0L) >= breachInterval;
                     if (allowBreach) {
                        this.lastBreachAt.put(gateKey, now);
                     }

                     this.orderForces(world, first, second, allowBreach, now);
                     this.orderForces(world, second, first, allowBreach, now);
                  }

                  String wearKey = pairKey(war.firstPolityId(), war.secondPolityId());
                  if (now - this.lastWearinessAt.getOrDefault(wearKey, 0L) >= 45000L) {
                     this.lastWearinessAt.put(wearKey, now);
                     this.applyWarWeariness(war, first, second);
                  }
               }
            }
         }

         if (this.tick % 200L == 0L && this.lastMilitiaAttack.size() > 256) {
            this.lastMilitiaAttack.keySet().removeIf(id -> this.plugin.getServer().getEntity(id) == null);
            this.lastOrders.keySet().removeIf(id -> this.plugin.getServer().getEntity(id) == null);
         }
      }
   }

   private void orderForces(World world, Polity home, Polity enemy, boolean allowBreach, long now) {
      Location enemyCenter = center(enemy, world);
      Location enemyBell = this.enemyBell(world, enemy, enemyCenter);
      Location marchTarget = enemyBell != null ? enemyBell : enemyCenter;
      boolean breachedThisTick = false;

      for (IronGolem guard : world.getEntitiesByClass(IronGolem.class)) {
         if (!guard.isDead() && this.roles.hasRole(guard, RoleType.GUARD, home.id())) {
            LivingEntity opponent = this.findEnemyCombatant(world, guard.getLocation(), enemy.id(), 22.0);
            if (opponent != null) {
               guard.setTarget(opponent);
            } else if (allowBreach && !breachedThisTick && this.trySiegeBreach(world, guard.getLocation(), home, enemy)) {
               breachedThisTick = true;
            } else if (enemyBell != null && guard.getLocation().distanceSquared(enemyBell) <= 36.0) {
               this.tryBellCaptureStrike(world, enemyBell, home, enemy, now);
            } else if (guard.getLocation().distanceSquared(marchTarget) > 49.0 && this.tick - this.lastOrders.getOrDefault(guard.getUniqueId(), 0L) >= 40L) {
               guard.getPathfinder().moveTo(marchTarget, 0.78);
               this.lastOrders.put(guard.getUniqueId(), this.tick);
            }
         }
      }

      for (Villager militia : world.getEntitiesByClass(Villager.class)) {
         if (!militia.isDead() && this.roles.hasRole(militia, RoleType.MILITIA, home.id())) {
            LivingEntity opponent = this.findEnemyCombatant(world, militia.getLocation(), enemy.id(), 20.0);
            if (opponent != null) {
               double distSq = militia.getLocation().distanceSquared(opponent.getLocation());
               if (distSq > 6.25) {
                  if (this.tick - this.lastOrders.getOrDefault(militia.getUniqueId(), 0L) >= 20L) {
                     militia.getPathfinder().moveTo(opponent.getLocation(), 0.7);
                     this.lastOrders.put(militia.getUniqueId(), this.tick);
                  }
               } else {
                  militia.getPathfinder().stopPathfinding();
                  if (now - this.lastMilitiaAttack.getOrDefault(militia.getUniqueId(), 0L) >= 1050L) {
                     this.lastMilitiaAttack.put(militia.getUniqueId(), now);
                     int barracksTier = this.construction.buildingTier(home.id(), "barracks");
                     int yardBonus = this.construction.countCompleted(home.id(), "training-yard") > 0 ? 1 : 0;
                     int smithTier = Math.max(this.construction.buildingTier(home.id(), "smithy"), this.construction.buildingTier(home.id(), "blacksmith-yard"));
                     double dmg = 3.5 + barracksTier + yardBonus + (smithTier >= 2 ? 1.0 : 0.0) + (this.industry != null ? this.industry.armDamageBonus(home) : 0.0);
                     militia.swingMainHand();
                     opponent.damage(dmg, militia);
                     Vector kb = opponent.getLocation().toVector().subtract(militia.getLocation().toVector());
                     if (kb.lengthSquared() > 0.01) {
                        kb.normalize().multiply(0.32);
                     }

                     kb.setY(0.16);
                     opponent.setVelocity(kb);
                     world.playSound(militia.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.75F, 1.0F);
                     world.spawnParticle(Particle.CRIT, opponent.getLocation().add(0.0, 1.0, 0.0), 5, 0.25, 0.25, 0.25, 0.08);
                  }
               }
            } else if (allowBreach && !breachedThisTick && this.trySiegeBreach(world, militia.getLocation(), home, enemy)) {
               breachedThisTick = true;
            } else if (enemyBell != null && militia.getLocation().distanceSquared(enemyBell) <= 36.0) {
               this.tryBellCaptureStrike(world, enemyBell, home, enemy, now);
            } else if (militia.getLocation().distanceSquared(marchTarget) > 49.0 && this.tick - this.lastOrders.getOrDefault(militia.getUniqueId(), 0L) >= 40L) {
               militia.getPathfinder().moveTo(marchTarget, 0.64);
               this.lastOrders.put(militia.getUniqueId(), this.tick);
            }
         }
      }
   }

   private Location enemyBell(World world, Polity defender, Location fallback) {
      long now = System.currentTimeMillis();
      if (now - this.bellSeatAt.getOrDefault(defender.id(), 0L) < 15000L) {
         return this.bellSeat.get(defender.id());
      }

      Location best = null;
      double bestSq = Double.MAX_VALUE;
      int cx = fallback.getBlockX() >> 4;
      int cz = fallback.getBlockZ() >> 4;

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            if (!world.isChunkLoaded(cx + dx, cz + dz)) {
               continue;
            }

            try {
               for (StructureBlock s : this.store.structuresInChunk(world.getUID(), cx + dx, cz + dz)) {
                  if (s.polityId() == defender.id() && s.material() == Material.BELL) {
                     Location loc = new Location(world, s.x() + 0.5, s.y(), s.z() + 0.5);
                     double d = loc.distanceSquared(fallback);
                     if (d < bestSq) {
                        bestSq = d;
                        best = loc;
                     }
                  }
               }
            } catch (SQLException ignored) {
            }
         }
      }

      this.bellSeat.put(defender.id(), best);
      this.bellSeatAt.put(defender.id(), now);
      return best;
   }

   private void tryBellCaptureStrike(World world, Location bell, Polity attacker, Polity defender, long now) {
      if (world.isChunkLoaded(bell.getBlockX() >> 4, bell.getBlockZ() >> 4)) {
         String key = pairKey(attacker.id(), defender.id());
         if (now < this.bellCaptureCooldown.getOrDefault(key, 0L)) {
            return;
         }

         if (now - this.lastBellStrikeAt.getOrDefault(key, 0L) >= 4000L) {
            if (this.findEnemyCombatant(world, bell, defender.id(), 14.0) == null) {
               long decay = Math.max(4L, this.plugin.getConfig().getLong("war.bell-capture-decay-seconds", 10L)) * 1000L;
               if (now - this.lastBellStrikeAt.getOrDefault(key, 0L) > decay) {
                  this.bellCaptureHits.remove(key);
               }

               this.lastBellStrikeAt.put(key, now);
               int needed = Math.max(1, this.plugin.getConfig().getInt("war.bell-capture-strikes", 3));
               int hits = this.bellCaptureHits.merge(key, 1, Integer::sum);
               world.playSound(bell, Sound.BLOCK_BELL_USE, 1.5F, 0.7F + hits * 0.1F);
               world.spawnParticle(Particle.CRIT, bell.clone().add(0.0, 0.5, 0.0), 10, 0.5, 0.5, 0.5, 0.08);
               if (hits >= needed) {
                  this.bellCaptureHits.remove(key);
                  world.spawnParticle(Particle.FLAME, bell.clone().add(0.0, 0.5, 0.0), 14, 0.7, 0.6, 0.7, 0.04);
                  this.recordBellCapture(attacker, defender);
               }
            }
         }
      }
   }

   private boolean trySiegeBreach(World world, Location near, Polity attacker, Polity defender) {
      if (!world.isChunkLoaded(near.getBlockX() >> 4, near.getBlockZ() >> 4)) {
         return false;
      }

      try {
         List<StructureBlock> candidates = this.store.structuresInChunk(world.getUID(), near.getBlockX() >> 4, near.getBlockZ() >> 4);
         StructureBlock target = candidates.stream()
            .filter(s -> s.polityId() == defender.id() && s.kind().isBreachable() && !s.breached())
            .filter(s -> near.distanceSquared(new Location(world, s.x() + 0.5, s.y(), s.z() + 0.5)) <= 36.0)
            .min(Comparator.comparingInt(s -> s.kind().repairPriority()))
            .orElse(null);
         if (target == null) {
            return false;
         }

         String hitKey = breachHitKey(attacker.id(), defender.id(), target.worldId(), target.x(), target.y(), target.z());
         int fortBonus = (this.construction.countCompleted(defender.id(), "town-gate-keep") > 0 ? 2 : 0)
            + (this.construction.buildingTier(defender.id(), "watchtower") > 0 ? 1 : 0);
         int needed = (
               target.kind().name().equals("GATE")
                  ? this.plugin.getConfig().getInt("war.gate-breach-hits", 3)
                  : this.plugin.getConfig().getInt("war.wall-breach-hits", 5)
            )
            + fortBonus;
         long hitNow = System.currentTimeMillis();
         long breachDecay = Math.max(10L, this.plugin.getConfig().getLong("war.breach-decay-seconds", 30L)) * 1000L;
         if (hitNow - this.lastBreachHitAt.getOrDefault(hitKey, 0L) > breachDecay) {
            this.breachHits.remove(hitKey);
         }

         this.lastBreachHitAt.put(hitKey, hitNow);
         int hits = this.breachHits.merge(hitKey, 1, Integer::sum);
         Location blockLoc = new Location(world, target.x() + 0.5, target.y() + 0.5, target.z() + 0.5);
         world.playSound(blockLoc, Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, 0.9F, 0.8F);
         world.spawnParticle(Particle.CRIT, blockLoc, 8, 0.25, 0.25, 0.25, 0.05);
         if (hits < needed) {
            return true;
         }

         this.breachHits.remove(hitKey);
         this.lastBreachHitAt.remove(hitKey);
         Block block = world.getBlockAt(target.x(), target.y(), target.z());
         block.setType(Material.AIR, true);
         this.store.markStructureBreached(target.worldId(), target.x(), target.y(), target.z(), true);
         long repairDelay = Math.max(15L, this.plugin.getConfig().getLong("war.post-war-repair-delay-seconds", 60L)) * 1000L;
         this.construction.queueRepair(blockLoc, repairDelay);
         this.plunderOnBreach(attacker, defender, blockLoc);
         WarState war = this.activeWars.get(pairKey(attacker.id(), defender.id()));
         if (war != null) {
            int breachScore = this.plugin.getConfig().getInt("war.breach-score", 4);
            this.saveAndCheckVictory(war.addBreach().addScore(attacker.id(), breachScore));
         }

         return true;
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Siege breach failed: " + exception.getMessage());
         return false;
      }
   }

   private void changeTreasury(Polity polity, long delta) {
      Polity latest = this.registry.byId(polity.id()).orElse(polity);
      Polity updated = latest.withTreasury(EconomyService.clampTreasury(latest.treasury() + delta));
      this.registry.replace(updated);

      try {
         this.store.saveTreasury(updated.id(), updated.treasury());
      } catch (SQLException ignored) {
      }
   }

   private void applyWarWeariness(WarState war, Polity first, Polity second) {
      long leader = war.leadingSide();
      int step = wearinessStep(war.warScore());

      for (Polity p : new Polity[]{first, second}) {
         if (p != null) {
            boolean winning = p.id() == leader;
            SettlementState st = this.settlements.get(p);

            try {
               this.settlements
                  .replace(
                     st.withStability(Math.max(0, st.stability() - (winning ? 0 : step)), Math.min(100, st.unrest() + (winning ? 0 : step)))
                        .withApproval(Math.max(5, st.approval() - (winning ? 0 : step)))
                  );
            } catch (SQLException ignored) {
            }
         }
      }
   }

   static int wearinessStep(int warScore) {
      return Math.max(1, Math.min(3, 1 + Math.abs(warScore) / 50));
   }

   private void plunderOnBreach(Polity attacker, Polity defender, Location where) {
      SettlementState dState = this.settlements.get(defender);
      int looted = 0;

      for (String resource : new String[]{"food", "wood", "stone", "iron"}) {
         int available = dState.resource(resource);
         int take = Math.min(4, available / 3);
         if (take > 0) {
            try {
               if (this.settlements.withdraw(defender, resource, take)) {
                  if (this.settlements.deposit(attacker, resource, take)) {
                     looted += take;
                  } else {
                     this.settlements.deposit(defender, resource, take);
                  }
               }
            } catch (SQLException ignored) {
            }
         }
      }

      if (looted > 0) {
         this.store.logEvent(attacker.id(), "WAR_PLUNDER", "Looted " + looted + " supplies from " + defender.name());
         this.store.logEvent(defender.id(), "WAR_LOOTED", attacker.name() + " looted " + looted + " supplies");
         World w = where.getWorld();
         if (w != null) {
            w.spawnParticle(Particle.HAPPY_VILLAGER, where.clone().add(0.0, 1.0, 0.0), 12, 0.5, 0.5, 0.5, 0.02);
         }
      }
   }

   private void saveAndCheckVictory(WarState updated) {
      try {
         this.store.saveWar(updated);
         this.activeWars.put(pairKey(updated.firstPolityId(), updated.secondPolityId()), updated);
         int winScore = Math.max(20, this.plugin.getConfig().getInt("war.war-score-to-win", 100));
         if (Math.abs(updated.warScore()) < winScore) {
            return;
         }

         long winnerId = updated.leadingSide();
         long loserId = winnerId == updated.firstPolityId() ? updated.secondPolityId() : updated.firstPolityId();
         Polity winner = this.registry.byId(winnerId).orElse(null);
         Polity loser = this.registry.byId(loserId).orElse(null);
         if (winner == null || loser == null) {
            return;
         }

         int maxAnnex = Math.max(1, this.plugin.getConfig().getInt("war.max-annexed-chunks-per-war", 3));
         int annexed = 0;
         long now = System.currentTimeMillis();

         for (int i = 0; i < maxAnnex; i++) {
            ChunkPos candidate = this.registry.findAnnexCandidate(loser, winner).orElse(null);
            if (candidate == null) {
               break;
            }

            this.store.annexChunk(candidate.worldId(), candidate.chunkX(), candidate.chunkZ(), loser.id(), winner.id(), now);
            this.registry.transferClaim(candidate.worldId(), candidate.chunkX(), candidate.chunkZ(), loser.id(), winner.id());
            this.storage.transferChunkOwnership(candidate.worldId(), candidate.chunkX(), candidate.chunkZ(), loser.id(), winner.id());
            this.construction.transferChunkRepairs(candidate.worldId(), candidate.chunkX(), candidate.chunkZ(), loser.id(), winner.id());
            if (this.signBoard != null) {
               this.signBoard.transferChunkSigns(candidate.worldId(), candidate.chunkX(), candidate.chunkZ(), loser.id(), winner.id());
            }

            this.heraldry.recolorBannersInChunk(candidate.worldId(), candidate.chunkX(), candidate.chunkZ(), winner);
            annexed++;
         }

         long cooldown = Math.max(60L, this.plugin.getConfig().getLong("war.peace-cooldown-seconds", 1200L)) * 1000L;
         Relation treaty = this.relations.treatyRelation(winner.id(), loser.id(), now + cooldown);
         int[] tribute = this.settlements.pillage(loser, winner, treaty);
         this.relations.acceptTrade(treaty);
         String wonKey = pairKey(winner.id(), loser.id());
         this.activeWars.remove(wonKey);
         this.clearPairState(wonKey);
         this.store.deleteWar(winner.id(), loser.id());
         this.tickets.rebalance();
         this.store.logEvent(winner.id(), "WAR_VICTORY", loser.name() + " annexed=" + annexed + " tribute=" + tribute[0] + "/" + tribute[1] + "/" + tribute[2]);
         this.store.logEvent(loser.id(), "WAR_DEFEAT", winner.name() + " lost=" + annexed);
         World world = this.plugin.getServer().getWorld(winner.worldId());
         if (world != null && world.isChunkLoaded(winner.centerChunkX(), winner.centerChunkZ())) {
            world.playSound(center(winner, world), Sound.BLOCK_BELL_USE, 2.0F, 0.85F);
            world.playSound(center(winner, world), Sound.ITEM_GOAT_HORN_SOUND_0, 1.4F, 0.65F);
         }

         if (this.politics != null) {
            this.politics.onDemandSatisfied(winner, world, null, "END_WAR");
            this.politics.onDemandSatisfied(loser, this.plugin.getServer().getWorld(loser.worldId()), null, "END_WAR");
            this.politics.triggerCelebration(winner, world, "Victory over " + loser.name());
         }

         if (this.chronicle != null) {
            this.chronicle.refreshPolity(winner);
            this.chronicle.refreshPolity(loser);
         }

         if (this.signBoard != null) {
            this.signBoard.refreshPolity(winner);
            this.signBoard.refreshPolity(loser);
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().severe("War settlement failed: " + exception.getMessage());
      }
   }

   public boolean hasCombatantNear(World world, Location where, long polityId, double range) {
      for (Entity entity : world.getNearbyEntities(where, range, 12.0, range)) {
         if (entity instanceof IronGolem golem && this.roles.hasRole(golem, RoleType.GUARD, polityId)) {
            return true;
         }

         if (entity instanceof Villager villager
            && (this.roles.hasRole(villager, RoleType.MILITIA, polityId) || this.roles.hasRole(villager, RoleType.HORSE_GUARD, polityId))) {
            return true;
         }
      }

      return false;
   }

   private void clearPairState(String key) {
      this.bellCaptureHits.remove(key);
      this.bellCaptureCooldown.remove(key);
      this.lastBellStrikeAt.remove(key);
      this.lastWearinessAt.remove(key);
      this.lastBreachAt.remove(key);
      this.breachHits.keySet().removeIf(hitKey -> breachKeyBelongsToPair(hitKey, key));
      this.lastBreachHitAt.keySet().removeIf(hitKey -> breachKeyBelongsToPair(hitKey, key));
   }

   static String breachHitKey(long firstPolityId, long secondPolityId, java.util.UUID worldId, int x, int y, int z) {
      return pairKey(firstPolityId, secondPolityId) + ":" + worldId + ":" + x + ":" + y + ":" + z;
   }

   static boolean breachKeyBelongsToPair(String hitKey, String pairKey) {
      return hitKey != null && pairKey != null && hitKey.startsWith(pairKey + ":");
   }

   private LivingEntity findEnemyCombatant(World world, Location near, long enemyId, double range) {
      LivingEntity best = null;
      double bestDist = Double.MAX_VALUE;

      for (Entity entity : world.getNearbyEntities(near, range, 10.0, range)) {
         if (entity instanceof LivingEntity le && !le.isDead()) {
            boolean match = le instanceof IronGolem && this.roles.hasRole(le, RoleType.GUARD, enemyId)
               || le instanceof Villager
                  && (this.roles.hasRole(le, RoleType.MILITIA, enemyId) || this.roles.hasRole(le, RoleType.HORSE_GUARD, enemyId));
            if (match) {
               double d = le.getLocation().distanceSquared(near);
               if (d < bestDist) {
                  bestDist = d;
                  best = le;
               }
            }
         }
      }

      return best;
   }

   private static Location center(Polity polity, World world) {
      int x = (polity.centerChunkX() << 4) + 8;
      int z = (polity.centerChunkZ() << 4) + 8;
      int y = world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ()) ? ConstructionService.naturalGroundY(world, x, z) : 64;
      return new Location(world, x + 0.5, y, z + 0.5);
   }

   public static String pairKey(long a, long b) {
      return Math.min(a, b) + ":" + Math.max(a, b);
   }
}
