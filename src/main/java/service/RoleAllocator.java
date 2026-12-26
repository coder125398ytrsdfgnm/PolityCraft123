package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.SettlementState;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Horse.Color;
import org.bukkit.entity.Horse.Style;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class RoleAllocator {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final SettlementLedger settlements;
   private final RoleService roles;
   private final ConstructionService construction;
   private LeadershipLedger leadership;
   private EconomyService economy;
   private final Map<Long, Long> lastStarterGolemAt = new HashMap<>();

   public RoleAllocator(
      JavaPlugin plugin, PolityStore store, PolityRegistry registry, SettlementLedger settlements, RoleService roles, ConstructionService construction
   ) {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.settlements = settlements;
      this.roles = roles;
      this.construction = construction;
   }

   public void setLeadership(LeadershipLedger leadership) {
      this.leadership = leadership;
   }

   public void setEconomy(EconomyService economy) {
      this.economy = economy;
   }

   public boolean spawnHiredGolem(Polity polity, World world) {
      if (polity != null && world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
         int cx = (polity.centerChunkX() << 4) + 8;
         int cz = (polity.centerChunkZ() << 4) + 8;
         Location spawn = VillagerBehaviorService.findNearestSafeDryGround(
            world, new Location(world, cx + 0.5, ConstructionService.naturalGroundY(world, cx, cz), cz + 0.5), null, 6
         );
         if (spawn == null) {
            spawn = new Location(world, cx + 0.5, ConstructionService.naturalGroundY(world, cx, cz), cz + 0.5);
         }

         IronGolem golem = (IronGolem)world.spawn(spawn, IronGolem.class);
         golem.setPlayerCreated(false);
         this.roles.assign(golem, RoleType.GUARD, polity.id());
         buffGolem(golem);
         this.store.logEvent(polity.id(), "GUARD_HIRED", "Hired Iron Golem defender");
         return true;
      } else {
         return false;
      }
   }

   public static Map<RoleType, Integer> computeQuotas(
      int totalResidents, int food, int wood, int stone, int iron, int activeJobs, int pendingRepairs, boolean atWar, boolean tradeOpen
   ) {
      return computeQuotas(totalResidents, food, wood, stone, iron, activeJobs, pendingRepairs, atWar, tradeOpen, null);
   }

   public static Map<RoleType, Integer> computeQuotas(
      int totalResidents, int food, int wood, int stone, int iron, int activeJobs, int pendingRepairs, boolean atWar, boolean tradeOpen, Leadership lead
   ) {
      Map<RoleType, Integer> q = new EnumMap<>(RoleType.class);
      if (totalResidents <= 0) {
         return q;
      }

      boolean fastBuilder = lead != null && (lead.hasTrait(RulerTrait.FAST_BUILDER) || lead.hasTrait(RulerTrait.ARCHITECT));
      boolean martial = lead != null && (lead.hasTrait(RulerTrait.AUTHORITARIAN) || lead.hasTrait(RulerTrait.CONQUEROR));
      boolean merchantRuler = lead != null && lead.hasTrait(RulerTrait.TRADE_MEGALOMANIAC);
      q.put(RoleType.MAGISTRATE, 1);
      int remaining = Math.max(0, totalResidents - 1);
      if (remaining > 0) {
         boolean hasWork = activeJobs > 0 || pendingRepairs > 0;
         int builders = 0;
         if (hasWork) {
            builders = Math.min(totalResidents >= 8 ? (fastBuilder ? 3 : 2) : 1, remaining);
         } else if (totalResidents >= 8) {
            builders = Math.min(1, remaining);
         }

         if (builders > 0) {
            q.put(RoleType.BUILDER, builders);
            remaining -= builders;
         }
      }

      if (remaining > 0 && (food < 40 || totalResidents >= 3)) {
         int farmers = Math.min(1, remaining);
         q.put(RoleType.FARMER, farmers);
         remaining -= farmers;
      }

      if (wood < 24 && remaining > 0) {
         q.put(RoleType.LUMBERJACK, 1);
         remaining--;
      }

      if (stone < 24 && remaining > 0) {
         q.put(RoleType.MINER, 1);
         remaining--;
      }

      if (iron < 12 && totalResidents >= 9 && remaining > 0) {
         q.put(RoleType.SMITH, 1);
         remaining--;
      }

      if (atWar && remaining > 0) {
         int militia = Math.min(Math.max(1, totalResidents / (martial ? 2 : 3)), remaining);
         q.put(RoleType.MILITIA, militia);
         remaining -= militia;
      }

      if (remaining > 0 && totalResidents >= 2) {
         int horseGuards = Math.min(totalResidents >= 20 ? 4 : (totalResidents >= 14 ? 3 : 1), remaining);
         q.put(RoleType.HORSE_GUARD, horseGuards);
         remaining -= horseGuards;
      }

      if (!atWar && remaining > 0 && tradeOpen && totalResidents >= 5) {
         int couriers = merchantRuler && totalResidents >= 9 && remaining >= 2 ? 2 : 1;
         q.put(RoleType.COURIER, couriers);
         remaining -= couriers;
      }

      if (!atWar && remaining > 0 && totalResidents >= 3) {
         int guards = totalResidents >= 12 ? Math.min(3, remaining) : (totalResidents < 5 && !martial ? 1 : Math.min(2, remaining));
         q.put(RoleType.MILITIA, guards);
         remaining -= guards;
      }

      if (!tradeOpen && remaining > 0 && merchantRuler && totalResidents >= 5) {
         int couriers = merchantRuler && totalResidents >= 9 && remaining >= 2 ? 2 : 1;
         q.put(RoleType.COURIER, couriers);
         remaining -= couriers;
      }

      RoleType[] cycle = surplusRoles(q, totalResidents, food, wood, stone, iron, atWar, tradeOpen);

      for (int idx = 0; remaining > 0; idx++) {
         RoleType next = cycle[idx % cycle.length];
         q.merge(next, 1, Integer::sum);
         remaining--;
      }

      return q;
   }

   private static RoleType[] surplusRoles(Map<RoleType, Integer> assigned, int totalResidents, int food, int wood, int stone, int iron, boolean atWar, boolean tradeOpen) {
      List<RoleType> order = new ArrayList<>();
      if (food < 40 && !assigned.containsKey(RoleType.FARMER)) {
         order.add(RoleType.FARMER);
      }
      if (wood < 24 && !assigned.containsKey(RoleType.LUMBERJACK)) {
         order.add(RoleType.LUMBERJACK);
      }
      if (stone < 24 && !assigned.containsKey(RoleType.MINER)) {
         order.add(RoleType.MINER);
      }
      if (iron < 12 && totalResidents >= 9 && !assigned.containsKey(RoleType.SMITH)) {
         order.add(RoleType.SMITH);
      }
      order.add(RoleType.HAULER);
      order.add(RoleType.MILITIA);
      if (!atWar && tradeOpen) {
         order.add(RoleType.COURIER);
      }
      order.add(RoleType.BUILDER);
      return order.toArray(new RoleType[0]);
   }

   static int workSignal(int activeJobs, int totalJobs, boolean clearTask) {
      return Math.max(activeJobs, totalJobs) + (clearTask ? 1 : 0);
   }

   public Map<RoleType, Integer> rebalance(Polity polity, World world, List<Villager> residents, boolean atWar, boolean tradeOpen) {
      List<Villager> adults = new ArrayList<>();

      for (Villager v : residents) {
         if (!v.isAdult()) {
            if (this.roles.roleOf(v).isPresent() || this.roles.polityOf(v).isEmpty()) {
               this.roles.clearRoleOnly(v, polity.id());
            }

            AttributeInstance maxHp = v.getAttribute(Attribute.MAX_HEALTH);
            if (maxHp != null && maxHp.getBaseValue() > 20.1) {
               maxHp.setBaseValue(20.0);
               if (v.getHealth() > 20.0) {
                  v.setHealth(20.0);
               }
            }

            AttributeInstance armor = v.getAttribute(Attribute.ARMOR);
            if (armor != null && armor.getBaseValue() > 0.1) {
               armor.setBaseValue(0.0);
            }
         } else {
            adults.add(v);
         }
      }

      SettlementState state = this.settlements.get(polity);
      Leadership lead = this.leadership == null ? null : this.leadership.get(polity);
      int activeJobs = workSignal(this.construction.activeJobs(polity.id()), this.construction.totalJobCount(polity.id()), this.construction.hasActiveClearTask(polity.id()));
      Map<RoleType, Integer> target = computeQuotas(
         adults.size(),
         state.food(),
         state.wood(),
         state.stone(),
         state.iron(),
         activeJobs,
         this.construction.pendingRepairCount(polity.id()),
         atWar,
         tradeOpen,
         lead
      );
      Map<RoleType, Integer> current = new EnumMap<>(RoleType.class);
      List<Villager> pool = new ArrayList<>();

      for (Villager v : adults) {
         RoleType existing = this.roles.roleOf(v).orElse(null);
         boolean belongs = this.roles.polityOf(v).isPresent() && this.roles.polityOf(v).getAsLong() == polity.id();
         if (this.onCaravan(v)) {
            current.merge(existing == null || !belongs ? RoleType.COURIER : existing, 1, Integer::sum);
            continue;
         }

         if (existing == null || !belongs || !v.isSleeping() && current.getOrDefault(existing, 0) >= target.getOrDefault(existing, 0)) {
            if (!v.isSleeping()) {
               pool.add(v);
            }
         } else {
            current.merge(existing, 1, Integer::sum);
         }
      }

      int poolIdx = 0;

      for (Entry<RoleType, Integer> entry : target.entrySet()) {
         RoleType role = entry.getKey();

         for (int needed = entry.getValue() - current.getOrDefault(role, 0); needed > 0 && poolIdx < pool.size(); needed--) {
            this.roles.assign((Entity)pool.get(poolIdx++), role, polity.id());
            current.merge(role, 1, Integer::sum);
         }
      }

      boolean horseEnabled = this.plugin.getConfig().getBoolean("crime.horse-guard-enabled", true);
      double militiaTargetHp = this.construction.countCompleted(polity.id(), "training-yard") > 0 ? 42.0 : 34.0;
      double horseGuardHp = this.construction.countCompleted(polity.id(), "training-yard") > 0 ? 60.0 : 48.0;
      int smithyTier = Math.max(this.construction.buildingTier(polity.id(), "smithy"), this.construction.buildingTier(polity.id(), "blacksmith-yard"));
      double militiaTargetArmor = 4.0 + smithyTier * 2.0;
      double horseGuardArmor = 8.0 + smithyTier * 2.0;
      int horseGuardCap = horseEnabled ? polity.tier().maxHorseGuards() : 0;
      int mountedCount = 0;

      for (Villager v : adults) {
         boolean isHorseGuard = this.roles.hasRole(v, RoleType.HORSE_GUARD, polity.id());
         boolean isMilitia = this.roles.hasRole(v, RoleType.MILITIA, polity.id());
         double desiredHp = isHorseGuard ? horseGuardHp : (isMilitia ? militiaTargetHp : 20.0);
         double desiredArmor = isHorseGuard ? horseGuardArmor : (isMilitia ? militiaTargetArmor : 0.0);
         AttributeInstance maxHp = v.getAttribute(Attribute.MAX_HEALTH);
         if (maxHp != null && Math.abs(maxHp.getBaseValue() - desiredHp) > 0.1) {
            maxHp.setBaseValue(desiredHp);
            if ((isMilitia || isHorseGuard) && v.getHealth() < desiredHp) {
               v.setHealth(desiredHp);
            } else if (v.getHealth() > desiredHp) {
               v.setHealth(desiredHp);
            }
         }

         AttributeInstance armor = v.getAttribute(Attribute.ARMOR);
         if (armor != null && Math.abs(armor.getBaseValue() - desiredArmor) > 0.1) {
            armor.setBaseValue(desiredArmor);
         }

         if (isHorseGuard && horseEnabled && mountedCount < horseGuardCap && !v.isSleeping()) {
            this.ensureMountedWarhorse(polity, world, v, smithyTier);
            mountedCount++;
         }
      }

      int guards = 0;

      for (IronGolem entity : world.getEntitiesByClass(IronGolem.class)) {
         if (this.registry.at(entity.getLocation()).filter(polity::equals).isPresent()) {
            if (this.roles.polityOf(entity).isEmpty()) {
               this.roles.assign(entity, RoleType.GUARD, polity.id());
            }

            if (this.roles.hasRole(entity, RoleType.GUARD, polity.id())) {
               buffGolem(entity);
               guards++;
            }
         }
      }

      int maxGuards = Math.max(
         1,
         polity.tier().maxGuards()
            + state.government().guardBonus()
            + (atWar ? 2 : 0)
            + (this.construction.countCompleted(polity.id(), "town-gate-keep") > 0 ? 1 : 0)
            + (lead != null && lead.hasTrait(RulerTrait.AUTHORITARIAN) ? 1 : 0)
      );
      int ironCost = Math.max(12, this.plugin.getConfig().getInt("economy.golem-iron-cost", 36));
      boolean collapsing = state.unrest() >= 75 || state.stability() <= 15 || residents.size() <= 2 && state.stability() < 35;
      long nowMs = System.currentTimeMillis();
      long starterCooldownMs = 900000L;
      long lastStarter = this.lastStarterGolemAt.getOrDefault(polity.id(), 0L);
      boolean centreLoaded = world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ());
      GuardForgeChoice forge = nextGuardForge(collapsing, guards, maxGuards, state.iron(), ironCost, this.economy != null, polity.treasury(), centreLoaded);
      if (!collapsing) {
         boolean starter = guards == 0 && !residents.isEmpty() && nowMs - lastStarter >= starterCooldownMs;
         if (forge == GuardForgeChoice.IRON) {
            try {
               if (world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ()) && this.settlements.spend(polity, Map.of("iron", ironCost))) {
                  int cx = (polity.centerChunkX() << 4) + 8;
                  int cz = (polity.centerChunkZ() << 4) + 8;
                  Location spawn = VillagerBehaviorService.findNearestSafeDryGround(
                     world, new Location(world, cx + 0.5, ConstructionService.naturalGroundY(world, cx, cz), cz + 0.5), null, 6
                  );
                  if (spawn == null) {
                     spawn = new Location(world, cx + 0.5, ConstructionService.naturalGroundY(world, cx, cz), cz + 0.5);
                  }

                  IronGolem golem = (IronGolem)world.spawn(spawn, IronGolem.class);
                  golem.setPlayerCreated(false);
                  this.roles.assign(golem, RoleType.GUARD, polity.id());
                  buffGolem(golem);
                  guards++;
                  if (starter) {
                     this.lastStarterGolemAt.put(polity.id(), nowMs);
                     this.store.logEvent(polity.id(), "GUARD_FORGED", "starter=1 total=" + guards);
                  } else {
                     this.store.logEvent(polity.id(), "GUARD_FORGED", "total=" + guards);
                  }
               }
            } catch (SQLException exception) {
               this.plugin.getLogger().warning("Could not commission guard for " + polity.name() + ": " + exception.getMessage());
            }
         } else if (forge == GuardForgeChoice.COINS) {
            this.economy.addTreasury(polity, -20L);
            if (this.spawnHiredGolem(polity, world)) {
               guards++;
            }
         }
      }

      current.put(RoleType.GUARD, guards);
      return current;
   }

   private boolean onCaravan(Villager v) {
      return v.getPersistentDataContainer().has(new org.bukkit.NamespacedKey(this.plugin, "courier_target"), org.bukkit.persistence.PersistentDataType.LONG);
   }

   public static GuardForgeChoice nextGuardForge(
      boolean collapsing, int guards, int maxGuards, int iron, int ironCost, boolean economyReady, long treasury, boolean centreLoaded
   ) {
      if (collapsing || guards >= maxGuards || !centreLoaded) {
         return GuardForgeChoice.NONE;
      }

      if (iron >= ironCost) {
         return GuardForgeChoice.IRON;
      }

      return economyReady && treasury >= 25L ? GuardForgeChoice.COINS : GuardForgeChoice.NONE;
   }

   public void ensureMountedWarhorse(Polity polity, World world, Villager rider, int smithyTier) {
      if (!rider.isDead() && !rider.isSleeping() && rider.isAdult()) {
         if (rider.getVehicle() instanceof Horse current && !current.isDead()) {
            equipWarhorse(current, polity, smithyTier);
         } else {
            Horse freeHorse = null;
            double bestDistSq = 784.0;

            for (Horse h : world.getEntitiesByClass(Horse.class)) {
               if (!h.isDead() && h.getPassengers().isEmpty()) {
                  Long ownerPid = this.roles.horseGuardMountPolity(h);
                  if (ownerPid != null && ownerPid == polity.id()) {
                     double dSq = h.getLocation().distanceSquared(rider.getLocation());
                     if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        freeHorse = h;
                     }
                  }
               }
            }

            if (freeHorse == null) {
               Location spawnLoc = rider.getLocation().clone();
               if (isIndoors(world, spawnLoc)) {
                  return;
               }

               if (!world.isChunkLoaded(spawnLoc.getBlockX() >> 4, spawnLoc.getBlockZ() >> 4)) {
                  return;
               }

               int ironCost = Math.max(1, this.plugin.getConfig().getInt("economy.horse-guard-iron-cost", 24));
               try {
                  if (!this.settlements.spend(polity, Map.of("iron", ironCost))) {
                     return;
                  }
               } catch (SQLException exception) {
                  this.plugin.getLogger().warning("Could not commission warhorse for " + polity.name() + ": " + exception.getMessage());
                  return;
               }

               freeHorse = (Horse)world.spawn(spawnLoc, Horse.class, hx -> {
                  hx.setAdult();
                  hx.setTamed(true);
                  hx.setRemoveWhenFarAway(false);
                  hx.setColor(Color.values()[Math.floorMod(polity.id(), Color.values().length)]);
                  hx.setStyle(Style.WHITEFIELD);
                  hx.setCustomName(polity.name() + " Warhorse");
                  hx.setCustomNameVisible(false);
               });
               this.roles.markHorseGuardMount(freeHorse, polity.id());
               this.store.logEvent(polity.id(), "HORSE_GUARD_MOUNTED", rider.getCustomName() != null ? rider.getCustomName() : "Horse Guard");
            }

            equipWarhorse(freeHorse, polity, smithyTier);
            if (freeHorse.getLocation().distanceSquared(rider.getLocation()) > 9.0) {
               if (!rider.getPathfinder().hasPath()) {
                  rider.getPathfinder().moveTo(freeHorse.getLocation(), 0.62);
               }
            } else {
               freeHorse.addPassenger(rider);
            }
         }
      }
   }

   private static void equipWarhorse(Horse horse, Polity polity, int smithyTier) {
      horse.setTamed(true);
      horse.getInventory().setSaddle(new ItemStack(Material.SADDLE));
      Material armorMat = polity.tier().level() < 4 && smithyTier < 2 ? Material.IRON_HORSE_ARMOR : Material.DIAMOND_HORSE_ARMOR;
      horse.getInventory().setArmor(new ItemStack(armorMat));
      AttributeInstance maxHp = horse.getAttribute(Attribute.MAX_HEALTH);
      if (maxHp != null && maxHp.getBaseValue() < 42.0) {
         maxHp.setBaseValue(42.0);
         horse.setHealth(42.0);
      }

      AttributeInstance spd = horse.getAttribute(Attribute.MOVEMENT_SPEED);
      double targetSpeed = Math.min(0.35, 0.3 + polity.tier().level() * 0.01);
      if (spd != null && spd.getBaseValue() < targetSpeed) {
         spd.setBaseValue(targetSpeed);
      }
   }

   private static void buffGolem(IronGolem golem) {
      AttributeInstance maxHp = golem.getAttribute(Attribute.MAX_HEALTH);
      if (maxHp != null && maxHp.getBaseValue() < 120.0) {
         maxHp.setBaseValue(120.0);
         golem.setHealth(120.0);
      }
   }

   private static boolean isIndoors(World world, Location loc) {
      if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
         return false;
      }

      Block head = world.getBlockAt(loc.getBlockX(), loc.getBlockY() + 2, loc.getBlockZ());
      Block feet = world.getBlockAt(loc.getBlockX(), loc.getBlockY() + 1, loc.getBlockZ());
      return !head.getType().isAir() || !feet.getType().isAir();
   }

   public enum GuardForgeChoice {
      NONE,
      IRON,
      COINS
   }
}
