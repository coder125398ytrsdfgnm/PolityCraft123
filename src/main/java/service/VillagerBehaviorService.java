package dev.politycraft.service;

import com.destroystokyo.paper.entity.Pathfinder;
import com.destroystokyo.paper.entity.Pathfinder.PathResult;
import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BlockTask;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.BuildJob;
import dev.politycraft.model.CitizenTrait;
import dev.politycraft.model.ContainerRole;
import dev.politycraft.model.HomeRecord;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.OffenseType;
import dev.politycraft.model.Polity;
import dev.politycraft.model.PolityContainer;
import dev.politycraft.model.PolitySign;
import dev.politycraft.model.RoadStandard;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.SettlementState;
import dev.politycraft.model.SignRole;
import dev.politycraft.model.StructureKind;
import dev.politycraft.model.TaskState;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.ChunkSnapshot;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.Bisected.Half;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Bed.Part;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.entity.Villager;
import org.bukkit.entity.ZombieVillager;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

public final class VillagerBehaviorService {
   private static final Map<String, VillagerBehaviorService.CachedChunkSnapshot> SHARED_CHUNK_SNAPSHOTS = new ConcurrentHashMap<>();
   private final JavaPlugin plugin;
   private final PolityRegistry registry;
   private final RoleService roles;
   private final StorageService storage;
   private final ConstructionService construction;
   private final ExpansionService expansion;
   private final WantedLedger wanted;
   private final RelationsLedger relations;
   private final LeadershipLedger leadership;
   private final SettlementLedger settlements;
   private JailService jail;
   private PoliticsService politics;
   private CrimeResponse crimeResponse;
   private SignBoardService signBoard;
   private AvatarService avatars;
   private EconomyService economy;
   private CourierService couriers;
   private WarfareService warfare;
   private VanillaVillageScanner vanillaScanner;
   private RoleAllocator roleAllocator;
   private ChainOfCommandService chainOfCommand;
   private final Map<UUID, VillagerBehaviorService.WorkerState> states = new HashMap<>();
   private final Map<UUID, Location> postAnchors = new HashMap<>();
   private final Map<UUID, Location> bedReservations = new HashMap<>();
   private final Map<Long, Long> lastAutoExpandAt = new HashMap<>();
   private final Map<Long, List<Location>> protestSigns = new HashMap<>();
   private final Map<Long, List<Location>> strikeSigns = new HashMap<>();
   private final NpcCrimeDirector crimeDirector;
   private final Map<UUID, UUID> lastDamagedByPlayerId = new HashMap<>();
   private final Map<UUID, Long> lastDamagedByPlayerAt = new HashMap<>();
   private final Map<UUID, UUID> lastDamagedByEntityId = new HashMap<>();
   private final Map<UUID, Long> lastDamagedByEntityAt = new HashMap<>();
   private final Map<Long, VillagerBehaviorService.ThreatAlarm> activeThreatAlarms = new HashMap<>();
   private final Map<String, VillagerBehaviorService.CachedPatrolRoutes> patrolRouteCache = new HashMap<>();
   private final Map<UUID, Map<String, Long>> recentCropVisited = new HashMap<>();
   private final Map<String, VillagerBehaviorService.CachedBlock> nearbyBlockCache = new HashMap<>();
   private final Map<Long, VillagerBehaviorService.CachedLocList> cachedBedsByPolity = new HashMap<>();
   private final Map<Long, VillagerBehaviorService.CachedLocList> cachedLogsByPolity = new HashMap<>();
   private final Map<Long, VillagerBehaviorService.CachedLocList> cachedMinesByPolity = new HashMap<>();
   private final Map<Long, Long> nextSaplingPlantAt = new HashMap<>();
   private final Map<Long, VillagerBehaviorService.CachedBlock> activeTownFireCache = new HashMap<>();
   private final List<VillagerBehaviorService.RescueBlockRecord> rescueBlocks = new ArrayList<>();
   private long tick;

   public VillagerBehaviorService(
      JavaPlugin plugin,
      PolityRegistry registry,
      RoleService roles,
      StorageService storage,
      ConstructionService construction,
      ExpansionService expansion,
      WantedLedger wanted,
      RelationsLedger relations,
      LeadershipLedger leadership,
      SettlementLedger settlements
   ) {
      this.plugin = plugin;
      this.registry = registry;
      this.roles = roles;
      this.storage = storage;
      this.construction = construction;
      this.expansion = expansion;
      this.wanted = wanted;
      this.relations = relations;
      this.leadership = leadership;
      this.settlements = settlements;
      this.crimeDirector = new NpcCrimeDirector(plugin, registry, roles, storage, construction, settlements);
   }

   public static boolean shouldEscapeEnclosedPit(int feetY, int groundY, boolean enclosed) {
      return enclosed && feetY < groundY - 1;
   }

   public static boolean shouldRespondToMonster(boolean directlyTargetingCitizen, double distanceSquared) {
      return directlyTargetingCitizen && distanceSquared <= 100.0;
   }

   private boolean isNightWatch(Villager villager, List<Villager> residents, RoleType role, long polityId) {
      Villager watch = null;

      for (Villager candidate : residents) {
         if (!candidate.isDead()
            && candidate.isAdult()
            && this.roles.hasRole(candidate, role, polityId)
            && (watch == null || candidate.getUniqueId().compareTo(watch.getUniqueId()) < 0)) {
            watch = candidate;
         }
      }

      return watch == null || watch.getUniqueId().equals(villager.getUniqueId());
   }

   public void wire(JailService jail, PoliticsService politics, CrimeResponse crimeResponse, SignBoardService signBoard) {
      this.jail = jail;
      this.politics = politics;
      this.crimeResponse = crimeResponse;
      this.signBoard = signBoard;
      this.crimeDirector.setCrimeResponse(crimeResponse);
      this.crimeDirector.setJail(jail);
   }

   public void wireV6(AvatarService avatars, EconomyService economy) {
      this.avatars = avatars;
      this.economy = economy;
      this.crimeDirector.setEconomy(economy);
   }

   public void setCouriers(CourierService couriers) {
      this.couriers = couriers;
   }

   public void setWarfare(WarfareService warfare) {
      this.warfare = warfare;
   }

   public void setVanillaScanner(VanillaVillageScanner vanillaScanner) {
      this.vanillaScanner = vanillaScanner;
      this.crimeDirector.setVanillaScanner(vanillaScanner);
   }

   public void setCrimeStore(PolityStore store) {
      this.crimeDirector.setStore(store);
   }

   public void setChainOfCommand(ChainOfCommandService chainOfCommand) {
      this.chainOfCommand = chainOfCommand;
   }

   public void setRoleAllocator(RoleAllocator roleAllocator) {
      this.roleAllocator = roleAllocator;
   }

   public void recordVillagerAttacked(UUID villagerId, UUID attackerId) {
      if (villagerId != null && attackerId != null) {
         long now = System.currentTimeMillis();
         this.lastDamagedByPlayerId.put(villagerId, attackerId);
         this.lastDamagedByPlayerAt.put(villagerId, now);
      }
   }

   public void recordVillagerAttackedEntity(UUID villagerId, UUID attackerId) {
      if (villagerId != null && attackerId != null) {
         long now = System.currentTimeMillis();
         this.lastDamagedByEntityId.put(villagerId, attackerId);
         this.lastDamagedByEntityAt.put(villagerId, now);
      }
   }

   public void cleanupDisplays() {
      this.cleanupExpiredRescueBlocks(System.currentTimeMillis(), true);
      if (this.avatars != null) {
         this.avatars.cleanupAll();
      }
   }

   public void setTemporaryActivity(UUID villagerId, String detail, long durationMs) {
      if (villagerId != null && detail != null && !detail.isBlank() && durationMs > 0L) {
         VillagerBehaviorService.WorkerState ws = this.states.computeIfAbsent(villagerId, k -> new VillagerBehaviorService.WorkerState());
         ws.temporaryDetail = detail;
         ws.temporaryDetailUntil = System.currentTimeMillis() + durationMs;
      }
   }

   public String describeTask(UUID villagerId) {
      VillagerBehaviorService.WorkerState ws = this.states.get(villagerId);
      if (ws == null) {
         return "IDLE";
      } else {
         long now = System.currentTimeMillis();
         if (ws.temporaryDetail != null && !ws.temporaryDetail.isBlank() && now < ws.temporaryDetailUntil) {
            return "FAMILY(" + ws.temporaryDetail + ")";
         } else {
            return ws.detail != null && !ws.detail.isBlank() ? ws.state.name() + "(" + ws.detail + ")" : ws.state.name();
         }
      }
   }

   public String debugState(UUID villagerId) {
      VillagerBehaviorService.WorkerState ws = this.states.get(villagerId);
      return ws == null
         ? "no state"
         : ws.state.name()
            + " | detail="
            + (ws.detail == null ? "null" : ws.detail)
            + " | target="
            + (ws.target == null ? "null" : ws.target.getBlockX() + "," + ws.target.getBlockY() + "," + ws.target.getBlockZ())
            + " | stagnant="
            + ws.stagnantTicks
            + " | stuck="
            + ws.stuckNearAnchorTicks
            + " | spin="
            + Math.round(ws.spinAccumDeg)
            + " | badTargets="
            + (ws.badTargets == null ? 0 : ws.badTargets.size())
            + " | carrying="
            + ws.carryingResource;
   }

   public void reportThreatAlarm(long polityId, LivingEntity threat) {
      if (polityId > 0L && threat != null && !threat.isDead() && threat.getWorld() != null) {
         long now = System.currentTimeMillis();
         this.activeThreatAlarms.put(polityId, new VillagerBehaviorService.ThreatAlarm(threat.getUniqueId(), threat.getLocation().clone(), now + 10000L));
      }
   }

   public void syncAvatarPositions() {
      if (this.avatars != null && this.avatars.enabled()) {
         this.avatars.syncPositionsOnly();
      }
   }

   public void syncAvatars() {
      if (this.avatars != null && this.avatars.enabled()) {
         Map<UUID, Map<Long, List<Villager>>> byWorld = new HashMap<>();

         for (Polity polity : this.registry.all()) {
            if (this.politics == null || !this.politics.isRuined(polity.id())) {
               World world = this.plugin.getServer().getWorld(polity.worldId());
               if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
                  Map<Long, List<Villager>> byPolity = byWorld.computeIfAbsent(world.getUID(), k -> {
                     Map<Long, List<Villager>> map = new HashMap<>();

                     for (Villager v : world.getEntitiesByClass(Villager.class)) {
                        if (!v.isDead()) {
                           this.roles.polityOf(v).ifPresent(pid -> map.computeIfAbsent(pid, id -> new ArrayList<>()).add(v));
                        }
                     }

                     return map;
                  });
                  List<Villager> villagers = byPolity.get(polity.id());
                  if (villagers != null && !villagers.isEmpty()) {
                     boolean night = NightRules.isNight(world.getTime());
                     boolean protesting = !night && this.politics != null && this.politics.isProtesting(polity.id());
                     Leadership lead = this.leadership.get(polity);
                     UUID leaderId = lead.leaderId();
                     int smithyTier = Math.max(
                        this.construction.buildingTier(polity.id(), "smithy"), this.construction.buildingTier(polity.id(), "blacksmith-yard")
                     );

                     for (Villager villager : villagers) {
                        RoleType role = this.roles.roleOf(villager).orElse(null);
                        if (role != null) {
                           boolean isLeader = leaderId != null && villager.getUniqueId().equals(leaderId);
                           boolean jailed = this.jail != null && this.jail.isVillagerJailed(villager.getUniqueId());
                           boolean villagerProtesting = protesting && !isLeader && role != RoleType.MILITIA && role != RoleType.HORSE_GUARD && !jailed;
                           VillagerBehaviorService.WorkerState ws = this.states.get(villager.getUniqueId());
                           String carrying = ws != null && ws.carryingResource != null
                              ? ws.carryingResource
                              : (role == RoleType.COURIER && this.couriers != null ? this.couriers.carryingResourceOf(villager) : null);
                           int tierArg = role != RoleType.MILITIA && role != RoleType.HORSE_GUARD ? 0 : smithyTier;
                           this.avatars.sync(villager, role, polity, carrying, isLeader, lead.leaderName(), night, tierArg, villagerProtesting, jailed);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public void tick() {
      this.tick++;
      long now = System.currentTimeMillis();
      if (this.tick % 25L == 0L && this.nearbyBlockCache.size() > 256) {
         this.nearbyBlockCache.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now);
      }

      for (Polity polity : this.registry.all()) {
         if (this.politics != null && this.politics.isRuined(polity.id())) {
            this.clearProtestSigns(polity);
            this.clearStrikeSigns(polity);
         } else {
            World world = this.plugin.getServer().getWorld(polity.worldId());
            if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
               Location center = safeGroundAt(world, (polity.centerChunkX() << 4) + 8, (polity.centerChunkZ() << 4) + 8);
               double snapshotRadius = Math.max(96.0, polity.radiusChunks() * 16.0 + 48.0);
               VillagerBehaviorService.WorldSnapshot snapshot = this.buildWorldSnapshot(world, center, snapshotRadius);
               List<Villager> polityVillagers = snapshot.villagersByPolity().getOrDefault(polity.id(), List.of());
               List<IronGolem> polityGolems = snapshot.golemsByPolity().getOrDefault(polity.id(), List.of());
               long tod = world.getTime();
               boolean dusk = NightRules.isDusk(tod);
               boolean night = NightRules.isNight(tod);
               boolean sleepTime = NightRules.isSleepableTime(tod, world.isThundering());
               boolean rioting = this.politics != null && this.politics.isRioting(polity.id());
               boolean protesting = !rioting && !night && this.politics != null && this.politics.isProtesting(polity.id());
               boolean celebrating = !rioting && !protesting && !night && this.politics != null && this.politics.isCelebrating(polity.id());
               boolean crackdown = !rioting && this.politics != null && this.politics.isCrackdownActive(polity.id());
               this.syncProtestSigns(polity, world, protesting && !crackdown);
               boolean striking = !rioting && !night && this.politics != null && this.politics.isOnStrike(polity.id());
               this.syncStrikeSigns(polity, world, striking);
               if (this.politics != null && (protesting || celebrating)) {
                  Location rally = this.politics.protestRallySpot(polity, world);
                  int gathered = 0;
                  int eligible = 0;

                  for (Villager v : polityVillagers) {
                     if (!v.isDead() && v.isAdult()) {
                        RoleType vr = this.roles.roleOf(v).orElse(null);
                        if (vr != RoleType.MILITIA && vr != RoleType.HORSE_GUARD && (!celebrating || vr != RoleType.BUILDER)) {
                           eligible++;
                           if (v.getWorld().equals(rally.getWorld()) && v.getLocation().distanceSquared(rally) <= 100.0) {
                              gathered++;
                           }
                        }
                     }
                  }

                  if (protesting && !crackdown) {
                     this.politics.announceProtestIfReady(polity, world, rally, gathered, eligible);
                     if (this.tick % 3L == 0L && gathered > 0) {
                        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, rally.clone().add(0.0, 1.5, 0.0), 3, 0.4, 2.8, 0.4, 0.03);
                        world.spawnParticle(Particle.ANGRY_VILLAGER, rally.clone().add(0.0, 2.4, 0.0), 2, 0.8, 0.6, 0.8, 0.0);
                     }
                  } else if (celebrating) {
                     this.politics.announceCelebrationIfReady(polity, world, rally, gathered, eligible);
                  }
               }

               if (this.tick % 20L == 0L) {
                  this.applyApothecaryHealing(polity, world, polityVillagers, now);
               }

               for (IronGolem golem : polityGolems) {
                  if (!golem.isDead()) {
                     VillagerBehaviorService.WorkerState gws = this.states.computeIfAbsent(golem.getUniqueId(), k -> new VillagerBehaviorService.WorkerState());
                     if (!this.rescueHazardAndStuck(golem, center, gws, true)) {
                        this.runGolemGuard(golem, polity, world, center, night, crackdown, snapshot, gws, now);
                     }
                  }
               }

               Leadership lead = this.leadership.get(polity);
               UUID leaderId = lead.leaderId();
               Villager leaderEntity = null;
               List<Villager> nonMilitiaCitizens = new ArrayList<>();
               int smithyTier = Math.max(this.construction.buildingTier(polity.id(), "smithy"), this.construction.buildingTier(polity.id(), "blacksmith-yard"));

               for (Villager villager : polityVillagers) {
                  VillagerBehaviorService.WorkerState ws = this.states.computeIfAbsent(villager.getUniqueId(), k -> new VillagerBehaviorService.WorkerState());
                  if (!night && (ws.bedFailures != 0 || ws.bedKey != null || ws.bedDeadline != 0L)) {
                     ws.bedFailures = 0;
                     ws.bedKey = null;
                     ws.bedDeadline = 0L;
                  }

                  this.resetLegacySpeedBoost(villager);
                  if (!villager.isAdult()) {
                     if (this.roles.roleOf(villager).isPresent()) {
                        this.roles.clearRoleOnly(villager, polity.id());
                     }

                     if (villager.getVehicle() != null) {
                        villager.leaveVehicle();
                     }

                     if (this.avatars != null) {
                        String sig = "CHILD:" + night;
                        if (!sig.equals(ws.lastAvatarSig) || (this.tick + (villager.getUniqueId().hashCode() & 3)) % 3L == 0L) {
                           this.avatars.sync(villager, null, polity, null, false, lead.leaderName(), night, 0, false, false);
                           ws.lastAvatarSig = sig;
                        }
                     }

                     if (!this.rescueHazardAndStuck(villager, center, ws, true)) {
                        this.runChild(
                           villager,
                           polity,
                           world,
                           center,
                           sleepTime,
                           rioting || this.warfare != null && this.warfare.isAtWarAny(polity.id()),
                           celebrating,
                           polityVillagers,
                           polityGolems,
                           ws,
                           now
                        );
                     }
                  } else {
                     RoleType role = this.roles.roleOf(villager).orElse(null);
                     if (role == null) {
                        this.roles.assign(villager, RoleType.HAULER, polity.id());
                        role = RoleType.HAULER;
                     }

                     boolean isLeader = leaderId != null && villager.getUniqueId().equals(leaderId);
                     if (isLeader) {
                        leaderEntity = villager;
                     }

                     boolean jailed = this.jail != null && this.jail.isVillagerJailed(villager.getUniqueId());
                     if (!jailed && (this.tick & 3L) == 0L) {
                        this.suppressVanillaBrainDrift(villager, night);
                     }

                     boolean villagerProtesting = protesting && !isLeader && role != RoleType.MILITIA && role != RoleType.HORSE_GUARD && !jailed;
                     boolean villagerStriking = !isLeader
                        && role != RoleType.MILITIA
                        && role != RoleType.HORSE_GUARD
                        && !jailed
                        && this.politics != null
                        && this.politics.isRoleOnStrike(polity.id(), role)
                        && !this.foodCrewExempt(polity, role);
                     boolean recentlyAttacked = now - this.lastDamagedByPlayerAt.getOrDefault(villager.getUniqueId(), 0L) <= 12000L
                        || now - this.lastDamagedByEntityAt.getOrDefault(villager.getUniqueId(), 0L) <= 10000L;
                     boolean guardEmergency = (role == RoleType.MILITIA || role == RoleType.HORSE_GUARD)
                        && (rioting || this.warfare != null && this.warfare.isAtWarAny(polity.id()));
                     if (jailed) {
                        if (villager.isSleeping()) {
                           villager.wakeup();
                        }

                        this.bedReservations.remove(villager.getUniqueId());
                        villager.setSilent(true);
                        ws.state = TaskState.IDLE;
                        ws.detail = "JAILED";
                     } else if (this.crimeDirector.isParticipant(polity.id(), villager.getUniqueId())) {
                        if (villager.isSleeping()) {
                           villager.wakeup();
                        }

                        ws.state = TaskState.IDLE;
                        ws.detail = "Crime";
                     } else {
                        if (sleepTime && villager.isSleeping()) {
                           if (!recentlyAttacked && !guardEmergency) {
                              if (villager.getPathfinder().hasPath()) {
                                 villager.getPathfinder().stopPathfinding();
                              }

                              Vector vel = villager.getVelocity();
                              if (Math.abs(vel.getX()) > 0.01 || Math.abs(vel.getZ()) > 0.01) {
                                 villager.setVelocity(new Vector(0.0, vel.getY(), 0.0));
                              }

                              if (this.tick % 12L == 0L) {
                                 closeHouseDoors(world, villager.getLocation(), 5, villager.getUniqueId());
                              }

                              villager.setSilent(true);
                              ws.state = TaskState.SLEEPING;
                              ws.detail = "Sleeping";
                              ws.stagnantTicks = 0;
                              ws.bedKey = null;
                              ws.bedDeadline = 0L;
                              continue;
                           }

                           villager.wakeup();
                           this.bedReservations.remove(villager.getUniqueId());
                        }

                        if (sleepTime
                           && villager.getPose() == Pose.SLEEPING
                           && !villager.isSleeping()
                           && !recentlyAttacked
                           && !rioting
                           && !guardEmergency
                           && role != RoleType.MILITIA
                           && role != RoleType.HORSE_GUARD) {
                           if (villager.getPathfinder().hasPath()) {
                              villager.getPathfinder().stopPathfinding();
                           }

                           Vector vel = villager.getVelocity();
                           if (Math.abs(vel.getX()) > 0.01 || Math.abs(vel.getZ()) > 0.01) {
                              villager.setVelocity(new Vector(0.0, vel.getY(), 0.0));
                           }

                           villager.setSilent(true);
                           ws.state = TaskState.SLEEPING;
                           ws.detail = "Sleeping (Ground)";
                           ws.stagnantTicks = 0;
                           if (this.tick % 5L == 0L) {
                              villager.setPose(Pose.STANDING, false);
                           }
                        } else {
                           String carrying = ws.carryingResource != null
                              ? ws.carryingResource
                              : (role == RoleType.COURIER && this.couriers != null ? this.couriers.carryingResourceOf(villager) : null);
                           if (this.avatars != null) {
                              int tierArg = role != RoleType.MILITIA && role != RoleType.HORSE_GUARD ? 0 : smithyTier;
                              String sig = role.name()
                                 + ":"
                                 + carrying
                                 + ":"
                                 + isLeader
                                 + ":"
                                 + night
                                 + ":"
                                 + tierArg
                                 + ":"
                                 + villagerProtesting
                                 + ":"
                                 + villagerStriking
                                 + ":"
                                 + jailed;
                              if (!sig.equals(ws.lastAvatarSig) || (this.tick + (villager.getUniqueId().hashCode() & 3)) % 3L == 0L) {
                                 this.avatars.sync(
                                    villager, role, polity, carrying, isLeader, lead.leaderName(), night, tierArg, villagerProtesting || villagerStriking, jailed
                                 );
                                 ws.lastAvatarSig = sig;
                              }
                           }

                           Mob mover = villager;
                           if (role == RoleType.HORSE_GUARD && villager.getVehicle() instanceof Horse mountedHorse && !mountedHorse.isDead()) {
                              mover = mountedHorse;
                           }

                           Location rescueTarget = ws.target != null && ws.target.getWorld() != null && ws.target.getWorld().equals(world) ? ws.target : center;
                           if (villager.isSleeping()
                              || !this.rescueHazardAndStuck(mover, rescueTarget, ws, role != RoleType.COURIER && ws.expeditionResource == null)) {
                              Long recentlyHitAt = this.lastDamagedByPlayerAt.get(villager.getUniqueId());
                              boolean loudAllowed = ws.state == TaskState.COMBAT || recentlyHitAt != null && now - recentlyHitAt <= 5000L;
                              villager.setSilent(!loudAllowed);
                              if (!sleepTime && villager.isSleeping()) {
                                 villager.wakeup();
                                 this.bedReservations.remove(villager.getUniqueId());
                              }

                              if (villager.getPose() == Pose.SLEEPING
                                 && !villager.isSleeping()
                                 && (!sleepTime || recentlyAttacked || role == RoleType.MILITIA || role == RoleType.HORSE_GUARD)) {
                                 villager.setPose(Pose.STANDING, false);
                              }

                              if (role == RoleType.HORSE_GUARD) {
                                 boolean mounted = villager.getVehicle() instanceof Horse current && !current.isDead();
                                 if (!mounted && this.roleAllocator != null && this.plugin.getConfig().getBoolean("crime.horse-guard-enabled", true)) {
                                    this.roleAllocator.ensureMountedWarhorse(polity, world, villager, smithyTier);
                                    mounted = villager.getVehicle() instanceof Horse current && !current.isDead();
                                 }

                                 if (mounted) {
                                    this.runHorseGuard(villager, polity, world, center, night, rioting, crackdown, polityVillagers, snapshot, ws, now);
                                 } else {
                                    this.roles.assign(villager, RoleType.MILITIA, polity.id());
                                    this.runMilitia(villager, polity, world, center, night, rioting, crackdown, polityVillagers, snapshot, ws, now);
                                 }
                              } else if (role == RoleType.MILITIA) {
                                 this.runMilitia(villager, polity, world, center, night, rioting, crackdown, polityVillagers, snapshot, ws, now);
                              } else if (!this.runSelfDefense(villager, polity, world, center, night, polityVillagers, polityGolems, snapshot, ws, now)) {
                                 if (villagerProtesting) {
                                    this.runProtester(villager, polity, world, center, crackdown, ws);
                                 } else if (celebrating && role != RoleType.BUILDER && !villagerStriking) {
                                    this.runCelebrant(villager, polity, world, center, isLeader || role == RoleType.MAGISTRATE, ws);
                                 } else if (role == RoleType.COURIER) {
                                    if (sleepTime) {
                                       this.runSleep(villager, polity, world, center, ws);
                                    } else if (this.couriers != null && this.couriers.isBusy(villager)) {
                                       ws.state = TaskState.CARRY_TO_STORAGE;
                                       ws.detail = "Caravan";
                                    } else {
                                       this.runCourierIdle(villager, polity, world, center, ws);
                                    }
                                 } else {
                                    if (!isLeader) {
                                       nonMilitiaCitizens.add(villager);
                                    }

                                    if (rioting) {
                                       if (villager.isSleeping()) {
                                          villager.wakeup();
                                          this.bedReservations.remove(villager.getUniqueId());
                                       }

                                       if (isLeader) {
                                          this.runLeaderRoutine(villager, polity, world, center, ws, now);
                                       } else {
                                          this.runRioter(villager, polity, world, center, ws, now);
                                       }
                                    } else {
                                       boolean isWantedNpc = this.crimeResponse != null && this.crimeResponse.isWantedVillager(villager.getUniqueId())
                                          || this.roles.isFugitive(villager);
                                       if (isWantedNpc && !night) {
                                          if (villager.isSleeping()) {
                                             villager.wakeup();
                                             this.bedReservations.remove(villager.getUniqueId());
                                          }

                                          this.runCriminalVillager(villager, polity, world, center, polityVillagers, ws, now);
                                       } else if (sleepTime) {
                                          this.runSleep(villager, polity, world, center, ws);
                                       } else if (dusk && role != RoleType.BUILDER) {
                                          Location gathering = this.eveningGatheringSpot(world, polity, center);
                                          Location seatSpot;
                                          if (ws.assemblySpot != null && ws.assemblySpotUntil > now && world.equals(ws.assemblySpot.getWorld())) {
                                             seatSpot = ws.assemblySpot;
                                          } else {
                                             seatSpot = this.radialSpreadSpot(villager, world, gathering, 1.8, 5.2);
                                             ws.assemblySpot = seatSpot;
                                             ws.assemblySpotUntil = now + 8000L;
                                          }

                                          ws.state = TaskState.ASSEMBLY;
                                          ws.detail = "Evening Gathering";
                                          if (villager.getLocation().distanceSquared(seatSpot) > 9.0) {
                                             this.driveMove(villager, seatSpot, 0.5, ws);
                                          } else {
                                             this.holdStation(villager, gathering);
                                             if (this.tick % 8L == 0L) {
                                                this.swing(villager);
                                                world.spawnParticle(
                                                   Particle.HAPPY_VILLAGER, villager.getEyeLocation().add(0.0, 0.35, 0.0), 2, 0.2, 0.1, 0.2, 0.0
                                                );
                                             }

                                             if (this.tick % 20L == 0L && this.roles.grudgeLevel(villager) > 0) {
                                                this.roles.addGrudge(villager, -1);
                                             }

                                             if (role == RoleType.MAGISTRATE && this.tick % 45L == 0L) {
                                                world.playSound(villager.getLocation(), Sound.BLOCK_BELL_USE, 0.45F, 1.15F);
                                             }
                                          }
                                       } else if (!isLeader && role != RoleType.MAGISTRATE) {
                                          if (this.politics != null && this.politics.isRoleOnStrike(polity.id(), role) && !this.foodCrewExempt(polity, role)) {
                                             this.runStriker(villager, polity, world, center, ws, now);
                                          } else {
                                             switch (role) {
                                                case BUILDER:
                                                   this.runBuilder(villager, polity, world, center, ws, now);
                                                   break;
                                                case LUMBERJACK:
                                                   this.runLumberjack(villager, polity, world, center, ws, now);
                                                   break;
                                                case MINER:
                                                   this.runMiner(villager, polity, world, center, ws, now);
                                                   break;
                                                case FARMER:
                                                   this.runFarmer(villager, polity, world, center, ws, now);
                                                   break;
                                                case SMITH:
                                                   this.runSmith(villager, polity, world, center, ws, now);
                                                   break;
                                                case HAULER:
                                                   this.runHauler(villager, polity, world, center, ws);
                                                   break;
                                                default:
                                                   this.runBuilder(villager, polity, world, center, ws, now);
                                             }
                                          }
                                       } else {
                                          this.runLeaderRoutine(villager, polity, world, center, ws, now);
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }

               this.maybeTriggerNpcCrime(polity, world, center, nonMilitiaCitizens, now, !night && !rioting && !celebrating);

               if (leaderEntity != null && !leaderEntity.isDead()) {
                  if (this.politics != null && this.tick % 12L == 0L) {
                     this.politics.ensureLeaderBodyguard(polity, world, leaderEntity);
                  }

                  this.shadowLeaderWithBodyguard(polity, world, leaderEntity, crackdown, polityGolems, polityVillagers);
               }
            }
         }
      }

      if (this.tick % 10L == 0L) {
         this.cleanupExpiredRescueBlocks(now, false);
      }

      if (this.tick % 60L == 0L) {
         if (this.avatars != null) {
            this.avatars.pruneOrphans();
         }

         this.postAnchors.keySet().removeIf(id -> this.plugin.getServer().getEntity(id) == null);
         this.bedReservations.keySet().removeIf(id -> this.plugin.getServer().getEntity(id) == null);
         long expire = now - 20000L;
         this.lastDamagedByPlayerAt.entrySet().removeIf(e -> e.getValue() < expire);
         this.lastDamagedByPlayerId.keySet().removeIf(id -> !this.lastDamagedByPlayerAt.containsKey(id));
         this.lastDamagedByEntityAt.entrySet().removeIf(e -> e.getValue() < expire);
         this.lastDamagedByEntityId.keySet().removeIf(id -> !this.lastDamagedByEntityAt.containsKey(id));
         this.activeThreatAlarms.entrySet().removeIf(e -> now >= e.getValue().expiresAt);
         this.patrolRouteCache.entrySet().removeIf(e -> now >= e.getValue().expiresAt);
         this.recentCropVisited.entrySet().removeIf(e -> {
            e.getValue().entrySet().removeIf(c -> now >= c.getValue());
            return e.getValue().isEmpty() || this.plugin.getServer().getEntity(e.getKey()) == null;
         });
      }

      if (this.tick % 160L == 0L && this.states.size() > 512) {
         this.states.keySet().removeIf(id -> this.plugin.getServer().getEntity(id) == null);
      }
   }

   private VillagerBehaviorService.WorldSnapshot buildWorldSnapshot(World world, Location center, double radius) {
      Map<Long, List<Villager>> villagers = new HashMap<>();
      Map<Long, List<IronGolem>> golems = new HashMap<>();
      List<LivingEntity> threats = new ArrayList<>();

      for (Entity e : world.getNearbyEntities(center, radius, Math.max(64.0, radius * 0.6), radius)) {
         if (e instanceof ZombieVillager zv) {
            if (this.roles.polityOf(zv).isPresent() || this.roles.roleOf(zv).isPresent()) {
               this.roles.clearInfected(zv);
            }

            if (!zv.isDead()) {
               threats.add(zv);
            }
         } else if (e instanceof Villager v) {
            if (!v.isDead()) {
               long pid = this.roles.polityOf(v).orElse(-1L);
               if (pid > 0L) {
                  villagers.computeIfAbsent(pid, k -> new ArrayList<>()).add(v);
                  RoleType role = this.roles.roleOf(v).orElse(null);
                  if (role == RoleType.MILITIA
                     || role == RoleType.HORSE_GUARD
                     || this.roles.isFugitive(v)
                     || this.crimeResponse != null && this.crimeResponse.isWantedVillager(v.getUniqueId())) {
                     threats.add(v);
                  }
               }
            }
         } else if (e instanceof IronGolem g) {
            if (!g.isDead()) {
               long pid = this.roles.polityOf(g).orElse(-1L);
               if (pid > 0L && this.roles.hasRole(g, RoleType.GUARD, pid)) {
                  golems.computeIfAbsent(pid, k -> new ArrayList<>()).add(g);
                  threats.add(g);
               }
            }
         } else if (e instanceof Monster m && !m.isDead()) {
            threats.add(m);
         } else if (e instanceof Player p && !p.isDead() && p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR) {
            threats.add(p);
         }
      }

      return new VillagerBehaviorService.WorldSnapshot(villagers, golems, threats);
   }

   private void suppressVanillaBrainDrift(Villager v, boolean night) {
      if (v.getMemory(MemoryKey.JOB_SITE) != null) {
         v.setMemory(MemoryKey.JOB_SITE, null);
      }

      if (v.getMemory(MemoryKey.MEETING_POINT) != null) {
         v.setMemory(MemoryKey.MEETING_POINT, null);
      }

      if (v.getMemory(MemoryKey.POTENTIAL_JOB_SITE) != null) {
         v.setMemory(MemoryKey.POTENTIAL_JOB_SITE, null);
      }

      if (v.getMemory(MemoryKey.CANT_REACH_WALK_TARGET_SINCE) != null) {
         v.setMemory(MemoryKey.CANT_REACH_WALK_TARGET_SINCE, null);
      }

      if (!night && v.getMemory(MemoryKey.HOME) != null) {
         v.setMemory(MemoryKey.HOME, null);
      }
   }

   private void driveMove(Mob mob, Location dest, double speed, VillagerBehaviorService.WorkerState ws) {
      if (dest != null && dest.getWorld() != null && dest.getWorld().equals(mob.getWorld())) {
         if (dest.getWorld().isChunkLoaded(dest.getBlockX() >> 4, dest.getBlockZ() >> 4)) {
            long nowMs = System.currentTimeMillis();
            boolean combatChase = ws.state == TaskState.COMBAT;
            if (!combatChase && isBadTarget(ws, dest, nowMs)) {
               ws.moveFailCount = 0;
               ws.lastBestDistSq = Double.MAX_VALUE;
               ws.lastPathDest = null;
               ws.activeWaypoint = null;
               ws.waypointUntil = 0L;
               ws.target = null;
               ws.phaseUntil = 0L;
               ws.nextScanAt = nowMs + 800L;
               this.holdStation(mob, mob.getLocation());
            } else {
               Location cur = mob.getLocation();
               double distSq = cur.distanceSquared(dest);
               if (distSq <= 2.25) {
                  ws.stagnantTicks = 0;
                  ws.stuckNearAnchorTicks = 0;
                  ws.spinAccumDeg = 0.0F;
                  ws.recoveryCount = 0;
                  ws.moveFailCount = 0;
                  ws.descentRetries = 0;
                  ws.lastBestDistSq = Double.MAX_VALUE;
                  ws.activeWaypoint = null;
                  ws.waypointUntil = 0L;
                  this.holdStation(mob, dest);
               } else {
                  double goalDeltaSq = combatChase ? 16.0 : 12.25;
                  boolean goalChanged = ws.lastPathDest == null
                     || !ws.lastPathDest.getWorld().equals(dest.getWorld())
                     || ws.lastPathDest.distanceSquared(dest) > goalDeltaSq;
                  if (goalChanged) {
                     ws.lastPathDest = dest.clone();
                     ws.lastBestDistSq = distSq;
                     ws.activeWaypoint = null;
                     ws.waypointUntil = 0L;
                     ws.moveFailCount = 0;
                     ws.descentRetries = 0;
                  } else if (distSq + 1.0 < ws.lastBestDistSq) {
                     ws.lastBestDistSq = distSq;
                     ws.moveFailCount = 0;
                  }

                  boolean hasActivePath = mob.getPathfinder().hasPath();
                  if (ws.activeWaypoint != null) {
                     if (combatChase && hasLineOfSight(mob, dest)) {
                        ws.activeWaypoint = null;
                        ws.waypointUntil = 0L;
                     } else {
                        double wpDistSq = cur.distanceSquared(ws.activeWaypoint);
                        if (!goalChanged && hasActivePath && wpDistSq > 4.0 && nowMs < ws.waypointUntil) {
                           return;
                        }

                        if (wpDistSq <= 4.0 || nowMs >= ws.waypointUntil || !hasActivePath) {
                           ws.activeWaypoint = null;
                           ws.waypointUntil = 0L;
                        }
                     }
                  }

                  if (goalChanged || !hasActivePath || combatChase && nowMs >= ws.nextRepathAt) {
                     if (goalChanged || nowMs >= ws.nextRepathAt || !hasActivePath) {
                        openAdjacentDoorways(mob.getWorld(), cur);
                        ws.nextRepathAt = nowMs + (combatChase ? 900L : 1600L);
                        double dyAbs = Math.abs(dest.getY() - cur.getY());
                        double horizSq = Math.pow(dest.getX() - cur.getX(), 2.0) + Math.pow(dest.getZ() - cur.getZ(), 2.0);
                        boolean verySteep = dyAbs >= (combatChase ? 9.0 : 6.0) && horizSq >= 25.0;
                        if (!verySteep) {
                           boolean accepted = mob.getPathfinder().moveTo(dest, speed);
                           if (accepted) {
                              ws.activeWaypoint = null;
                              ws.waypointUntil = 0L;
                              ws.lastBestDistSq = Math.min(ws.lastBestDistSq, distSq);
                              if (mob.getPathfinder().hasPath() && (combatChase || pathEndsNear(mob.getPathfinder(), dest))) {
                                 ws.moveFailCount = 0;
                                 return;
                              }

                              ws.nextRepathAt = nowMs + (combatChase ? 800L : 900L);
                              ws.moveFailCount++;
                           }
                        }

                        Location step = null;
                        if (nowMs >= ws.nextContourAt) {
                           step = this.findMountainContourStep(mob.getWorld(), cur, dest, ws, nowMs);
                           if (step == null || step.distanceSquared(cur) <= 1.5) {
                              step = findClimbableMountainStep(mob.getWorld(), cur, dest, ws, nowMs);
                           }
                           ws.cachedContourStep = step == null ? null : step.clone();
                           ws.nextContourAt = nowMs + (combatChase ? 800L : 1500L);
                        } else if (ws.cachedContourStep != null) {
                           step = ws.cachedContourStep;
                        }

                        if (step != null && step.distanceSquared(cur) > 1.5 && mob.getPathfinder().moveTo(step, speed)) {
                           ws.activeWaypoint = step.clone();
                           ws.waypointUntil = nowMs + (combatChase ? 2200L : 5000L);
                           ws.nextRepathAt = nowMs + (combatChase ? 450L : 900L);
                           ws.moveFailCount = Math.max(0, ws.moveFailCount);
                           if (distSq + 4.0 < ws.lastBestDistSq) {
                              ws.lastBestDistSq = distSq;
                              ws.moveFailCount = 0;
                           } else {
                              ws.moveFailCount++;
                           }

                           if (ws.moveFailCount < 5) {
                              return;
                           }
                        }

                        ws.moveFailCount++;
                        if (ws.moveFailCount >= 5) {
                           if (!combatChase) {
                              if (!this.isCliffDescentOrCoreTarget(mob, cur, dest)) {
                                 markBadTarget(ws, dest, nowMs + 25000L);
                                 ws.target = null;
                                 ws.phaseUntil = 0L;
                                 ws.nextScanAt = nowMs + 1200L;
                                 ws.descentRetries = 0;
                              } else {
                                 this.placeCliffDescentScaffold(mob.getWorld(), cur, dest, nowMs);
                                 ws.nextScanAt = nowMs + 800L;
                                 ws.descentRetries++;
                                 if (ws.descentRetries >= 2) {
                                    markBadTarget(ws, dest, nowMs + 45000L);
                                    ws.target = null;
                                    ws.phaseUntil = 0L;
                                    ws.descentRetries = 0;
                                 }
                              }

                              this.holdStation(mob, cur);
                           }

                           ws.moveFailCount = 0;
                           ws.lastBestDistSq = Double.MAX_VALUE;
                           ws.lastPathDest = null;
                           ws.activeWaypoint = null;
                           ws.waypointUntil = 0L;
                           ws.recoveryCount = 0;
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static boolean pathEndsNear(Pathfinder pathfinder, Location dest) {
      Pathfinder.PathResult current = pathfinder.getCurrentPath();
      if (current == null) {
         return true;
      }

      Location end = current.getFinalPoint();
      return end == null || end.distanceSquared(dest) <= 6.25;
   }

   private static Vector safeKnockback(Location from, Location to, double horiz, double vert) {
      Vector kb = to.toVector().subtract(from.toVector()).setY(0);
      if (kb.lengthSquared() > 1.0E-4) {
         kb.normalize().multiply(horiz);
      } else {
         kb.zero();
      }

      kb.setY(vert);
      return kb;
   }

   private void holdStation(Mob mob, Location lookAt) {
      if (mob.getPathfinder().hasPath()) {
         mob.getPathfinder().stopPathfinding();
      }

      Vector v = mob.getVelocity();
      if (Math.abs(v.getX()) > 0.02 || Math.abs(v.getZ()) > 0.02) {
         mob.setVelocity(new Vector(0.0, v.getY(), 0.0));
      }
   }

   public static final long WATER_HARD_RESCUE_MS = 5000L;

   public static boolean shouldHardRescueFromWater(long hazardSinceMs, long nowMs) {
      return hazardSinceMs > 0L && nowMs - hazardSinceMs >= WATER_HARD_RESCUE_MS;
   }

   private boolean rescueHazardAndStuck(LivingEntity entity, Location fallbackTarget, VillagerBehaviorService.WorkerState ws, boolean checkStuck) {
      World world = entity.getWorld();
      Location cur = entity.getLocation();
      if (!world.isChunkLoaded(cur.getBlockX() >> 4, cur.getBlockZ() >> 4)) {
         return false;
      }

      long nowMs = System.currentTimeMillis();
      this.trackStillTime(cur, ws, nowMs);
      if ((entity instanceof Villager || entity instanceof IronGolem)
         && this.jail != null
         && this.jail.isNonPrisonerInsidePit(entity)
         && JailService.isPitRescuable(entity.getType().name())) {
         Location outside = this.jail.pitEscapeStepTarget(cur);
         if (outside != null) {
            if (cur.getBlockY() < outside.getBlockY() - 1 && !this.isProtectedVillageBlock(cur)) {
               Block feetBlock = cur.getBlock();
               if (feetBlock.isPassable() && !feetBlock.isLiquid()) {
                  this.placeRescueBlock(world, cur.getBlockX(), cur.getBlockY(), cur.getBlockZ(), Material.SCAFFOLDING, nowMs + 12000L);
               }

               if (entity.isOnGround()) {
                  entity.setVelocity(safeKnockback(cur, outside, 0.22, 0.42));
               }
            }

            if (entity instanceof Mob m) {
               m.getPathfinder().moveTo(outside, 0.65);
            }

            ws.lastPathDest = outside.clone();
            ws.stagnantTicks = 0;
            return true;
         }
      }

      Block feet = cur.getBlock();
      Block head = entity.getEyeLocation().getBlock();
      boolean waterHazard = entity.isInWater()
         || entity.isInBubbleColumn()
         || feet.isLiquid()
         || head.isLiquid()
         || feet.getType() == Material.KELP
         || feet.getType() == Material.KELP_PLANT
         || feet.getType() == Material.SEAGRASS
         || feet.getType() == Material.TALL_SEAGRASS
         || feet.getType() == Material.POWDER_SNOW;
      if (waterHazard) {
         if (ws.waterHazardSince == 0L) {
            ws.waterHazardSince = nowMs;
         }

         Location safe = ws.cachedWaterSafe;
         if (nowMs >= ws.nextWaterRescueAt) {
            safe = findNearestSafeDryGround(world, cur, fallbackTarget != null ? fallbackTarget : cur, 16);
            if (safe == null && fallbackTarget != null) {
               safe = fallbackTarget;
            }

            ws.cachedWaterSafe = safe;
            ws.nextWaterRescueAt = nowMs + 1000L;
         }

         if (safe != null) {
            if (shouldHardRescueFromWater(ws.waterHazardSince, nowMs) && cur.distanceSquared(safe) > 4.0) {
               if (entity.teleport(safe.clone().add(0.0, 0.1, 0.0))) {
                  ws.waterHazardSince = 0L;
                  ws.cachedWaterSafe = null;
                  ws.nextWaterRescueAt = 0L;
                  ws.lastPathDest = null;
                  ws.stagnantTicks = 0;
                  return true;
               }
            }

            if (feet.isLiquid() || head.isLiquid()) {
               Vector swim = safe.toVector().subtract(cur.toVector()).setY(0);
               if (swim.lengthSquared() > 0.04) {
                  swim.normalize().multiply(0.18);
               } else {
                  swim.zero();
               }

               double upY = head.isLiquid() ? 0.24 : (cur.distanceSquared(safe) <= 4.0 && safe.getY() >= cur.getY() ? 0.3 : 0.16);
               swim.setY(upY);
               entity.setVelocity(swim);
            }

            if (entity instanceof Mob m
               && (!m.getPathfinder().hasPath() || ws.lastPathDest == null || ws.lastPathDest.distanceSquared(safe) > 4.0)) {
               m.getPathfinder().moveTo(safe, entity instanceof Horse ? 1.15 : 0.65);
               ws.lastPathDest = safe.clone();
            }

            ws.stagnantTicks = 0;
         }

         return true;
      } else {
         ws.waterHazardSince = 0L;

         if (entity instanceof Villager && NightRules.suppressStuckJump(world.getTime(), world.isThundering(), ws.state)) {
            return false;
         }

         double movedCheckDx = cur.getX() - ws.lastX;
         double movedCheckDz = cur.getZ() - ws.lastZ;
         boolean stationary = movedCheckDx * movedCheckDx + movedCheckDz * movedCheckDz < 0.04;
         boolean trappedWalls = this.isWedgedOrTrapped(world, cur);
         boolean runBlockHazardCheck = (this.tick + (entity.getUniqueId().hashCode() & 3) & 3L) == 0L || stationary || trappedWalls || ws.rooftopTicks > 0;
         if (runBlockHazardCheck) {
            int groundY = ConstructionService.naturalGroundY(world, cur.getBlockX(), cur.getBlockZ());
            boolean openAbove = world.getHighestBlockYAt(cur.getBlockX(), cur.getBlockZ()) <= cur.getBlockY() + 1;
            boolean inCaveOrOverhang = !openAbove && cur.getBlockY() <= groundY - 2;
            boolean inOpenPit = openAbove && shouldEscapeEnclosedPit(cur.getBlockY(), groundY, trappedWalls);
            if (inCaveOrOverhang) {
               openAdjacentDoorways(world, cur);
               Location caveExit = this.findCaveExitStep(world, cur, fallbackTarget);
               if (caveExit != null
                  && entity instanceof Mob m
                  && (!m.getPathfinder().hasPath() || ws.lastPathDest == null || ws.lastPathDest.distanceSquared(caveExit) > 4.0)) {
                  m.getPathfinder().moveTo(caveExit, 0.62);
                  ws.lastPathDest = caveExit.clone();
               }

               if (!(entity instanceof Horse)) {
                  this.tryLastResortBreakout(entity, world, cur, caveExit != null ? caveExit : fallbackTarget, ws, nowMs, true);
               }

               ws.stagnantTicks = 0;
               return true;
            }

            if (inOpenPit) {
               Location surfaceDest = fallbackTarget != null
                     && fallbackTarget.getY() >= groundY - 1
                     && !this.construction.isStructureBlock(fallbackTarget.clone().subtract(0.0, 1.0, 0.0))
                  ? fallbackTarget
                  : findNearestSafeDryGround(world, cur, null, 12);
               if (surfaceDest == null) {
                  surfaceDest = safeGroundAt(world, cur.getBlockX(), cur.getBlockZ());
               }

               openAdjacentDoorways(world, cur);
               if (entity instanceof Mob m
                  && (!m.getPathfinder().hasPath() || ws.lastPathDest == null || ws.lastPathDest.distanceSquared(surfaceDest) > 4.0)) {
                  m.getPathfinder().moveTo(surfaceDest, 0.62);
                  ws.lastPathDest = surfaceDest.clone();
               }

               if (entity.isOnGround()) {
                  Vector dir = surfaceDest.toVector().subtract(cur.toVector()).setY(0);
                  if (dir.lengthSquared() > 0.04) {
                     dir.normalize();
                     int ax = cur.getBlockX() + (int)Math.round(dir.getX());
                     int az = cur.getBlockZ() + (int)Math.round(dir.getZ());
                     if (world.isChunkLoaded(ax >> 4, az >> 4)) {
                        Block stepBlock = world.getBlockAt(ax, cur.getBlockY(), az);
                        Block stepAbove = world.getBlockAt(ax, cur.getBlockY() + 1, az);
                        Block headAbove = world.getBlockAt(cur.getBlockX(), cur.getBlockY() + 2, cur.getBlockZ());
                        if (!stepBlock.isPassable() && stepAbove.isPassable() && headAbove.isPassable()) {
                           entity.setVelocity(new Vector(dir.getX() * 0.24, 0.38, dir.getZ() * 0.24));
                        } else if ((stationary || ws.stagnantTicks >= 2)
                           && cur.getBlockY() <= groundY - 2
                           && !this.isProtectedVillageBlock(cur)
                           && !(entity instanceof Horse)
                           && headAbove.isPassable()) {
                           this.placeRescueBlock(world, cur.getBlockX(), cur.getBlockY(), cur.getBlockZ(), Material.SCAFFOLDING, nowMs + 14000L);
                           entity.setVelocity(new Vector(dir.getX() * 0.16, 0.42, dir.getZ() * 0.16));
                        }
                     }
                  }
               }

               ws.stagnantTicks = 0;
               return true;
            }

            if (checkStuck) {
               if (this.isStrandedOnStructure(entity, cur, groundY)) {
                  ws.rooftopTicks++;
               } else {
                  ws.rooftopTicks = 0;
               }

               if (ws.rooftopTicks >= 2) {
                  Location escape = this.findNaturalGroundEscape(world, cur);
                  if (escape != null && entity instanceof Mob mob) {
                     ws.target = escape;
                     ws.state = TaskState.MOVE_TO_WORK;
                     ws.detail = "Leaving Roof";
                     mob.getPathfinder().moveTo(escape, entity instanceof Horse ? 1.0 : 0.65);
                     ws.lastPathDest = escape.clone();
                     ws.rooftopTicks = 0;
                     ws.stagnantTicks = 0;
                     return true;
                  }
               }
            }
         }

         if (!checkStuck) {
            return false;
         }

         boolean tryingToWalk = (
               ws.state == TaskState.MOVE_TO_WORK
                  || ws.state == TaskState.CARRY_TO_STORAGE
                  || ws.state == TaskState.PATROLLING
                  || ws.state == TaskState.COMBAT
                  || ws.state == TaskState.RETREAT
                  || ws.state == TaskState.SLEEPING && !"Sleeping".equals(ws.detail)
            )
            && fallbackTarget != null
            && fallbackTarget.getWorld() != null
            && fallbackTarget.getWorld().equals(world)
            && cur.distanceSquared(fallbackTarget) > 9.0;
         float curYaw = cur.getYaw();
         if (!ws.yawInitialized) {
            ws.lastYaw = curYaw;
            ws.yawInitialized = true;
         }

         float deltaYaw = Math.abs(wrapDegrees(curYaw - ws.lastYaw));
         ws.lastYaw = curYaw;
         if (!ws.anchorInitialized) {
            ws.anchorX = cur.getX();
            ws.anchorY = cur.getY();
            ws.anchorZ = cur.getZ();
            ws.anchorInitialized = true;
         }

         double adx = cur.getX() - ws.anchorX;
         double ady = cur.getY() - ws.anchorY;
         double adz = cur.getZ() - ws.anchorZ;
         double anchorDistSq = adx * adx + ady * ady + adz * adz;
         if (anchorDistSq >= 5.0) {
            ws.anchorX = cur.getX();
            ws.anchorY = cur.getY();
            ws.anchorZ = cur.getZ();
            ws.stuckNearAnchorTicks = 0;
            ws.spinAccumDeg *= 0.3F;
         }

         if (tryingToWalk) {
            boolean slowWalker = entity instanceof IronGolem;
            double dx = cur.getX() - ws.lastX;
            double dy = cur.getY() - ws.lastY;
            double dz = cur.getZ() - ws.lastZ;
            if (dx * dx + dy * dy + dz * dz < (slowWalker ? 0.012 : 0.08)) {
               ws.stagnantTicks++;
            } else {
               ws.stagnantTicks = 0;
            }

            if (anchorDistSq < 5.0) {
               ws.stuckNearAnchorTicks++;
               if (deltaYaw > 8.0F) {
                  ws.spinAccumDeg = ws.spinAccumDeg + Math.min(180.0F, deltaYaw);
               }
            }

            boolean combatMode = ws.state == TaskState.COMBAT;
            boolean spinning = ws.spinAccumDeg >= 660.0F && !combatMode;
            boolean trapped = combatMode
               ? ws.stagnantTicks >= (slowWalker ? 9 : 5) || trappedWalls && ws.stagnantTicks >= (slowWalker ? 5 : 3)
               : ws.stuckNearAnchorTicks >= (slowWalker ? 14 : 5)
                  || ws.stagnantTicks >= (slowWalker ? 9 : 4)
                  || trappedWalls && ws.stagnantTicks >= (slowWalker ? 4 : 2);
            if (spinning || trapped) {
               openAdjacentDoorways(world, cur);
               if (this.tryLastResortBreakout(entity, world, cur, fallbackTarget, ws, nowMs, false)) {
                  ws.stagnantTicks = 0;
                  ws.stuckNearAnchorTicks = 1;
                  ws.spinAccumDeg = 0.0F;
               }

               boolean sameRecoveryTarget = ws.recoveryForTarget != null
                  && ws.recoveryForTarget.getWorld() != null
                  && ws.recoveryForTarget.getWorld().equals(world)
                  && ws.recoveryForTarget.distanceSquared(fallbackTarget) <= 9.0;
               if (!sameRecoveryTarget) {
                  ws.recoveryCount = 0;
                  ws.recoveryForTarget = fallbackTarget.clone();
               }

               if (ws.recoveryCount <= 1 && entity instanceof Mob m) {
                  Location detour = this.findMountainContourStep(world, cur, fallbackTarget, ws, nowMs);
                  if (detour == null || detour.distanceSquared(cur) <= 1.5) {
                     detour = findClimbableMountainStep(world, cur, fallbackTarget, ws, nowMs);
                  }

                  if (detour == null || detour.distanceSquared(cur) <= 1.5) {
                     detour = findLateralDetour(world, cur, fallbackTarget);
                  }

                  if (detour != null && detour.distanceSquared(cur) > 1.2) {
                     m.getPathfinder().moveTo(detour, entity instanceof Horse ? 1.05 : 0.64);
                     ws.activeWaypoint = detour.clone();
                     ws.waypointUntil = nowMs + (combatMode ? 2000L : 5000L);
                     ws.nextRepathAt = nowMs + (combatMode ? 450L : 900L);
                     if (entity.isOnGround() && (trappedWalls || ws.stagnantTicks >= 3)) {
                        entity.setVelocity(safeKnockback(cur, detour, 0.26, 0.36));
                     }
                  } else if (ws.recoveryCount == 1 && this.isCliffDescentOrCoreTarget(entity, cur, fallbackTarget)) {
                     this.placeCliffDescentScaffold(world, cur, fallbackTarget, nowMs);
                  }

                  ws.recoveryCount++;
                  ws.spinAccumDeg = 0.0F;
                  ws.stagnantTicks = 0;
                  ws.stuckNearAnchorTicks = 2;
               } else if (ws.stuckNearAnchorTicks >= 8 || ws.stagnantTicks >= 7 || spinning) {
                  if (!combatMode) {
                     if (!this.isCliffDescentOrCoreTarget(entity, cur, fallbackTarget)) {
                        markBadTarget(ws, fallbackTarget, nowMs + 25000L);
                        ws.target = null;
                        ws.phaseUntil = 0L;
                     } else {
                        this.placeCliffDescentScaffold(world, cur, fallbackTarget, nowMs);
                     }

                     if (entity instanceof Mob m) {
                        m.getPathfinder().stopPathfinding();
                     }
                  }

                  ws.lastPathDest = null;
                  ws.activeWaypoint = null;
                  ws.waypointUntil = 0L;
                  ws.recoveryForTarget = null;
                  ws.recoveryCount = 0;
                  ws.spinAccumDeg = 0.0F;
                  ws.stuckNearAnchorTicks = 0;
                  ws.stagnantTicks = 0;
                  ws.nextScanAt = nowMs + (combatMode ? 400L : 1200L);
                  if (combatMode && "Self-Defense".equals(ws.detail)) {
                     ws.state = TaskState.IDLE;
                     ws.detail = "";
                     ws.selfDefenseCooldownUntil = nowMs + 8000L;
                     this.lastDamagedByPlayerId.remove(entity.getUniqueId());
                     this.lastDamagedByPlayerAt.remove(entity.getUniqueId());
                  }
               }
            }
         } else {
            ws.stagnantTicks = 0;
            ws.stuckNearAnchorTicks = 0;
            ws.spinAccumDeg = 0.0F;
            ws.recoveryCount = 0;
         }

         ws.lastX = cur.getX();
         ws.lastY = cur.getY();
         ws.lastZ = cur.getZ();
         return false;
      }
   }

   private boolean isInsideRealBuilding(World world, Location loc) {
      if (world == null || loc == null) {
         return false;
      }

      if (this.construction.isInsideAnyFootprint(loc, 2)) {
         return true;
      }

      if (this.vanillaScanner != null && this.vanillaScanner.homeNear(loc, 3).isPresent()) {
         return true;
      }

      int bx = loc.getBlockX();
      int by = loc.getBlockY();
      int bz = loc.getBlockZ();

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            if (world.isChunkLoaded(bx + dx >> 4, bz + dz >> 4)) {
               for (int dy = 0; dy <= 3; dy++) {
                  Material m = world.getBlockAt(bx + dx, by + dy, bz + dz).getType();
                  if (Tag.PLANKS.isTagged(m)
                     || Tag.BEDS.isTagged(m)
                     || Tag.DOORS.isTagged(m)
                     || Tag.WOODEN_STAIRS.isTagged(m)
                     || Tag.WOODEN_SLABS.isTagged(m)
                     || m == Material.GLASS
                     || m == Material.CHEST
                     || m == Material.BARREL
                     || m == Material.FURNACE
                     || m == Material.BLAST_FURNACE
                     || m == Material.SMOKER
                     || m == Material.CRAFTING_TABLE
                     || m == Material.LECTERN
                     || m == Material.BOOKSHELF) {
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   private static boolean isInCaveOrOverhang(World world, Location loc) {
      if (world == null || loc == null || !world.equals(loc.getWorld())) {
         return false;
      }

      int x = loc.getBlockX();
      int z = loc.getBlockZ();
      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
         return false;
      }

      int groundY = ConstructionService.naturalGroundY(world, x, z);
      return loc.getBlockY() <= groundY - 2 && world.getHighestBlockYAt(x, z) > loc.getBlockY() + 1;
   }

   private boolean isWedgedOrTrapped(World w, Location cur) {
      int cx = cur.getBlockX();
      int cy = cur.getBlockY();
      int cz = cur.getBlockZ();
      Block inFeet = w.getBlockAt(cx, cy, cz);
      Block inHead = w.getBlockAt(cx, cy + 1, cz);
      if (!inHead.isPassable() && !inHead.isLiquid()) {
         return true;
      }

      int blocked = 0;
      int openWalkable = 0;
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

      for (int[] d : dirs) {
         int nx = cx + d[0];
         int nz = cz + d[1];
         if (!w.isChunkLoaded(nx >> 4, nz >> 4)) {
            blocked++;
         } else {
            Block sideFeet = w.getBlockAt(nx, cy, nz);
            Block sideHead = w.getBlockAt(nx, cy + 1, nz);
            if (!sideFeet.isPassable() || !sideHead.isPassable()) {
               blocked++;
            }

            if (isSafeStandSpot(w, nx, cy, nz) || isSafeStandSpot(w, nx, cy + 1, nz) || isSafeStandSpot(w, nx, cy - 1, nz)) {
               openWalkable++;
            }
         }
      }

      boolean insideFeetBlock = !inFeet.isPassable() && !inFeet.isLiquid() && cur.getY() - Math.floor(cur.getY()) < 0.35;
      return blocked >= 3 ? true : insideFeetBlock || blocked >= 2 && openWalkable == 0;
   }

   private static boolean isSimpleStuckBreakable(Material m) {
      return isAirMaterial(m)
         ? false
         : m == Material.DIRT
            || m == Material.GRASS_BLOCK
            || m == Material.COARSE_DIRT
            || m == Material.ROOTED_DIRT
            || m == Material.PODZOL
            || m == Material.MUD
            || m == Material.MUDDY_MANGROVE_ROOTS
            || m == Material.CLAY
            || m == Material.SAND
            || m == Material.RED_SAND
            || m == Material.GRAVEL
            || m == Material.SUSPICIOUS_SAND
            || m == Material.SUSPICIOUS_GRAVEL
            || m == Material.SNOW
            || m == Material.SNOW_BLOCK
            || m == Material.POWDER_SNOW
            || m == Material.MOSS_BLOCK
            || m == Material.MOSS_CARPET
            || m == Material.SHORT_GRASS
            || m == Material.TALL_GRASS
            || m == Material.FERN
            || m == Material.LARGE_FERN
            || m == Material.VINE
            || m == Material.CAVE_VINES
            || m == Material.CAVE_VINES_PLANT
            || m == Material.WEEPING_VINES
            || m == Material.WEEPING_VINES_PLANT
            || m == Material.TWISTING_VINES
            || m == Material.TWISTING_VINES_PLANT
            || Tag.LEAVES.isTagged(m);
   }

   public static boolean isEscapeBreakableMaterial(Material m) {
      return !isAirMaterial(m) && !isLiquidMaterial(m) ? isSimpleStuckBreakable(m) || isNaturalCaveExcavatable(m) : false;
   }

   private static boolean isAirMaterial(Material m) {
      return m == null || m == Material.AIR || m == Material.CAVE_AIR || m == Material.VOID_AIR;
   }

   private static boolean isLiquidMaterial(Material m) {
      return m == Material.WATER || m == Material.LAVA || m == Material.BUBBLE_COLUMN;
   }

   public static boolean shouldAttemptEscapeDig(
      boolean enabled, boolean deeplyStuck, boolean hasWayOut, boolean cooldownReady, int digsInWindow, int maxPerMinute
   ) {
      return shouldAttemptEscapeDig(enabled, deeplyStuck, hasWayOut, cooldownReady, digsInWindow, maxPerMinute, 0, 1);
   }

   public static boolean shouldAttemptEscapeDig(
      boolean enabled, boolean deeplyStuck, boolean hasWayOut, boolean cooldownReady, int digsInWindow, int maxPerMinute, int digsInEpisode, int maxPerEpisode
   ) {
      if (!enabled || !deeplyStuck || hasWayOut || !cooldownReady) {
         return false;
      } else {
         return digsInWindow >= Math.max(1, maxPerMinute) ? false : digsInEpisode < Math.max(1, maxPerEpisode);
      }
   }

   private void trackStillTime(Location cur, VillagerBehaviorService.WorkerState ws, long nowMs) {
      if (cur != null && ws != null) {
         if (!ws.stillTrackInit) {
            ws.stillTrackInit = true;
            ws.stillTrackX = cur.getX();
            ws.stillTrackZ = cur.getZ();
            ws.stillSinceMs = nowMs;
         } else {
            double dx = cur.getX() - ws.stillTrackX;
            double dz = cur.getZ() - ws.stillTrackZ;
            if (dx * dx + dz * dz >= 0.04) {
               ws.stillTrackX = cur.getX();
               ws.stillTrackZ = cur.getZ();
               ws.stillSinceMs = nowMs;
            }
         }
      }
   }

   private boolean stuckEscapeEnabled() {
      return this.plugin.getConfig().getBoolean("simulation.stuck-escape.enabled", true);
   }

   private long stuckEscapeDelayMs() {
      return Math.max(2000L, Math.round(this.plugin.getConfig().getDouble("simulation.stuck-escape.stuck-seconds", 6.0) * 1000.0));
   }

   private long stuckEscapeCooldownMs() {
      return Math.max(500L, this.plugin.getConfig().getLong("simulation.stuck-escape.cooldown-ms", 2500L));
   }

   private long stuckEscapeRouteCheckMs() {
      return Math.max(400L, this.plugin.getConfig().getLong("simulation.stuck-escape.route-check-ms", 1500L));
   }

   private int stuckEscapeMaxPerMinute() {
      return Math.max(1, this.plugin.getConfig().getInt("simulation.stuck-escape.max-blocks-per-minute", 6));
   }

   private int stuckEscapeMaxPerEpisode() {
      return Math.max(1, this.plugin.getConfig().getInt("simulation.stuck-escape.max-blocks-per-episode", 3));
   }

   private boolean tryLastResortBreakout(
      LivingEntity entity, World world, Location cur, Location target, VillagerBehaviorService.WorkerState ws, long nowMs, boolean preferCeiling
   ) {
      if (world == null || cur == null || ws == null) {
         return false;
      }

      if (!(entity instanceof Villager) && !(entity instanceof IronGolem)) {
         return false;
      }

      if (!this.stuckEscapeEnabled()) {
         return false;
      }

      if (this.jail == null
         || !this.jail.isJailed(entity.getUniqueId()) && !this.jail.isVillagerJailed(entity.getUniqueId()) && !this.jail.isNearActiveJailPit(cur, 2.5)) {
         boolean deeplyStuck = ws.stillTrackInit && nowMs - ws.stillSinceMs >= this.stuckEscapeDelayMs();
         if (!deeplyStuck) {
            return false;
         }

         if (this.isEscapeProtectedArea(world, cur)) {
            return false;
         }

         if (nowMs >= ws.nextEscapeRouteCheckAt) {
            ws.escapeRouteOpen = this.hasReachableEscapePath(entity, world, cur, target);
            ws.nextEscapeRouteCheckAt = nowMs + this.stuckEscapeRouteCheckMs();
         }

         if (ws.escapeRouteOpen) {
            return false;
         }

         if (this.tryScaffoldLiftOut(entity, world, cur, nowMs)) {
            return true;
         }

         double epDx = cur.getX() - ws.escapeEpisodeX;
         double epDy = cur.getY() - ws.escapeEpisodeY;
         double epDz = cur.getZ() - ws.escapeEpisodeZ;
         if (!ws.escapeEpisodeInit || epDx * epDx + epDy * epDy + epDz * epDz > 9.0) {
            ws.escapeEpisodeInit = true;
            ws.escapeEpisodeX = cur.getX();
            ws.escapeEpisodeY = cur.getY();
            ws.escapeEpisodeZ = cur.getZ();
            ws.escapeEpisodeDigs = 0;
         }

         if (nowMs - ws.escapeWindowStartMs >= 60000L) {
            ws.escapeWindowStartMs = nowMs;
            ws.escapeDigsInWindow = 0;
         }

         boolean cooldownReady = nowMs >= ws.nextEscapeDigAt;
         if (!shouldAttemptEscapeDig(
            true,
            deeplyStuck,
            ws.escapeRouteOpen,
            cooldownReady,
            ws.escapeDigsInWindow,
            this.stuckEscapeMaxPerMinute(),
            ws.escapeEpisodeDigs,
            this.stuckEscapeMaxPerEpisode()
         )) {
            return false;
         }

         Block candidate = null;
         if (preferCeiling) {
            candidate = this.findCeilingEscapeBlock(world, cur);
         }

         if (candidate == null) {
            candidate = this.findForwardEscapeBlock(world, cur, target);
         }

         if (candidate == null) {
            return false;
         }

         if (this.isEscapeBlockProtected(candidate.getLocation())) {
            return false;
         }

         Material material = candidate.getType();
         Location blockLoc = candidate.getLocation();
         world.spawnParticle(Particle.BLOCK, blockLoc.clone().add(0.5, 0.5, 0.5), 10, 0.25, 0.25, 0.25, 0.05, material.createBlockData());
         world.playSound(blockLoc, breakSoundFor(material), 0.8F, 0.95F);
         candidate.setType(Material.AIR, true);
         if (entity instanceof Villager v) {
            this.swing(v);
         } else if (entity instanceof Mob m) {
            m.swingMainHand();
         }

         ws.escapeDigsInWindow++;
         ws.escapeEpisodeDigs++;
         ws.nextEscapeDigAt = nowMs + this.stuckEscapeCooldownMs();
         ws.nextEscapeRouteCheckAt = 0L;
         if (blockLoc.getBlockY() > cur.getBlockY() + 1) {
            this.assistCaveClimb(entity, world, cur, nowMs);
         }

         return true;
      } else {
         return false;
      }
   }

   static boolean shouldScaffoldLiftOut(int higherSides, int tallSides) {
      return higherSides >= 3 && tallSides >= 1;
   }

   private boolean tryScaffoldLiftOut(LivingEntity entity, World world, Location cur, long nowMs) {
      int bx = cur.getBlockX();
      int by = cur.getBlockY();
      int bz = cur.getBlockZ();
      if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
         return false;
      }

      if (world.getHighestBlockYAt(bx, bz) > by + 1) {
         return false;
      }

      int higherSides = 0;
      int tallSides = 0;

      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         int nx = bx + d[0];
         int nz = bz + d[1];
         if (world.isChunkLoaded(nx >> 4, nz >> 4)) {
            int groundY = ConstructionService.naturalGroundY(world, nx, nz);
            if (groundY >= by + 1) {
               higherSides++;
            }

            if (groundY >= by + 2) {
               tallSides++;
            }
         }
      }

      if (!shouldScaffoldLiftOut(higherSides, tallSides)) {
         return false;
      }

      Block feet = world.getBlockAt(bx, by, bz);
      Block aboveHead = world.getBlockAt(bx, by + 2, bz);
      if (feet.isPassable() && !feet.isLiquid() && aboveHead.isPassable()) {
         this.placeRescueBlock(world, bx, by, bz, Material.SCAFFOLDING, nowMs + 14000L);
         if (entity.isOnGround()) {
            entity.setVelocity(new Vector(0.0, 0.42, 0.0));
         }

         if (this.tick % 10L == 0L) {
            world.spawnParticle(Particle.BLOCK, cur.clone().add(0.5, 0.5, 0.5), 6, 0.2, 0.2, 0.2, 0.03, Material.SCAFFOLDING.createBlockData());
         }

         return true;
      } else {
         return false;
      }
   }

   private void assistCaveClimb(LivingEntity entity, World world, Location cur, long nowMs) {
      int bx = cur.getBlockX();
      int by = cur.getBlockY();
      int bz = cur.getBlockZ();
      Block feet = world.getBlockAt(bx, by, bz);
      if (feet.isPassable() && !feet.isLiquid()) {
         this.placeRescueBlock(world, bx, by, bz, Material.SCAFFOLDING, nowMs + 14000L);
      }

      if (world.getBlockAt(bx, by + 2, bz).isPassable()) {
         entity.setVelocity(new Vector(0.0, 0.42, 0.0));
      }
   }

   private Block findForwardEscapeBlock(World world, Location cur, Location target) {
      int bx = cur.getBlockX();
      int by = cur.getBlockY();
      int bz = cur.getBlockZ();
      int[] step = escapeStepDirection(cur, target);
      int fx = bx + step[0];
      int fz = bz + step[1];
      if (!world.isChunkLoaded(fx >> 4, fz >> 4)) {
         return null;
      } else {
         Block feet = world.getBlockAt(fx, by, fz);
         Block head = world.getBlockAt(fx, by + 1, fz);
         if (feet.isPassable() && head.isPassable()) {
            return null;
         } else if (!feet.isPassable() && !feet.isLiquid() && isEscapeBreakableMaterial(feet.getType()) && this.canOpenForwardCell(world, fx, by, fz, true)) {
            return feet;
         } else {
            return !head.isPassable()
                  && !head.isLiquid()
                  && isEscapeBreakableMaterial(head.getType())
                  && feet.isPassable()
                  && this.canOpenForwardCell(world, fx, by + 1, fz, false)
               ? head
               : null;
         }
      }
   }

   private boolean canOpenForwardCell(World world, int x, int y, int z, boolean feetLevel) {
      Block floor = feetLevel ? world.getBlockAt(x, y - 1, z) : world.getBlockAt(x, y - 2, z);
      Material floorMat = floor.getType();
      if (floorMat.isSolid()
         && !floor.isLiquid()
         && !Tag.LEAVES.isTagged(floorMat)
         && floorMat != Material.MAGMA_BLOCK
         && floorMat != Material.CACTUS
         && floorMat != Material.CAMPFIRE) {
         Block clearance = world.getBlockAt(x, y + 1, z);
         if (!clearance.isPassable()) {
            if (clearance.isLiquid()) {
               return false;
            }

            if (!feetLevel || !isEscapeBreakableMaterial(clearance.getType())) {
               return false;
            }

            if (this.isEscapeBlockProtected(clearance.getLocation())) {
               return false;
            }
         }

         return !feetLevel && !world.getBlockAt(x, y - 1, z).isPassable() ? false : !this.isEscapeBlockProtected(new Location(world, x, y, z));
      } else {
         return false;
      }
   }

   private Block findCeilingEscapeBlock(World world, Location cur) {
      int bx = cur.getBlockX();
      int by = cur.getBlockY();
      int bz = cur.getBlockZ();

      for (int dy = 2; dy <= 5; dy++) {
         int y = by + dy;
         if (y >= world.getMaxHeight() - 1) {
            return null;
         }

         Block b = world.getBlockAt(bx, y, bz);
         Material m = b.getType();
         if (isLiquidMaterial(m)) {
            return null;
         }

         if (!b.isPassable()) {
            if (!isEscapeBreakableMaterial(m)) {
               return null;
            }

            if (this.isEscapeBlockProtected(b.getLocation())) {
               return null;
            }

            if (breachingLiquid(world, bx, y, bz)) {
               return null;
            }

            return b;
         }
      }

      return null;
   }

   private static boolean breachingLiquid(World world, int x, int y, int z) {
      if (world.getBlockAt(x, y + 1, z).isLiquid()) {
         return true;
      }

      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

      for (int[] d : dirs) {
         if (world.getBlockAt(x + d[0], y, z + d[1]).isLiquid()) {
            return true;
         }

         if (world.getBlockAt(x + d[0], y + 1, z + d[1]).isLiquid()) {
            return true;
         }
      }

      return false;
   }

   private static int[] escapeStepDirection(Location cur, Location target) {
      Vector dir;
      if (target != null && target.getWorld() != null && target.getWorld().equals(cur.getWorld())) {
         dir = target.toVector().subtract(cur.toVector()).setY(0);
      } else {
         dir = cur.getDirection().setY(0);
      }

      if (dir.lengthSquared() < 0.04) {
         dir = cur.getDirection().setY(0);
      }

      if (dir.lengthSquared() < 0.04) {
         return new int[]{1, 0};
      } else {
         return Math.abs(dir.getX()) >= Math.abs(dir.getZ()) ? new int[]{dir.getX() >= 0.0 ? 1 : -1, 0} : new int[]{0, dir.getZ() >= 0.0 ? 1 : -1};
      }
   }

   private boolean isEscapeProtectedArea(World world, Location loc) {
      if (world == null || loc == null || loc.getWorld() == null || !world.equals(loc.getWorld())) {
         return true;
      }

      if (this.isProtectedVillageBlock(loc)) {
         return true;
      }

      if (this.construction == null || !this.construction.isStructureBlock(loc) && !this.construction.isInsideAnyFootprint(loc, 2)) {
         if (this.vanillaScanner != null && this.vanillaScanner.homeNear(loc, 4).isPresent()) {
            return true;
         } else {
            return this.isInsideRealBuilding(world, loc) ? true : this.jail != null && this.jail.isNearActiveJailPit(loc, 3.0);
         }
      } else {
         return true;
      }
   }

   private boolean isEscapeBlockProtected(Location loc) {
      if (loc == null || loc.getWorld() == null) {
         return true;
      }

      if (this.isProtectedVillageBlock(loc)) {
         return true;
      }

      if (this.construction == null || !this.construction.isStructureBlock(loc) && !this.construction.isInsideAnyFootprint(loc, 1)) {
         if (this.vanillaScanner != null && this.vanillaScanner.homeNear(loc, 3).isPresent()) {
            return true;
         }

         if (this.jail != null && this.jail.isNearActiveJailPit(loc, 2.5)) {
            return true;
         }

         World world = loc.getWorld();
         Material above = world.getBlockAt(loc.getBlockX(), loc.getBlockY() + 1, loc.getBlockZ()).getType();
         return above != Material.FARMLAND && !Tag.CROPS.isTagged(above) ? this.isInsideRealBuilding(world, loc) : true;
      } else {
         return true;
      }
   }

   private boolean hasReachableEscapePath(LivingEntity entity, World world, Location cur, Location target) {
      if (entity instanceof Mob mob) {
         Pathfinder pathfinder = mob.getPathfinder();
         boolean prevOpen = pathfinder.canOpenDoors();
         boolean prevPass = pathfinder.canPassDoors();

         try {
            pathfinder.setCanOpenDoors(true);
            pathfinder.setCanPassDoors(true);
            if (target != null
               && target.getWorld() != null
               && target.getWorld().equals(world)
               && target.distanceSquared(cur) <= 2304.0
               && isReachablePath(pathfinder.findPath(target))) {
               return true;
            }

            int[][] inner = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

            for (int[] d : inner) {
               Location cand = surfaceStandNear(world, cur.getBlockX() + d[0] * 4, cur.getBlockZ() + d[1] * 4);
               if (cand != null && isReachablePath(pathfinder.findPath(cand))) {
                  return true;
               }
            }

            return false;
         } finally {
            pathfinder.setCanOpenDoors(prevOpen);
            pathfinder.setCanPassDoors(prevPass);
         }
      } else {
         return true;
      }
   }

   private static boolean isReachablePath(PathResult result) {
      return result != null && result.canReachFinalPoint();
   }

   private static Location surfaceStandNear(World world, int x, int z) {
      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
         return null;
      }

      int gy = ConstructionService.naturalGroundY(world, x, z);

      for (int dy = 0; dy <= 2; dy++) {
         if (isSafeStandSpot(world, x, gy + dy, z)) {
            return new Location(world, x + 0.5, gy + dy, z + 0.5);
         }
      }

      return null;
   }

   private static Sound breakSoundFor(Material material) {
      if (material == null) {
         return Sound.BLOCK_STONE_BREAK;
      }

      String name = material.name();
      return !name.contains("GRASS")
            && !name.contains("DIRT")
            && !name.contains("SAND")
            && !name.contains("GRAVEL")
            && !name.contains("CLAY")
            && !name.contains("SNOW")
            && !name.contains("MOSS")
            && !name.contains("MUD")
            && !name.contains("LEAVES")
            && !name.contains("VINE")
            && !name.contains("BAMBOO")
         ? Sound.BLOCK_STONE_BREAK
         : Sound.BLOCK_GRASS_BREAK;
   }

   private Location findCaveExitStep(World world, Location from, Location preferTarget) {
      int fx = from.getBlockX();
      int fy = from.getBlockY();
      int fz = from.getBlockZ();
      Queue<int[]> queue = new ArrayDeque<>();
      Map<Integer, Integer> parent = new HashMap<>();
      int startKey = packOffsetKey(0, 0, 0);
      queue.add(new int[]{0, 0, 0});
      parent.put(startKey, startKey);
      int[] foundExit = null;
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
      int explored = 0;

      while (!queue.isEmpty() && explored < 160) {
         int[] cur = queue.poll();
         explored++;
         int cx = fx + cur[0];
         int cy = fy + cur[1];
         int cz = fz + cur[2];
         if (cur[0] * cur[0] + cur[2] * cur[2] >= 4
            && world.getHighestBlockYAt(cx, cz) <= cy + 1
            && (this.jail == null || !this.jail.isNearActiveJailPit(new Location(world, cx + 0.5, cy, cz + 0.5), 3.6))) {
            foundExit = cur;
            break;
         }

         for (int[] d : dirs) {
            int ndx = cur[0] + d[0];
            int ndz = cur[2] + d[1];
            if (Math.abs(ndx) <= 20 && Math.abs(ndz) <= 20) {
               int nx = fx + ndx;
               int nz = fz + ndz;
               if (world.isChunkLoaded(nx >> 4, nz >> 4)) {
                  for (int stepY = 1; stepY >= -1; stepY--) {
                     int ndy = cur[1] + stepY;
                     if (Math.abs(ndy) <= 16) {
                        int ny = fy + ndy;
                        int key = packOffsetKey(ndx, ndy, ndz);
                        if (!parent.containsKey(key) && isSafeStandSpot(world, nx, ny, nz)) {
                           parent.put(key, packOffsetKey(cur[0], cur[1], cur[2]));
                           queue.add(new int[]{ndx, ndy, ndz});
                           break;
                        }
                     }
                  }
               }
            }
         }
      }

      if (foundExit == null) {
         return null;
      }

      int curKey = packOffsetKey(foundExit[0], foundExit[1], foundExit[2]);
      int stepCount = 0;
      int chosenKey = curKey;

      while (curKey != startKey) {
         Integer p = parent.get(curKey);
         if (p == null || p == curKey) {
            break;
         }

         if (p == startKey) {
            chosenKey = curKey;
            break;
         }

         curKey = p;
         if (++stepCount <= 6) {
            chosenKey = curKey;
         }
      }

      int[] off = unpackOffsetKey(chosenKey);
      return new Location(world, fx + off[0] + 0.5, fy + off[1], fz + off[2] + 0.5);
   }

   private static boolean isNaturalCaveExcavatable(Material m) {
      return m == Material.STONE
         || m == Material.DEEPSLATE
         || m == Material.DIRT
         || m == Material.COARSE_DIRT
         || m == Material.ROOTED_DIRT
         || m == Material.GRASS_BLOCK
         || m == Material.GRAVEL
         || m == Material.SAND
         || m == Material.RED_SAND
         || m == Material.SANDSTONE
         || m == Material.RED_SANDSTONE
         || m == Material.ANDESITE
         || m == Material.DIORITE
         || m == Material.GRANITE
         || m == Material.TUFF
         || m == Material.CALCITE
         || m == Material.DRIPSTONE_BLOCK
         || m == Material.TERRACOTTA
         || m == Material.CLAY
         || m == Material.MUD
         || m == Material.MOSS_BLOCK
         || m == Material.SNOW
         || m == Material.SNOW_BLOCK
         || m == Material.COAL_ORE
         || m == Material.IRON_ORE
         || m == Material.COPPER_ORE
         || m == Material.DEEPSLATE_COAL_ORE
         || m == Material.DEEPSLATE_IRON_ORE
         || Tag.LEAVES.isTagged(m);
   }

   private void placeCliffDescentScaffold(World world, Location cur, Location dest, long nowMs) {
      if (dest != null && world.equals(dest.getWorld())) {
         double dx = dest.getX() - cur.getX();
         double dz = dest.getZ() - cur.getZ();
         double len = Math.hypot(dx, dz);
         if (!(len < 1.0)) {
            int stepX = (int)Math.round(dx / len);
            int stepZ = (int)Math.round(dz / len);
            int tx = cur.getBlockX() + stepX;
            int tz = cur.getBlockZ() + stepZ;
            if (world.isChunkLoaded(tx >> 4, tz >> 4)) {
               int curY = cur.getBlockY();

               for (int drop = 1; drop <= 5; drop++) {
                  int y = curY - drop;
                  Block col = world.getBlockAt(tx, y, tz);
                  if (!col.isPassable() && !col.isLiquid()) {
                     break;
                  }

                  if (!this.isProtectedVillageBlock(col.getLocation())) {
                     this.placeRescueBlock(world, tx, y, tz, Material.SCAFFOLDING, nowMs + 14000L);
                  }
               }
            }
         }
      }
   }

   private boolean isCliffDescentOrCoreTarget(Entity entity, Location cur, Location dest) {
      if (dest == null || cur == null || !dest.getWorld().equals(cur.getWorld())) {
         return false;
      }

      if (cur.getY() - dest.getY() >= 12.0) {
         return false;
      }

      if (cur.getY() - dest.getY() >= 6.0) {
         return true;
      }

      OptionalLong pidOpt = this.roles.polityOf(entity);
      if (pidOpt.isEmpty()) {
         return false;
      }

      Polity p = this.registry.byId(pidOpt.getAsLong()).orElse(null);
      if (p == null) {
         return false;
      }

      int cx = (p.centerChunkX() << 4) + 8;
      int cz = (p.centerChunkZ() << 4) + 8;
      return Math.abs(dest.getBlockX() - cx) <= 6 && Math.abs(dest.getBlockZ() - cz) <= 6;
   }

   private void placeRescueBlock(World world, int x, int y, int z, Material type, long expiresAt) {
      if (world != null && y > world.getMinHeight() + 1 && y < world.getMaxHeight() - 2) {
         Location loc = new Location(world, x, y, z);
         if (!this.isProtectedVillageBlock(loc)) {
            if (this.construction == null || !this.construction.isStructureBlock(loc)) {
               if (this.jail == null || !this.jail.isNearActiveJailPit(loc, 2.5)) {
                  for (int i = 0; i < this.rescueBlocks.size(); i++) {
                     VillagerBehaviorService.RescueBlockRecord existing = this.rescueBlocks.get(i);
                     if (existing.loc.getWorld().equals(world)
                        && existing.loc.getBlockX() == x
                        && existing.loc.getBlockY() == y
                        && existing.loc.getBlockZ() == z) {
                        this.rescueBlocks.set(i, new VillagerBehaviorService.RescueBlockRecord(existing.loc, existing.previousData, expiresAt));
                        return;
                     }
                  }

                  if (this.rescueBlocks.size() >= 96) {
                     this.cleanupExpiredRescueBlocks(System.currentTimeMillis(), false);
                     if (this.rescueBlocks.size() >= 96) {
                        return;
                     }
                  }

                  Block b = world.getBlockAt(x, y, z);
                  BlockData prev = b.getBlockData().clone();
                  b.setType(type, true);
                  this.rescueBlocks.add(new VillagerBehaviorService.RescueBlockRecord(loc, prev, expiresAt));
               }
            }
         }
      }
   }

   private void cleanupExpiredRescueBlocks(long now, boolean forceAll) {
      if (!this.rescueBlocks.isEmpty()) {
         Iterator<VillagerBehaviorService.RescueBlockRecord> it = this.rescueBlocks.iterator();

         while (true) {
            VillagerBehaviorService.RescueBlockRecord rec;
            while (true) {
               if (!it.hasNext()) {
                  return;
               }

               rec = it.next();
               if (forceAll || now >= rec.expiresAt) {
                  World w = rec.loc.getWorld();
                  if (w != null && w.isChunkLoaded(rec.loc.getBlockX() >> 4, rec.loc.getBlockZ() >> 4)) {
                     if (forceAll) {
                        break;
                     }

                     boolean occupied = false;

                     for (Entity e : w.getNearbyEntities(rec.loc.clone().add(0.5, 0.5, 0.5), 1.4, 1.8, 1.4)) {
                        if (e instanceof LivingEntity le && !le.isDead()) {
                           occupied = true;
                           break;
                        }
                     }

                     if (!occupied) {
                        break;
                     }
                  } else if (forceAll) {
                     it.remove();
                  }
               }
            }

            Block b = rec.loc.getBlock();
            if (b.getType() == Material.SCAFFOLDING || b.getType() == Material.DIRT) {
               b.setBlockData(rec.previousData, false);
            }

            it.remove();
         }
      }
   }

   private static int packOffsetKey(int dx, int dy, int dz) {
      return dx + 64 << 16 | dy + 64 << 8 | dz + 64;
   }

   private static int[] unpackOffsetKey(int key) {
      int dx = (key >> 16 & 0xFF) - 64;
      int dy = (key >> 8 & 0xFF) - 64;
      int dz = (key & 0xFF) - 64;
      return new int[]{dx, dy, dz};
   }

   private Location findMountainContourStep(World world, Location from, Location target, VillagerBehaviorService.WorkerState ws, long nowMs) {
      int fx = from.getBlockX();
      int fy = from.getBlockY();
      int fz = from.getBlockZ();
      int tx = target.getBlockX();
      int ty = target.getBlockY();
      int tz = target.getBlockZ();
      PriorityQueue<VillagerBehaviorService.ContourNode> open = new PriorityQueue<>(Comparator.comparingDouble(VillagerBehaviorService.ContourNode::fScore));
      Map<Integer, Integer> parents = new HashMap<>();
      Map<Integer, Double> bestG = new HashMap<>();
      int startKey = packOffsetKey(0, 0, 0);
      double startH = Math.hypot(tx - fx, tz - fz) + Math.abs(ty - fy) * 1.4;
      open.add(new VillagerBehaviorService.ContourNode(0, 0, 0, 0, 0.0, startH));
      parents.put(startKey, startKey);
      bestG.put(startKey, 0.0);
      int bestKey = startKey;
      double bestRemain = startH;
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
      int polled = 0;

      while (!open.isEmpty() && polled < 120) {
         VillagerBehaviorService.ContourNode cur = open.poll();
         polled++;
         int curKey = packOffsetKey(cur.dx, cur.dy, cur.dz);
         int cx = fx + cur.dx;
         int cy = fy + cur.dy;
         int cz = fz + cur.dz;
         double remain = Math.hypot(tx - cx, tz - cz) + Math.abs(ty - cy) * 1.5;
         if (cur.steps >= 2 && remain < bestRemain) {
            bestRemain = remain;
            bestKey = curKey;
         }

         if (remain <= 3.5) {
            bestKey = curKey;
            break;
         }

         for (int[] d : dirs) {
            int ndx = cur.dx + d[0];
            int ndz = cur.dz + d[1];
            if (Math.abs(ndx) <= 26 && Math.abs(ndz) <= 26) {
               int nx = fx + ndx;
               int nz = fz + ndz;
               if (world.isChunkLoaded(nx >> 4, nz >> 4)) {
                  boolean diag = d[0] != 0 && d[1] != 0;

                  for (int stepY = 1; stepY >= -2; stepY--) {
                     int ndy = cur.dy + stepY;
                     if (Math.abs(ndy) <= 28) {
                        int ny = fy + ndy;
                        if (isSafeStandSpot(world, nx, ny, nz)
                           && (
                              !diag
                                 || world.getBlockAt(fx + cur.dx + d[0], cy + 1, fz + cur.dz).isPassable()
                                    && world.getBlockAt(fx + cur.dx, cy + 1, fz + cur.dz + d[1]).isPassable()
                           )) {
                           Location cand = new Location(world, nx + 0.5, ny, nz + 0.5);
                           if ((this.jail == null || !this.jail.isNearActiveJailPit(cand, 3.6)) && (ws == null || !isBadTarget(ws, cand, nowMs))) {
                              double stepCost = (diag ? 1.414 : 1.0) + (stepY != 0 ? 0.65 : 0.0);
                              double ng = cur.gCost + stepCost;
                              int nKey = packOffsetKey(ndx, ndy, ndz);
                              if (!(ng >= bestG.getOrDefault(nKey, Double.MAX_VALUE))) {
                                 bestG.put(nKey, ng);
                                 parents.put(nKey, curKey);
                                 double nh = Math.hypot(tx - nx, tz - nz) + Math.abs(ty - ny) * 1.5;
                                 open.add(new VillagerBehaviorService.ContourNode(ndx, ndy, ndz, cur.steps + 1, ng, ng + nh * 1.25));
                                 break;
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      if (bestKey == startKey) {
         return null;
      }

      List<Integer> chain = new ArrayList<>();
      int trace = bestKey;

      while (trace != startKey) {
         chain.add(trace);
         Integer p = parents.get(trace);
         if (p == null || p == trace) {
            break;
         }

         trace = p;
      }

      if (chain.isEmpty()) {
         return null;
      }

      int pickFromEnd = Math.max(0, chain.size() - Math.min(6, chain.size()));
      int[] stepOff = unpackOffsetKey(chain.get(pickFromEnd));
      return new Location(world, fx + stepOff[0] + 0.5, fy + stepOff[1], fz + stepOff[2] + 0.5);
   }

   private boolean isStrandedOnStructure(LivingEntity entity, Location location, int groundY) {
      int bx = location.getBlockX();
      int by = location.getBlockY();
      int bz = location.getBlockZ();
      if (by < groundY + 2) {
         return false;
      }

      World world = location.getWorld();
      if (world == null || !world.isChunkLoaded(bx >> 4, bz >> 4)) {
         return false;
      }

      if (world.getHighestBlockYAt(bx, bz) > by + 1) {
         return false;
      }

      Block below = world.getBlockAt(bx, by - 1, bz);
      Material m = below.getType();
      boolean suspiciousRoofBlock = Tag.WOODEN_STAIRS.isTagged(m)
         || Tag.STAIRS.isTagged(m)
         || Tag.WOODEN_SLABS.isTagged(m)
         || Tag.SLABS.isTagged(m)
         || m == Material.HAY_BLOCK
         || by >= groundY + 3 && (Tag.PLANKS.isTagged(m) || this.construction.isStructureBlock(below.getLocation()));
      return !suspiciousRoofBlock ? false : !isFlatWalkwayOrTowerDeck(world, bx, by, bz);
   }

   private static boolean isFlatWalkwayOrTowerDeck(World world, int bx, int by, int bz) {
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            if (dx != 0 || dz != 0) {
               int x = bx + dx;
               int z = bz + dz;
               if (world.isChunkLoaded(x >> 4, z >> 4)) {
                  Material feet = world.getBlockAt(x, by, z).getType();
                  if (Tag.FENCES.isTagged(feet)
                     || Tag.WALLS.isTagged(feet)
                     || Tag.FENCE_GATES.isTagged(feet)
                     || Tag.DOORS.isTagged(feet)
                     || Tag.BEDS.isTagged(feet)
                     || feet == Material.LADDER
                     || isForgeStation(feet)) {
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   private Location findNaturalGroundEscape(World world, Location from) {
      Location best = null;
      double bestDistance = Double.MAX_VALUE;
      int originX = from.getBlockX();
      int originZ = from.getBlockZ();

      for (int radius = 3; radius <= 12; radius++) {
         for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
               if (Math.abs(dx) == radius || Math.abs(dz) == radius) {
                  int x = originX + dx;
                  int z = originZ + dz;
                  if (world.isChunkLoaded(x >> 4, z >> 4)) {
                     int y = ConstructionService.naturalGroundY(world, x, z);
                     if (isSafeStandSpot(world, x, y, z) && !this.construction.isStructureBlock(world.getBlockAt(x, y - 1, z).getLocation())) {
                        Location cand = new Location(world, x + 0.5, y, z + 0.5);
                        if (this.jail == null || !this.jail.isNearActiveJailPit(cand, 3.8)) {
                           double distance = Math.pow(x - from.getX(), 2.0) + Math.pow(z - from.getZ(), 2.0);
                           if (distance < bestDistance) {
                              bestDistance = distance;
                              best = cand;
                           }
                        }
                     }
                  }
               }
            }
         }

         if (best != null) {
            return best;
         }
      }

      return null;
   }

   private static void openAdjacentDoorways(World w, Location cur) {
      int bx = cur.getBlockX();
      int by = cur.getBlockY();
      int bz = cur.getBlockZ();

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            for (int dy = 0; dy <= 1; dy++) {
               Block b = w.getBlockAt(bx + dx, by + dy, bz + dz);
               if ((Tag.DOORS.isTagged(b.getType()) || Tag.FENCE_GATES.isTagged(b.getType()))
                  && b.getBlockData() instanceof Openable openable
                  && !openable.isOpen()) {
                  openable.setOpen(true);
                  b.setBlockData(openable, true);
               }
            }
         }
      }
   }

   public static Location findNearestSafeDryGround(World world, Location from, Location prefer, int maxRadius) {
      Location best = null;
      double bestScore = Double.MAX_VALUE;
      int fx = from.getBlockX();
      int fy = from.getBlockY();
      int fz = from.getBlockZ();
      int rad = Math.max(1, maxRadius);

      for (int r = 1; r <= rad; r++) {
         for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
               if (Math.abs(dx) == r || Math.abs(dz) == r) {
                  int x = fx + dx;
                  int z = fz + dz;
                  if (world.isChunkLoaded(x >> 4, z >> 4)) {
                     for (int dy = -2; dy <= 10; dy++) {
                        int y = fy + dy;
                        if (isSafeStandSpot(world, x, y, z)) {
                           Location cand = new Location(world, x + 0.5, y, z + 0.5);
                           double dist = cand.distanceSquared(from) * 0.4 + (prefer != null ? cand.distanceSquared(prefer) * 0.6 : 0.0);
                           if (dist < bestScore) {
                              bestScore = dist;
                              best = cand;
                           }
                        }
                     }
                  }
               }
            }
         }

         if (best != null && r >= 3) {
            break;
         }
      }

      return best;
   }

   private static Location findClimbableMountainStep(World world, Location from, Location target, VillagerBehaviorService.WorkerState ws, long nowMs) {
      double dx = target.getX() - from.getX();
      double dz = target.getZ() - from.getZ();
      double len = Math.hypot(dx, dz);
      if (len < 0.5) {
         return null;
      }

      double baseAngle = Math.atan2(dz, dx);
      int fx = from.getBlockX();
      int fy = from.getBlockY();
      int fz = from.getBlockZ();
      double startDist = from.distance(target);
      double[] bearingOffsets = new double[]{0.0, 22.0, -22.0, 48.0, -48.0, 75.0, -75.0, 105.0, -105.0};
      int[] steps = new int[]{4, 7};
      Location best = null;
      double bestScore = Double.MAX_VALUE;

      for (double deg : bearingOffsets) {
         double rad = baseAngle + Math.toRadians(deg);
         double cos = Math.cos(rad);
         double sin = Math.sin(rad);

         for (int step : steps) {
            int tx = fx + (int)Math.round(cos * step);
            int tz = fz + (int)Math.round(sin * step);
            if (world.isChunkLoaded(tx >> 4, tz >> 4)) {
               int maxDy = Math.max(2, Math.min(4, step - 1));
               int bestY = Integer.MIN_VALUE;

               for (int ady = 0; ady <= maxDy; ady++) {
                  int first = target.getY() >= fy ? fy + ady : fy - ady;
                  int second = target.getY() >= fy ? fy - ady : fy + ady;
                  if (isSafeStandSpot(world, tx, first, tz)) {
                     bestY = first;
                     break;
                  }

                  if (ady > 0 && isSafeStandSpot(world, tx, second, tz)) {
                     bestY = second;
                     break;
                  }
               }

               if (bestY != Integer.MIN_VALUE && hasWalkableSlope(world, fx, fy, fz, tx, bestY, tz)) {
                  Location cand = new Location(world, tx + 0.5, bestY, tz + 0.5);
                  if (ws == null || !isBadTarget(ws, cand, nowMs)) {
                     double remainDist = cand.distance(target);
                     double slopePenalty = Math.abs(bestY - fy) * 2.2;
                     double turnPenalty = Math.abs(deg) * 0.035;
                     Material floor = world.getBlockAt(tx, bestY - 1, tz).getType();
                     double pathBonus = !RoadStandard.isRoadSurface(floor)
                           && !Tag.STAIRS.isTagged(floor)
                           && !Tag.SLABS.isTagged(floor)
                           && !Tag.PLANKS.isTagged(floor)
                        ? 0.0
                        : -1.4;
                     double score = remainDist - startDist + slopePenalty + turnPenalty + pathBonus;
                     if (score < bestScore) {
                        bestScore = score;
                        best = cand;
                     }
                  }
               }
            }
         }
      }

      return best;
   }

   private static Location findLateralDetour(World world, Location from, Location blockedTarget) {
      double dx = blockedTarget.getX() - from.getX();
      double dz = blockedTarget.getZ() - from.getZ();
      double baseAngle = Math.hypot(dx, dz) < 0.1 ? 0.0 : Math.atan2(dz, dx);
      int fx = from.getBlockX();
      int fy = from.getBlockY();
      int fz = from.getBlockZ();
      double[] offsets = new double[]{65.0, -65.0, 95.0, -95.0, 130.0, -130.0};

      for (double deg : offsets) {
         double rad = baseAngle + Math.toRadians(deg);

         for (int step = 2; step <= 5; step++) {
            int tx = fx + (int)Math.round(Math.cos(rad) * step);
            int tz = fz + (int)Math.round(Math.sin(rad) * step);
            if (world.isChunkLoaded(tx >> 4, tz >> 4)) {
               for (int ady = 0; ady <= 2; ady++) {
                  if (isSafeStandSpot(world, tx, fy - ady, tz) && hasWalkableSlope(world, fx, fy, fz, tx, fy - ady, tz)) {
                     return new Location(world, tx + 0.5, fy - ady, tz + 0.5);
                  }

                  if (ady > 0 && isSafeStandSpot(world, tx, fy + ady, tz) && hasWalkableSlope(world, fx, fy, fz, tx, fy + ady, tz)) {
                     return new Location(world, tx + 0.5, fy + ady, tz + 0.5);
                  }
               }
            }
         }
      }

      return findNearestSafeDryGround(world, from, null, 6);
   }

   private static boolean hasWalkableSlope(World world, int x0, int y0, int z0, int x1, int y1, int z1) {
      int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0)));
      int prevY = y0;

      for (int i = 1; i <= steps; i++) {
         double t = (double)i / steps;
         int mx = x0 + (int)Math.round((x1 - x0) * t);
         int mz = z0 + (int)Math.round((z1 - z0) * t);
         if (!world.isChunkLoaded(mx >> 4, mz >> 4)) {
            return false;
         }

         int expectedY = y0 + (int)Math.round((y1 - y0) * t);
         int foundY = Integer.MIN_VALUE;

         for (int ady = 0; ady <= 2; ady++) {
            if (isSafeStandSpot(world, mx, expectedY + ady, mz)) {
               foundY = expectedY + ady;
               break;
            }

            if (ady > 0 && isSafeStandSpot(world, mx, expectedY - ady, mz)) {
               foundY = expectedY - ady;
               break;
            }
         }

         if (foundY == Integer.MIN_VALUE) {
            return false;
         }

         if (Math.abs(foundY - prevY) > 2) {
            return false;
         }

         prevY = foundY;
      }

      return true;
   }

   private static float wrapDegrees(float deg) {
      float d = deg % 360.0F;
      if (d >= 180.0F) {
         d -= 360.0F;
      }

      if (d < -180.0F) {
         d += 360.0F;
      }

      return d;
   }

   private static String targetKey(Location loc) {
      return loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
   }

   private static void markBadTarget(VillagerBehaviorService.WorkerState ws, Location loc, long expiresAt) {
      if (ws != null && loc != null) {
         if (ws.badTargets == null) {
            ws.badTargets = new HashMap<>();
         }

         if (ws.badTargets.size() > 24) {
            long now = System.currentTimeMillis();
            ws.badTargets.entrySet().removeIf(e -> e.getValue() <= now);
            if (ws.badTargets.size() > 32) {
               ws.badTargets.clear();
            }
         }

         ws.badTargets.put(targetKey(loc), expiresAt);
      }
   }

   private static boolean isBadTarget(VillagerBehaviorService.WorkerState ws, Location loc, long nowMs) {
      if (ws != null && ws.badTargets != null && !ws.badTargets.isEmpty() && loc != null) {
         String key = targetKey(loc);
         Long until = ws.badTargets.get(key);
         if (until == null) {
            return false;
         } else if (until <= nowMs) {
            ws.badTargets.remove(key);
            return false;
         } else {
            return true;
         }
      } else {
         return false;
      }
   }

   public static boolean isSafeStandSpot(World world, int x, int y, int z) {
      if (y > world.getMinHeight() + 1 && y < world.getMaxHeight() - 2) {
         Block below = world.getBlockAt(x, y - 1, z);
         Block feet = world.getBlockAt(x, y, z);
         Block head = world.getBlockAt(x, y + 1, z);
         Material bm = below.getType();
         return bm.isSolid() && !below.isLiquid() && !Tag.LEAVES.isTagged(bm) && bm != Material.MAGMA_BLOCK && bm != Material.CACTUS && bm != Material.CAMPFIRE
            ? feet.isPassable() && !feet.isLiquid() && feet.getType() != Material.POWDER_SNOW && head.isPassable() && !head.isLiquid()
            : false;
      } else {
         return false;
      }
   }

   private static Location safeGroundAt(World world, int x, int z) {
      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
         return new Location(world, x + 0.5, 64.0, z + 0.5);
      }

      int gy = ConstructionService.naturalGroundY(world, x, z);
      if (isSafeStandSpot(world, x, gy, z)) {
         return new Location(world, x + 0.5, gy, z + 0.5);
      }

      Location fallback = findNearestSafeDryGround(world, new Location(world, x + 0.5, gy, z + 0.5), null, 8);
      if (fallback != null) {
         return fallback;
      }

      for (int dy = 1; dy <= 4; dy++) {
         if (isSafeStandSpot(world, x, gy + dy, z)) {
            return new Location(world, x + 0.5, gy + dy, z + 0.5);
         }

         if (isSafeStandSpot(world, x, gy - dy, z)) {
            return new Location(world, x + 0.5, gy - dy, z + 0.5);
         }
      }

      return new Location(world, x + 0.5, gy, z + 0.5);
   }

   private void swing(Villager v) {
      if (this.avatars != null) {
         this.avatars.swing(v);
      } else {
         v.swingMainHand();
      }
   }

   private void resetLegacySpeedBoost(Villager v) {
      AttributeInstance speed = v.getAttribute(Attribute.MOVEMENT_SPEED);
      if (speed != null && speed.getBaseValue() > 0.52) {
         speed.setBaseValue(0.5);
      }

      if (this.roles.isMilitiaBoosted(v)) {
         this.roles.setMilitiaBoosted(v, false);
      }
   }

   private void runSleep(Villager v, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws) {
      ws.state = TaskState.SLEEPING;
      long nowMs = System.currentTimeMillis();
      if (v.isSleeping()) {
         ws.detail = "Sleeping";
         ws.workTicks = 0;
         ws.stagnantTicks = 0;
         ws.bedFailures = 0;
         ws.bedKey = null;
         ws.bedDeadline = 0L;
         if (v.getPathfinder().hasPath()) {
            v.getPathfinder().stopPathfinding();
         }

         Vector vel = v.getVelocity();
         if (Math.abs(vel.getX()) > 0.01 || Math.abs(vel.getZ()) > 0.01) {
            v.setVelocity(new Vector(0.0, vel.getY(), 0.0));
         }

         if (this.tick % 12L == 0L) {
            closeHouseDoors(world, v.getLocation(), 5, v.getUniqueId());
         }
      } else {
         if (v.getVehicle() != null) {
            v.leaveVehicle();
         }

         UUID spouseId = this.roles.getSpouseId(v);
         if (spouseId != null && this.vanillaScanner != null && !this.vanillaScanner.sharesSameBuilding(v.getUniqueId(), spouseId)) {
            this.vanillaScanner.tryHouseCoupleTogether(polity, v.getUniqueId(), spouseId);
         }

         HomeRecord home = this.vanillaScanner != null ? this.vanillaScanner.homeOf(v.getUniqueId()).orElse(null) : null;
         Location bedLoc = null;
         if (home != null && world.getUID().equals(home.worldId()) && world.isChunkLoaded(home.bedX() >> 4, home.bedZ() >> 4)) {
            Location candidate = normalizeBedHead(world.getBlockAt(home.bedX(), home.bedY(), home.bedZ()));
            if (candidate != null
               && !isBadTarget(ws, candidate, nowMs)
               && candidate.getBlock().getRelative(0, 1, 0).isPassable()
               && !this.isBedOccupied(world, candidate, v.getUniqueId())) {
               bedLoc = candidate;
               this.bedReservations.put(v.getUniqueId(), bedLoc);
            }
         }

         if (bedLoc == null) {
            Location existing = this.bedReservations.get(v.getUniqueId());
            if (existing != null && world.equals(existing.getWorld()) && world.isChunkLoaded(existing.getBlockX() >> 4, existing.getBlockZ() >> 4)) {
               Location normalized = normalizeBedHead(existing.getBlock());
               if (normalized != null
                  && !isBadTarget(ws, normalized, nowMs)
                  && normalized.getBlock().getRelative(0, 1, 0).isPassable()
                  && !this.isBedOccupied(world, normalized, v.getUniqueId())) {
                  bedLoc = normalized;
                  if (!normalized.equals(existing)) {
                     this.bedReservations.put(v.getUniqueId(), normalized);
                  }
               }
            }
         }

         if (bedLoc == null && nowMs >= ws.nextBedScanAt) {
            Location spouseBed = null;
            if (spouseId != null && this.vanillaScanner != null) {
               HomeRecord sh = this.vanillaScanner.homeOf(spouseId).orElse(null);
               if (sh != null && world.getUID().equals(sh.worldId())) {
                  spouseBed = new Location(world, sh.bedX(), sh.bedY(), sh.bedZ());
               }
            }

            bedLoc = this.findAvailableBed(polity.id(), world, v.getLocation(), center, 44, ws, nowMs, v.getUniqueId(), spouseBed);
            if (bedLoc != null) {
               this.bedReservations.put(v.getUniqueId(), bedLoc);
               if (this.vanillaScanner != null && home == null) {
                  home = this.vanillaScanner.claimDiscoveredBed(polity, world, bedLoc, v.getUniqueId());
               }
            } else {
               this.bedReservations.remove(v.getUniqueId());
               ws.nextBedScanAt = nowMs + 3500L;
            }
         }

         if (bedLoc == null) {
            Location baseShelter = this.findShelterLocation(world, polity, center);
            Location huddleSpot;
            if (NightRules.shouldHuddleNearSelf(v.getLocation().distanceSquared(baseShelter))) {
               int ox = v.getLocation().getBlockX();
               int oy = v.getLocation().getBlockY();
               int oz = v.getLocation().getBlockZ();
               if (world.isChunkLoaded(ox >> 4, oz >> 4) && isSafeStandSpot(world, ox, oy, oz)) {
                  huddleSpot = new Location(world, ox + 0.5, oy, oz + 0.5);
               } else {
                  huddleSpot = world.isChunkLoaded(ox >> 4, oz >> 4) ? safeGroundAt(world, ox, oz) : baseShelter;
               }
            } else {
               int groupSlot = Math.floorMod(v.getUniqueId().hashCode(), 2);
               double groupAngle = groupSlot * Math.PI + Math.abs(v.getUniqueId().hashCode()) % 360 * 0.01745329 * 0.25;
               double offsetR = 1.4 + Math.abs(v.getUniqueId().hashCode() >> 4) % 3 * 0.55;
               int gx = baseShelter.getBlockX() + (int)Math.round(Math.cos(groupAngle) * offsetR);
               int gz = baseShelter.getBlockZ() + (int)Math.round(Math.sin(groupAngle) * offsetR);
               huddleSpot = world.isChunkLoaded(gx >> 4, gz >> 4) ? safeGroundAt(world, gx, gz) : baseShelter;
            }
            ws.state = TaskState.SLEEPING;
            ws.target = huddleSpot;
            ws.stagnantTicks = 0;
            if (v.getLocation().distanceSquared(huddleSpot) > 6.25) {
               if (v.getPose() == Pose.SLEEPING) {
                  v.setPose(Pose.STANDING, false);
               }

               ws.detail = "Huddling (No Bed)";
               this.driveMove(v, huddleSpot, 0.46, ws);
            } else {
               if (v.getPathfinder().hasPath()) {
                  v.getPathfinder().stopPathfinding();
               }

               this.holdStation(v, baseShelter);
               v.setVelocity(new Vector(0.0, Math.min(v.getVelocity().getY(), 0.0), 0.0));
               ws.detail = "Sleeping (Ground)";
               if (v.getPose() != Pose.SLEEPING) {
                  v.setPose(Pose.SLEEPING, true);
               }

               if (this.tick % 30L == 0L) {
                  world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, v.getLocation().add(0.0, 0.55, 0.0), 1, 0.15, 0.05, 0.15, 0.005);
               }
            }
         } else {
            if (v.getPose() == Pose.SLEEPING && !v.isSleeping()) {
               v.setPose(Pose.STANDING, false);
            }

            Location normalizedHead = normalizeBedHead(bedLoc.getBlock());
            if (normalizedHead == null) {
               this.bedReservations.remove(v.getUniqueId());
               ws.workTicks = 0;
            } else {
               bedLoc = normalizedHead;
               this.bedReservations.put(v.getUniqueId(), bedLoc);
               Location footLoc = bedFootLocation(bedLoc.getBlock());
               Location headCenter = bedLoc.clone().add(0.5, 0.5, 0.5);
               Location footCenter = footLoc != null ? footLoc.clone().add(0.5, 0.5, 0.5) : headCenter;
               ws.target = bedLoc;
               double distHeadSq = v.getLocation().distanceSquared(headCenter);
               double distFootSq = v.getLocation().distanceSquared(footCenter);
               double nearestSq = Math.min(distHeadSq, distFootSq);
               if (nearestSq <= 6.25) {
                  ws.bedKey = null;
                  ws.bedDeadline = 0L;
               }

               boolean sleepableTime = NightRules.isSleepableTime(world.getTime(), world.isThundering());
               if (!(nearestSq <= 6.25)) {
                  boolean livingWithSpouse = spouseId != null
                     && this.vanillaScanner != null
                     && this.vanillaScanner.sharesSameBuilding(v.getUniqueId(), spouseId);
                  ws.detail = livingWithSpouse ? "Going Home (Spouse)" : (home != null ? "Going Home" : "To Bed");
                  ws.workTicks = 0;
                  this.openNearbyWoodenDoor(v);
                  Location approach = standNextToBed(world, bedLoc, ws, nowMs);
                  String bedKey = targetKey(bedLoc);
                  if (!bedKey.equals(ws.bedKey)) {
                     ws.bedKey = bedKey;
                     ws.bedBestDistSq = nearestSq;
                     ws.bedDeadline = nowMs + 9000L + (long)(Math.sqrt(nearestSq) * 700.0);
                  } else if (nearestSq + 0.5 < ws.bedBestDistSq) {
                     ws.bedBestDistSq = nearestSq;
                     ws.bedDeadline = nowMs + 3000L + (long)(Math.sqrt(nearestSq) * 700.0);
                  }
                  boolean approachUsable = NightRules.isUsableBedApproach(approach != null, approach != null && isBadTarget(ws, approach, nowMs));
                  if (!approachUsable || nowMs >= ws.bedDeadline) {
                     this.bedReservations.remove(v.getUniqueId());
                     markBadTarget(ws, bedLoc, nowMs + 15000L);
                     ws.target = null;
                     ws.workTicks = 0;
                     ws.bedKey = null;
                     ws.bedDeadline = 0L;
                     ws.bedFailures++;
                     ws.detail = "Finding Open Bed";
                     return;
                  }
                  this.walkToBed(v, approach, 0.5, ws);
               } else {
                  if (v.getPathfinder().hasPath()) {
                     v.getPathfinder().stopPathfinding();
                  }

                  this.holdStation(v, headCenter);
                  v.setVelocity(new Vector(0.0, Math.min(v.getVelocity().getY(), 0.0), 0.0));
                  v.setMemory(MemoryKey.HOME, bedLoc);
                  v.setMemory(MemoryKey.CANT_REACH_WALK_TARGET_SINCE, null);
                  if (!sleepableTime) {
                     ws.workTicks = 0;
                     ws.detail = "Waiting for Night";
                     return;
                  }

                  ws.workTicks++;
                  if (this.isBedOccupied(world, bedLoc, v.getUniqueId())) {
                     this.bedReservations.remove(v.getUniqueId());
                     markBadTarget(ws, bedLoc, nowMs + 15000L);
                     ws.workTicks = 0;
                     ws.detail = "Bed Taken";
                  } else {
                     if (ws.workTicks == 1 || ws.workTicks % 2 == 0) {
                        this.clearStaleBedOccupied(bedLoc.getBlock(), footLoc != null ? footLoc.getBlock() : null);
                        boolean slept = v.sleep(bedLoc);
                        if (slept || v.isSleeping()) {
                           ws.detail = "Sleeping";
                           ws.workTicks = 0;
                           ws.stagnantTicks = 0;
                           closeHouseDoors(world, bedLoc, 5, v.getUniqueId());
                           return;
                        }
                     }

                     if (ws.workTicks >= 5) {
                        this.bedReservations.remove(v.getUniqueId());
                        markBadTarget(ws, bedLoc, nowMs + 30000L);
                        ws.workTicks = 0;
                        ws.detail = "Finding Open Bed";
                        return;
                     }

                     ws.detail = "Getting Into Bed";
                  }
               }
            }
         }
      }
   }

   private void walkToBed(Villager v, Location dest, double speed, VillagerBehaviorService.WorkerState ws) {
      Pathfinder pathfinder = v.getPathfinder();
      boolean prevOpen = pathfinder.canOpenDoors();
      boolean prevPass = pathfinder.canPassDoors();
      pathfinder.setCanOpenDoors(true);
      pathfinder.setCanPassDoors(true);
      try {
         this.driveMove(v, dest, speed, ws);
      } finally {
         pathfinder.setCanOpenDoors(prevOpen);
         pathfinder.setCanPassDoors(prevPass);
      }
   }

   private void openNearbyWoodenDoor(Villager v) {
      World w = v.getWorld();
      Location loc = v.getLocation();
      int bx = loc.getBlockX();
      int by = loc.getBlockY();
      int bz = loc.getBlockZ();

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            int x = bx + dx;
            int z = bz + dz;
            if (w.isChunkLoaded(x >> 4, z >> 4)) {
               Block b = w.getBlockAt(x, by, z);
               if (Tag.WOODEN_DOORS.isTagged(b.getType()) && b.getBlockData() instanceof Door door && !door.isOpen()) {
                  door.setOpen(true);
                  b.setBlockData(door, true);
               }
            }
         }
      }
   }

   private static void closeHouseDoors(World w, Location anchor, int radius, UUID sleeperId) {
      if (w != null && anchor != null) {
         int ax = anchor.getBlockX();
         int ay = anchor.getBlockY();
         int az = anchor.getBlockZ();

         for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
               int x = ax + dx;
               int z = az + dz;
               if (w.isChunkLoaded(x >> 4, z >> 4)) {
                  for (int dy = -1; dy <= 1; dy++) {
                     Block b = w.getBlockAt(x, ay + dy, z);
                     if (Tag.WOODEN_DOORS.isTagged(b.getType()) && b.getBlockData() instanceof Door door && door.getHalf() == Half.BOTTOM && door.isOpen()) {
                        Location doorMid = new Location(w, x + 0.5, ay + dy + 0.5, z + 0.5);
                        boolean blockedByVillager = false;

                        for (Entity e : w.getNearbyEntities(doorMid, 1.15, 1.4, 1.15)) {
                           if (e instanceof Villager other && !other.isDead() && !other.getUniqueId().equals(sleeperId) && !other.isSleeping()) {
                              blockedByVillager = true;
                              break;
                           }
                        }

                        if (!blockedByVillager) {
                           door.setOpen(false);
                           b.setBlockData(door, true);
                           int[][] adj = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

                           for (int[] off : adj) {
                              Block mate = w.getBlockAt(x + off[0], ay + dy, z + off[1]);
                              if (Tag.WOODEN_DOORS.isTagged(mate.getType())
                                 && mate.getBlockData() instanceof Door mateDoor
                                 && mateDoor.getHalf() == Half.BOTTOM
                                 && mateDoor.getFacing() == door.getFacing()
                                 && mateDoor.isOpen()) {
                                 mateDoor.setOpen(false);
                                 mate.setBlockData(mateDoor, true);
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private Location findAvailableBed(
      long polityId,
      World world,
      Location near,
      Location center,
      int radius,
      VillagerBehaviorService.WorkerState ws,
      long nowMs,
      UUID selfId,
      Location spouseBed
   ) {
      VillagerBehaviorService.CachedLocList cached = this.cachedBedsByPolity.get(polityId);
      List<Location> candidates;
      if (cached != null && cached.expiresAt() > nowMs && !cached.locations().isEmpty() && world.equals(cached.locations().get(0).getWorld())) {
         candidates = cached.locations();
      } else {
         List<Location> scanned = new ArrayList<>();
         Set<String> seen = new HashSet<>();
         if (this.vanillaScanner != null) {
            for (HomeRecord hr : this.vanillaScanner.homesOf(polityId)) {
               if (world.getUID().equals(hr.worldId())) {
                  String key = hr.bedX() + ":" + hr.bedY() + ":" + hr.bedZ();
                  if (seen.add(key)) {
                     scanned.add(new Location(world, hr.bedX(), hr.bedY(), hr.bedZ()));
                  }
               }
            }
         }

         int cx = center.getBlockX();
         int cy = center.getBlockY();
         int cz = center.getBlockZ();
         int minY = Math.max(world.getMinHeight() + 1, cy - 6);
         int maxY = Math.min(world.getMaxHeight() - 2, cy + 12);
         Map<Long, ChunkSnapshot> snapshots = new HashMap<>();

         for (int dx = -radius; dx <= radius; dx++) {
            int x = cx + dx;
            int chX = x >> 4;
            int lx = x & 15;

            for (int dz = -radius; dz <= radius; dz++) {
               int z = cz + dz;
               int chZ = z >> 4;
               if (world.isChunkLoaded(chX, chZ)) {
                  ChunkSnapshot snap = getChunkSnapshotCached(world, snapshots, chX, chZ);
                  int lz = z & 15;

                  for (int y = minY; y <= maxY; y++) {
                     Material m = snap.getBlockType(lx, y, lz);
                     if (Tag.BEDS.isTagged(m) && !(snap.getBlockData(lx, y, lz) instanceof Bed bed && bed.getPart() != Part.HEAD)) {
                        String key = x + ":" + y + ":" + z;
                        if (seen.add(key)) {
                           scanned.add(new Location(world, x, y, z));
                        }
                     }
                  }
               }
            }
         }

         this.cachedBedsByPolity.put(polityId, new VillagerBehaviorService.CachedLocList(scanned, nowMs + (scanned.isEmpty() ? 8000L : 20000L)));
         candidates = scanned;
      }

      if (candidates.isEmpty()) {
         return null;
      }

      Set<String> reserved = new HashSet<>();

      for (Entry<UUID, Location> e : this.bedReservations.entrySet()) {
         if (!e.getKey().equals(selfId)) {
            Location loc = e.getValue();
            if (loc != null) {
               reserved.add(loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ());
            }
         }
      }

      Map<String, UUID> ownedBeds = new HashMap<>();
      if (this.vanillaScanner != null) {
         for (HomeRecord hr : this.vanillaScanner.homesOf(polityId)) {
            if (world.getUID().equals(hr.worldId()) && hr.ownerId() != null) {
               ownedBeds.putIfAbsent(hr.bedX() + ":" + hr.bedY() + ":" + hr.bedZ(), hr.ownerId());
            }
         }
      }

      Location best = null;
      double bestScore = Double.MAX_VALUE;

      for (Location raw : candidates) {
         if (world.equals(raw.getWorld()) && world.isChunkLoaded(raw.getBlockX() >> 4, raw.getBlockZ() >> 4)) {
            Block b = raw.getBlock();
            if (Tag.BEDS.isTagged(b.getType())) {
               Location bLoc = normalizeBedHead(b);
               if (bLoc != null && bLoc.getBlock().getRelative(0, 1, 0).isPassable()) {
                  String key = bLoc.getBlockX() + ":" + bLoc.getBlockY() + ":" + bLoc.getBlockZ();
                  UUID bedOwner = ownedBeds.get(key);
                  if (bedOwner != null && !bedOwner.equals(selfId)) {
                     continue;
                  }

                  if (!reserved.contains(key)
                     && (ws == null || !isBadTarget(ws, bLoc, nowMs))
                     && !this.isBedOccupied(world, bLoc, selfId)) {
                     double score = bLoc.distanceSquared(near);
                     if (spouseBed != null && world.equals(spouseBed.getWorld()) && bLoc.distanceSquared(spouseBed) <= 81.0) {
                        score *= 0.25;
                     }

                     if (score < bestScore) {
                        bestScore = score;
                        best = bLoc;
                     }
                  }
               }
            }
         }
      }

      return best;
   }

   private static Location normalizeBedHead(Block b) {
      if (b != null && Tag.BEDS.isTagged(b.getType())) {
         if (b.getBlockData() instanceof Bed bed && bed.getPart() == Part.FOOT) {
            Block head = b.getRelative(bed.getFacing());
            return Tag.BEDS.isTagged(head.getType()) ? head.getLocation() : null;
         } else {
            return b.getLocation();
         }
      } else {
         return null;
      }
   }

   private static Location bedFootLocation(Block headBlock) {
      if (headBlock != null && Tag.BEDS.isTagged(headBlock.getType())) {
         if (headBlock.getBlockData() instanceof Bed bed && bed.getPart() == Part.HEAD) {
            Block foot = headBlock.getRelative(bed.getFacing().getOppositeFace());
            return Tag.BEDS.isTagged(foot.getType()) ? foot.getLocation() : null;
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static Location standNextToBed(World world, Location bedHead, VillagerBehaviorService.WorkerState ws, long nowMs) {
      Location foot = bedFootLocation(bedHead.getBlock());
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
      Location[] anchors = foot != null ? new Location[]{bedHead, foot} : new Location[]{bedHead};
      Location fallback = null;

      for (Location anchor : anchors) {
         int ax = anchor.getBlockX();
         int ay = anchor.getBlockY();
         int az = anchor.getBlockZ();

         for (int[] d : dirs) {
            int x = ax + d[0];
            int z = az + d[1];
            if (world.isChunkLoaded(x >> 4, z >> 4)) {
               Block floor = world.getBlockAt(x, ay - 1, z);
               Block body = world.getBlockAt(x, ay, z);
               Block head = world.getBlockAt(x, ay + 1, z);
               if (floor.getType().isSolid() && body.isPassable() && head.isPassable() && !Tag.BEDS.isTagged(body.getType())) {
                  Location spot = new Location(world, x + 0.5, ay, z + 0.5);
                  if (!isBadTarget(ws, spot, nowMs)) {
                     if (hasOpenSide(world, x, ay, z)) {
                        return spot;
                     }
                     if (fallback == null) {
                        fallback = spot;
                     }
                  }
               }
            }
         }
      }

      return fallback;
   }

   private static boolean hasOpenSide(World world, int x, int y, int z) {
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

      for (int[] d : dirs) {
         int nx = x + d[0];
         int nz = z + d[1];
         if (world.isChunkLoaded(nx >> 4, nz >> 4)) {
            Block body = world.getBlockAt(nx, y, nz);
            Block head = world.getBlockAt(nx, y + 1, nz);
            if (body.isPassable() && head.isPassable() && !Tag.BEDS.isTagged(body.getType())) {
               return true;
            }
         }
      }

      return false;
   }

   private void clearStaleBedOccupied(Block headBlock, Block footBlock) {
      if (headBlock != null && headBlock.getBlockData() instanceof Bed hb && hb.isOccupied()) {
         String updated = hb.getAsString().replace("occupied=true", "occupied=false");
         headBlock.setBlockData(this.plugin.getServer().createBlockData(updated), false);
      }

      if (footBlock != null && footBlock.getBlockData() instanceof Bed fb && fb.isOccupied()) {
         String updated = fb.getAsString().replace("occupied=true", "occupied=false");
         footBlock.setBlockData(this.plugin.getServer().createBlockData(updated), false);
      }
   }

   private boolean isBedOccupied(World world, Location bedLoc, UUID selfId) {
      Location headLoc = normalizeBedHead(bedLoc.getBlock());
      if (headLoc == null) {
         return true;
      }

      Location footLoc = bedFootLocation(headLoc.getBlock());
      int hx = headLoc.getBlockX();
      int hy = headLoc.getBlockY();
      int hz = headLoc.getBlockZ();
      int fx = footLoc != null ? footLoc.getBlockX() : hx;
      int fy = footLoc != null ? footLoc.getBlockY() : hy;
      int fz = footLoc != null ? footLoc.getBlockZ() : hz;
      boolean entitySleepingHere = false;

      for (Entity e : world.getNearbyEntities(headLoc.clone().add(0.5, 0.5, 0.5), 1.8, 1.5, 1.8)) {
         if ((selfId == null || !e.getUniqueId().equals(selfId)) && e instanceof LivingEntity le && le.isSleeping()) {
            Location sl = le.getLocation();
            int sx = sl.getBlockX();
            int sy = sl.getBlockY();
            int sz = sl.getBlockZ();
            if (Math.abs(sx - hx) <= 1 && Math.abs(sy - hy) <= 1 && Math.abs(sz - hz) <= 1
               || Math.abs(sx - fx) <= 1 && Math.abs(sy - fy) <= 1 && Math.abs(sz - fz) <= 1) {
               entitySleepingHere = true;
               break;
            }
         }
      }

      if (entitySleepingHere) {
         return true;
      }

      Block hb = headLoc.getBlock();
      Block fb = footLoc != null ? footLoc.getBlock() : null;
      boolean flagOccupied = hb.getBlockData() instanceof Bed h && h.isOccupied() || fb != null && fb.getBlockData() instanceof Bed f && f.isOccupied();
      if (flagOccupied) {
         this.clearStaleBedOccupied(hb, fb);
      }

      return false;
   }

   private Location findShelterLocation(World world, Polity polity, Location center) {
      BuildFootprint house = this.construction
         .findFootprint(polity.id(), "house")
         .or(() -> this.construction.findFootprint(polity.id(), "longhouse"))
         .or(() -> this.construction.findFootprint(polity.id(), "townhouse"))
         .or(() -> this.construction.findFootprint(polity.id(), "manor"))
         .or(() -> this.construction.findFootprint(polity.id(), "cottage"))
         .or(() -> this.construction.findFootprint(polity.id(), "tavern-inn"))
         .or(() -> this.construction.findFootprint(polity.id(), "town-hall"))
         .orElse(null);
      return house != null && world.isChunkLoaded(house.centerX() >> 4, house.centerZ() >> 4)
         ? new Location(world, house.centerX() + 0.5, house.baseY() + 1, house.centerZ() + 0.5)
         : center;
   }

   private void runLeaderRoutine(Villager v, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws, long now) {
      Location residenceAnchor = this.politics != null ? this.politics.leaderHouseAnchor(polity, world) : null;
      boolean riotingNow = this.politics != null && this.politics.isRioting(polity.id());
      if (riotingNow) {
         Location shelter = residenceAnchor != null ? residenceAnchor : center;
         ws.target = shelter;
         if (v.getLocation().distanceSquared(shelter) > 9.0) {
            ws.state = TaskState.RETREAT;
            ws.detail = "Fleeing to Residence";
            this.driveMove(v, shelter, 0.62, ws);
         } else {
            ws.state = TaskState.IDLE;
            ws.detail = "Under Siege";
            this.holdStation(v, shelter);
         }
      } else {
         if (now >= ws.phaseUntil || ws.target == null) {
            ws.subPhase = (ws.subPhase + 1) % 3;
            ws.phaseUntil = now + (ws.subPhase == 0 ? 22000L : (ws.subPhase == 1 ? 16000L : 12000L));
            ws.workTicks = 0;
            if (ws.subPhase == 0) {
               if (residenceAnchor != null) {
                  Location lectern = this.findNearbyBlock(world, residenceAnchor, 7, Material.LECTERN);
                  ws.target = lectern != null ? lectern : residenceAnchor;
                  ws.detail = "Leader's Study";
               } else {
                  BuildFootprint seat = this.construction
                     .findFootprint(polity.id(), "palace-keep")
                     .or(() -> this.construction.findFootprint(polity.id(), "senate-chamber"))
                     .or(() -> this.construction.findFootprint(polity.id(), "council-hall"))
                     .or(() -> this.construction.findFootprint(polity.id(), "town-hall"))
                     .or(() -> this.construction.findFootprint(polity.id(), "archive-hall"))
                     .or(() -> this.construction.findFootprint(polity.id(), "magistrate-office"))
                     .orElse(null);
                  HomeRecord leaderHome = this.vanillaScanner != null ? this.vanillaScanner.homeOf(v.getUniqueId()).orElse(null) : null;
                  if (seat != null && world.isChunkLoaded(seat.centerX() >> 4, seat.centerZ() >> 4)) {
                     Location lectern = this.findNearbyBlock(
                        world, new Location(world, seat.centerX() + 0.5, seat.baseY() + 1, seat.centerZ() + 0.5), 6, Material.LECTERN
                     );
                     ws.target = lectern != null ? lectern : new Location(world, seat.centerX() + 0.5, seat.baseY() + 1, seat.centerZ() + 0.5);
                     ws.detail = "Council Desk";
                  } else if (leaderHome != null
                     && world.getUID().equals(leaderHome.worldId())
                     && world.isChunkLoaded(leaderHome.centerX() >> 4, leaderHome.centerZ() >> 4)) {
                     Location homeLoc = new Location(world, leaderHome.centerX() + 0.5, leaderHome.baseY(), leaderHome.centerZ() + 0.5);
                     Location lectern = this.findNearbyBlock(world, homeLoc, 5, Material.LECTERN);
                     ws.target = lectern != null ? lectern : homeLoc;
                     ws.detail = "Home Chronicle";
                  } else {
                     Location lectern = this.findNearbyLecternOrSign(world, center, 32);
                     ws.target = lectern != null ? lectern : center;
                     ws.detail = "Signing Decrees";
                  }
               }
            } else if (ws.subPhase == 1) {
               if (residenceAnchor != null && Math.random() < 0.65) {
                  ws.target = this.radialSpreadSpot(v, world, residenceAnchor, 2.0, 5.0);
                  ws.detail = "Estate Garden";
               } else {
                  List<BuildJob> jobs = this.construction.activeJobsFor(polity.id());
                  if (!jobs.isEmpty()) {
                     BuildJob j = jobs.get(0);
                     ws.target = new Location(world, j.siteX() + 0.5, j.siteY(), j.siteZ() + 0.5);
                     ws.detail = "Inspect " + BlueprintPlanner.displayName(j.blueprint());
                  } else {
                     BuildFootprint landmark = this.construction
                        .findFootprint(polity.id(), "cathedral")
                        .or(() -> this.construction.findFootprint(polity.id(), "grand-library"))
                        .or(() -> this.construction.findFootprint(polity.id(), "guild-hall"))
                        .or(() -> this.construction.findFootprint(polity.id(), "trade-hall"))
                        .or(() -> this.construction.findFootprint(polity.id(), "chapel"))
                        .or(() -> this.construction.findFootprint(polity.id(), "grand-plaza"))
                        .or(() -> this.construction.findFootprint(polity.id(), "war-hq"))
                        .or(() -> this.construction.findFootprint(polity.id(), "town-gate-keep"))
                        .orElse(null);
                     ws.target = landmark != null ? safeGroundAt(world, landmark.centerX(), landmark.centerZ()) : center;
                     ws.detail = landmark != null ? "Town Tour" : "Town Square";
                  }
               }
            } else {
               BuildFootprint kiosk = this.construction.findFootprint(polity.id(), "notice-kiosk").orElse(null);
               if (kiosk != null && world.isChunkLoaded(kiosk.centerX() >> 4, kiosk.centerZ() >> 4)) {
                  ws.target = safeGroundAt(world, kiosk.centerX(), kiosk.centerZ() + 2);
                  ws.detail = "Notice Board";
               } else {
                  Location sign = this.findNearbyLecternOrSign(world, center, 28);
                  ws.target = sign != null ? sign : center;
                  ws.detail = "Plaza Watch";
               }
            }
         }

         double arriveSq = ws.subPhase == 1 ? 25.0 : 5.5;
         if (v.getLocation().distanceSquared(ws.target) > arriveSq) {
            ws.state = TaskState.PATROLLING;
            this.driveMove(v, ws.target, 0.46, ws);
         } else {
            ws.state = TaskState.WORKING;
            ws.workTicks++;
            this.holdStation(v, ws.target);
            if (ws.workTicks % 10 == 0) {
               this.swing(v);
               if (ws.subPhase == 0) {
                  world.spawnParticle(Particle.ENCHANT, v.getEyeLocation().add(0.0, 0.25, 0.0), 3, 0.25, 0.15, 0.25, 0.02);
                  if (ws.workTicks % 50 == 0) {
                     world.playSound(v.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.45F, 1.0F);
                  }
               } else if (ws.subPhase == 2) {
                  world.spawnParticle(Particle.HAPPY_VILLAGER, v.getEyeLocation().add(0.0, 0.3, 0.0), 2, 0.2, 0.1, 0.2, 0.0);
               }
            }
         }
      }
   }

   private void runCourierIdle(Villager v, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws) {
      BuildFootprint depot = this.construction
         .findFootprint(polity.id(), "guild-hall")
         .or(() -> this.construction.findFootprint(polity.id(), "trade-hall"))
         .or(() -> this.construction.findFootprint(polity.id(), "dock-pier"))
         .or(() -> this.construction.findFootprint(polity.id(), "market-stall"))
         .or(() -> this.construction.findFootprint(polity.id(), "stable-post"))
         .orElse(null);
      Location dock = depot != null
         ? safeGroundAt(world, depot.centerX(), depot.centerZ() + 2)
         : this.storage.findNearestContainer(world, polity.id(), v.getLocation(), null).orElse(center);
      ws.target = dock;
      if (v.getLocation().distanceSquared(dock) > 9.0) {
         ws.state = TaskState.PATROLLING;
         ws.detail = "Trade Post";
         this.driveMove(v, dock, 0.48, ws);
      } else {
         ws.state = TaskState.WORKING;
         ws.detail = "Trade Ledger";
         this.holdStation(v, dock);
         if (this.tick % 14L == 0L) {
            this.swing(v);
         }
      }
   }

   private void runProtester(Villager v, Polity polity, World world, Location center, boolean crackdown, VillagerBehaviorService.WorkerState ws) {
      Location plaza = this.politics != null ? this.politics.protestRallySpot(polity, world) : center;
      if (crackdown) {
         ws.state = TaskState.RETREAT;
         ws.detail = "Fleeing";
         Vector away = v.getLocation().toVector().subtract(plaza.toVector());
         if (away.lengthSquared() < 0.25) {
            away = new Vector(1, 0, 1);
         }

         away.setY(0).normalize().multiply(14.0);
         Location flee = plaza.clone().add(away);
         if (world.isChunkLoaded(flee.getBlockX() >> 4, flee.getBlockZ() >> 4)) {
            flee = safeGroundAt(world, flee.getBlockX(), flee.getBlockZ());
            this.driveMove(v, flee, 0.62, ws);
         }

         if (this.tick % 8L == 0L) {
            world.spawnParticle(Particle.SMOKE, v.getEyeLocation().add(0.0, 0.3, 0.0), 3, 0.2, 0.2, 0.2, 0.01);
         }
      } else {
         ws.state = TaskState.ASSEMBLY;
         ws.detail = "Protesting";
         int h = Math.abs(v.getUniqueId().hashCode());
         long nowMs = System.currentTimeMillis();
         Location spot;
         if (ws.assemblySpot != null && ws.assemblySpotUntil > nowMs && world.equals(ws.assemblySpot.getWorld())) {
            spot = ws.assemblySpot;
         } else {
            spot = this.radialSpreadSpot(v, world, plaza, 1.6, 5.2);
            ws.assemblySpot = spot;
            ws.assemblySpotUntil = nowMs + 8000L;
         }

         if (v.getLocation().distanceSquared(spot) > 9.0) {
            this.driveMove(v, spot, 0.52, ws);
         } else {
            this.holdStation(v, plaza);
            int reaction = h % 6;
            if ((this.tick + h) % 4L == 0L) {
               this.swing(v);
               switch (reaction) {
                  case 0:
                  case 3:
                     world.spawnParticle(Particle.ANGRY_VILLAGER, v.getEyeLocation().add(0.0, 0.45, 0.0), 2, 0.2, 0.2, 0.2, 0.0);
                     break;
                  case 1:
                  case 4:
                     world.spawnParticle(Particle.SMOKE, v.getEyeLocation().add(0.0, 0.3, 0.0), 2, 0.2, 0.2, 0.2, 0.01);
                     break;
                  case 2:
                  default:
                     world.spawnParticle(Particle.CRIT, v.getEyeLocation().add(0.0, 0.5, 0.0), 2, 0.2, 0.2, 0.2, 0.0);
               }
            }

            if (v.isOnGround() && (this.tick + h) % 7L == 0L) {
               Vector vel = v.getVelocity();
               v.setVelocity(new Vector(vel.getX() * 0.2, 0.32, vel.getZ() * 0.2));
            }

            if ((this.tick + h) % 18L == 0L) {
               switch (reaction) {
                  case 0:
                  case 3:
                     world.playSound(v.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.45F, 0.9F);
                     break;
                  case 1:
                  case 4:
                     world.playSound(v.getLocation(), Sound.ENTITY_VILLAGER_HURT, 0.38F, 1.0F);
                     break;
                  case 2:
                  default:
                     world.playSound(v.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.42F, 0.95F);
               }
            }
         }
      }
   }

   private void syncProtestSigns(Polity polity, World world, boolean shouldShow) {
      List<Location> existing = this.protestSigns.get(polity.id());
      if (!shouldShow) {
         if (existing != null) {
            this.clearProtestSigns(polity);
         }
      } else if (existing == null || existing.isEmpty()) {
         Location plaza = this.politics != null ? this.politics.protestRallySpot(polity, world) : villageCenter(world, polity);
         String activeDemand = this.politics != null ? this.politics.protestDemandLabel(polity.id()) : "";
         List<Location> placed = new ArrayList<>();
         int[][] offsets = new int[][]{{2, 2}, {-2, 2}, {0, -3}};

         for (int i = 0; i < offsets.length; i++) {
            int x = plaza.getBlockX() + offsets[i][0];
            int z = plaza.getBlockZ() + offsets[i][1];
            if (world.isChunkLoaded(x >> 4, z >> 4)) {
               int y = ConstructionService.naturalGroundY(world, x, z);
               Block b = world.getBlockAt(x, y, z);
               Block below = b.getRelative(0, -1, 0);
               if (b.getType().isAir() && below.getType().isSolid() && !this.construction.isStructureBlock(b.getLocation())) {
                  b.setType(Material.OAK_SIGN, false);
                  placed.add(b.getLocation());
                  if (this.signBoard != null) {
                     String slogan = activeDemand != null && !activeDemand.isBlank() ? activeDemand : "[PROTEST]";
                     this.signBoard.register(new PolitySign(world.getUID(), x, y, z, polity.id(), SignRole.PROTEST_SIGN, slogan));
                  }
               }
            }
         }

         this.protestSigns.put(polity.id(), placed);
         if (this.signBoard != null && !placed.isEmpty()) {
            this.signBoard.refreshPolity(polity);
         }
      }
   }

   private void runCelebrant(Villager v, Polity polity, World world, Location center, boolean leader, VillagerBehaviorService.WorkerState ws) {
      Location plaza = this.politics != null ? this.politics.protestRallySpot(polity, world) : center;
      long nowMs = System.currentTimeMillis();
      Location spot;
      if (ws.assemblySpot != null && ws.assemblySpotUntil > nowMs && world.equals(ws.assemblySpot.getWorld())) {
         spot = ws.assemblySpot;
      } else {
         spot = this.radialSpreadSpot(v, world, plaza, 1.5, 5.2);
         ws.assemblySpot = spot;
         ws.assemblySpotUntil = nowMs + 8000L;
      }

      ws.state = TaskState.ASSEMBLY;
      String reason = this.politics != null ? this.politics.celebrationReason(polity.id()) : "";
      ws.detail = reason != null && !reason.isBlank() ? reason : "Celebrating";
      if (v.getLocation().distanceSquared(spot) > 9.0) {
         this.driveMove(v, spot, 0.56, ws);
      } else {
         this.holdStation(v, plaza);
         int h = Math.floorMod(v.getUniqueId().hashCode(), 12);
         int reaction = h % 6;
         if (v.isOnGround() && (this.tick + h) % 5L == 0L) {
            Vector vel = v.getVelocity();
            v.setVelocity(new Vector(vel.getX() * 0.2, 0.34 + h % 3 * 0.02, vel.getZ() * 0.2));
            this.swing(v);
         }

         if ((this.tick + h) % 3L == 0L) {
            switch (reaction) {
               case 0:
               case 3:
                  world.spawnParticle(Particle.HAPPY_VILLAGER, v.getEyeLocation().add(0.0, 0.45, 0.0), 3, 0.25, 0.2, 0.25, 0.0);
                  break;
               case 1:
               case 4:
                  world.spawnParticle(Particle.NOTE, v.getEyeLocation().add(0.0, 0.7, 0.0), 2, 0.25, 0.15, 0.25, 0.2);
                  break;
               case 2:
               default:
                  world.spawnParticle(Particle.HEART, v.getEyeLocation().add(0.0, 0.55, 0.0), 2, 0.2, 0.2, 0.2, 0.0);
            }
         }

         if ((this.tick + h) % 12L == 0L) {
            Sound cheer = reaction % 2 == 0 ? Sound.ENTITY_VILLAGER_CELEBRATE : Sound.ENTITY_VILLAGER_YES;
            world.playSound(v.getLocation(), cheer, 0.45F, 1.0F + reaction % 3 * 0.08F);
         }

         if (leader && this.tick % 9L == 0L) {
            world.playSound(plaza, Sound.BLOCK_BELL_USE, 0.55F, 1.25F);
            world.playSound(plaza, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.7F, 1.05F);
            world.spawnParticle(Particle.FIREWORK, plaza.clone().add(0.0, 4.8, 0.0), 14, 1.6, 1.0, 1.6, 0.05);
         }
      }
   }

   private Location eveningGatheringSpot(World world, Polity polity, Location center) {
      Location spot = this.findBuildingAnchor(world, polity, "chapel", "tavern-inn", "grand-plaza", "bathhouse", "well-fountain", "notice-kiosk");
      return spot != null ? spot : center;
   }

   private void runStriker(Villager villager, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws, long now) {
      ws.state = TaskState.ASSEMBLY;
      ws.detail = "On Strike";
      Location rally = this.politics.protestRallySpot(polity, world);
      Location hub = rally;
      Location estate = this.politics.leaderHouseAnchor(polity, world);
      if (estate != null && world.equals(estate.getWorld()) && estate.distanceSquared(rally) <= 2500.0) {
         double dx = rally.getX() - estate.getX();
         double dz = rally.getZ() - estate.getZ();
         double len = Math.sqrt(dx * dx + dz * dz);
         if (len > 1.0) {
            int fx = (int)Math.floor(estate.getX() + dx / len * 6.0);
            int fz = (int)Math.floor(estate.getZ() + dz / len * 6.0);
            if (world.isChunkLoaded(fx >> 4, fz >> 4)) {
               Location front = safeGroundAt(world, fx, fz);
               if (front.distanceSquared(rally) > 9.0) {
                  hub = front;
               }
            }
         }
      }

      int slot = Math.floorMod(villager.getUniqueId().hashCode(), 8);
      int post = (slot + (int)((now / 12000L) % 8L)) & 7;
      double angle = post * Math.PI / 4.0;
      int px = hub.getBlockX() + (int)Math.round(Math.cos(angle) * 2.6);
      int pz = hub.getBlockZ() + (int)Math.round(Math.sin(angle) * 2.6);
      Location target = world.isChunkLoaded(px >> 4, pz >> 4) ? safeGroundAt(world, px, pz) : hub;
      if (villager.getLocation().distanceSquared(target) > 4.0) {
         this.driveMove(villager, target, 0.42, ws);
      } else {
         this.holdStation(villager, hub);
      }

      if (this.tick % 10L == 0L) {
         world.spawnParticle(Particle.ANGRY_VILLAGER, villager.getEyeLocation().add(0.0, 0.35, 0.0), 1, 0.15, 0.15, 0.15, 0.0);
      }

      if (this.tick % 20L == 0L) {
         this.swing(villager);
      }

      if (this.tick % 90L == 0L && slot == 0) {
         world.playSound(hub, Sound.ENTITY_VILLAGER_NO, 0.55F, 0.9F);
      }
   }

   private Location radialSpreadSpot(Villager v, World world, Location hub, double minR, double maxR) {
      int h = Math.abs(v.getUniqueId().hashCode());

      for (int attempt = 0; attempt < 4; attempt++) {
         double angle = (h + attempt * 73) % 360 * Math.PI / 180.0;
         double rad = minR + (h / 360 + attempt * 23) % 100 * ((maxR - minR) / 100.0);
         int sx = hub.getBlockX() + (int)Math.round(Math.cos(angle) * rad);
         int sz = hub.getBlockZ() + (int)Math.round(Math.sin(angle) * rad);
         if (world.isChunkLoaded(sx >> 4, sz >> 4)) {
            Location cand = safeGroundAt(world, sx, sz);
            Polity owner = this.registry.at(cand).orElse(null);
            if ((this.jail == null || !this.jail.isNearActiveJailPit(cand, 3.8)) && !this.isInsideJailHouse(world, owner, cand)) {
               return cand;
            }
         }
      }

      return hub;
   }

   public static boolean insideJailVolume(int x, int y, int z, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
      return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
   }

   private boolean isInsideJailHouse(World world, Polity polity, Location loc) {
      if (world != null && polity != null && loc != null) {
         for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
            if (fp.completed()
               && fp.blueprint().equals("jail-house")
               && world.getUID().equals(fp.worldId())
               && insideJailVolume(
                  loc.getBlockX(), loc.getBlockY(), loc.getBlockZ(), fp.minX(), fp.baseY(), fp.minZ(), fp.maxX(), fp.baseY() + 6, fp.maxZ()
               )) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private void clearProtestSigns(Polity polity) {
      List<Location> placed = this.protestSigns.remove(polity.id());
      if (placed != null) {
         for (Location loc : placed) {
            World w = loc.getWorld();
            if (w != null && w.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
               Block b = loc.getBlock();
               if (Tag.ALL_SIGNS.isTagged(b.getType())) {
                  b.setType(Material.AIR, false);
               }
            }

            if (this.signBoard != null) {
               this.signBoard.unregister(loc);
            }
         }
      }

      if (this.signBoard != null) {
         this.signBoard.removeSignsByRole(polity.id(), dev.politycraft.model.SignRole.PROTEST_SIGN);
      }
   }

   private void syncStrikeSigns(Polity polity, World world, boolean shouldShow) {
      List<Location> existing = this.strikeSigns.get(polity.id());
      if (!shouldShow) {
         if (existing != null) {
            this.clearStrikeSigns(polity);
         }
      } else if (existing == null || existing.isEmpty()) {
         Location plaza = this.politics.protestRallySpot(polity, world);
         List<Location> placed = new ArrayList<>();
         int[][] offsets = new int[][]{{3, -2}, {-3, -2}, {2, 3}, {-2, 3}};

         for (int i = 0; i < offsets.length; i++) {
            int x = plaza.getBlockX() + offsets[i][0];
            int z = plaza.getBlockZ() + offsets[i][1];
            if (world.isChunkLoaded(x >> 4, z >> 4)) {
               int y = ConstructionService.naturalGroundY(world, x, z);
               Block b = world.getBlockAt(x, y, z);
               Block below = b.getRelative(0, -1, 0);
               if (b.getType().isAir() && below.getType().isSolid() && !this.construction.isStructureBlock(b.getLocation())) {
                  b.setType(Material.OAK_SIGN, false);
                  placed.add(b.getLocation());
                  if (this.signBoard != null) {
                     this.signBoard.register(new PolitySign(world.getUID(), x, y, z, polity.id(), SignRole.STRIKE_SIGN, this.politics.activeStrike(polity.id()).label()));
                  }
               }
            }
         }

         this.strikeSigns.put(polity.id(), placed);
         if (this.signBoard != null && !placed.isEmpty()) {
            this.signBoard.refreshPolity(polity);
         }
      }
   }

   private void clearStrikeSigns(Polity polity) {
      List<Location> placed = this.strikeSigns.remove(polity.id());
      if (placed != null) {
         for (Location loc : placed) {
            World w = loc.getWorld();
            if (w != null && w.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
               Block b = loc.getBlock();
               if (Tag.ALL_SIGNS.isTagged(b.getType())) {
                  b.setType(Material.AIR, false);
               }
            }

            if (this.signBoard != null) {
               this.signBoard.unregister(loc);
            }
         }
      }

      if (this.signBoard != null) {
         this.signBoard.removeSignsByRole(polity.id(), SignRole.STRIKE_SIGN);
      }
   }

   private void runCriminalVillager(
      Villager v, Polity polity, World world, Location center, List<Villager> polityVillagers, VillagerBehaviorService.WorkerState ws, long now
   ) {
      ws.state = TaskState.RETREAT;
      ws.detail = "Evading";
      Villager nearestGuard = null;
      double bestGuardDist = 324.0;
      Location vLoc = v.getLocation();

      for (Villager g : polityVillagers) {
         if (!g.equals(v) && !g.isDead() && this.roles.hasRole(g, RoleType.MILITIA, polity.id())) {
            double d = g.getLocation().distanceSquared(vLoc);
            if (d < bestGuardDist) {
               bestGuardDist = d;
               nearestGuard = g;
            }
         }
      }

      if (nearestGuard != null) {
         Vector away = vLoc.toVector().subtract(nearestGuard.getLocation().toVector());
         if (away.lengthSquared() < 0.25) {
            away = new Vector(1, 0, -1);
         }

         away.setY(0).normalize().multiply(12.0);
         Location flee = vLoc.clone().add(away);
         if (world.isChunkLoaded(flee.getBlockX() >> 4, flee.getBlockZ() >> 4)) {
            flee = safeGroundAt(world, flee.getBlockX(), flee.getBlockZ());
            this.driveMove(v, flee, 0.62, ws);
         }
      } else {
         if (this.roles.isFugitive(v) && this.tick % 25L == 0L && Math.random() < 0.35 && this.crimeResponse != null) {
            Block under = vLoc.getBlock();
            if (under.getType() != Material.FARMLAND && !Tag.CROPS.isTagged(under.getType())) {
               if (this.roles.grudgeLevel(v) >= 4 && Math.random() < 0.45) {
                  for (Villager other : polityVillagers) {
                     if (!other.equals(v)
                        && !other.isDead()
                        && !this.roles.hasRole(other, RoleType.MILITIA, polity.id())
                        && other.getLocation().distanceSquared(vLoc) <= 25.0) {
                        this.swing(v);
                        other.damage(2.0, v);
                        world.spawnParticle(Particle.ANGRY_VILLAGER, v.getEyeLocation(), 4, 0.3, 0.2, 0.3, 0.0);
                        this.crimeResponse.reportVillagerCrime(polity, v, OffenseType.ASSAULT, vLoc);
                        return;
                     }
                  }
               }

               Location box = this.storage.findNearestContainer(world, polity.id(), v.getLocation(), null).orElse(null);
               if (box != null && box.distanceSquared(v.getLocation()) <= 16.0) {
                  this.crimeResponse.reportVillagerCrime(polity, v, OffenseType.PETTY_THEFT, box);
               }
            } else {
               under.setType(Material.DIRT, false);
               world.spawnParticle(Particle.BLOCK, under.getLocation().add(0.5, 0.5, 0.5), 6, 0.25, 0.2, 0.25, Material.DIRT.createBlockData());
               this.crimeResponse.reportVillagerCrime(polity, v, OffenseType.VANDALISM, under.getLocation());
            }
         }
      }
   }

   private void maybeTriggerNpcCrime(Polity polity, World world, Location center, List<Villager> citizens, long now, boolean allowNew) {
      this.crimeDirector.tick(polity, world, center, citizens, now, allowNew);
   }

   private static Villager nearestOtherCitizen(Villager self, List<Villager> citizens, double maxDist) {
      Villager best = null;
      double bestSq = maxDist * maxDist;

      for (Villager v : citizens) {
         if (!v.equals(self) && !v.isDead()) {
            double d = v.getLocation().distanceSquared(self.getLocation());
            if (d < bestSq) {
               bestSq = d;
               best = v;
            }
         }
      }

      return best;
   }

   private boolean hasNearbyDefender(World world, long polityId, Location at, double radius) {
      for (Entity e : world.getNearbyEntities(at, radius, 6.0, radius)) {
         if (e instanceof IronGolem g && this.roles.hasRole(g, RoleType.GUARD, polityId)) {
            return true;
         }

         if (e instanceof Villager v && (this.roles.hasRole(v, RoleType.MILITIA, polityId) || this.roles.hasRole(v, RoleType.HORSE_GUARD, polityId))) {
            return true;
         }
      }

      return false;
   }

   private Location getSpreadPost(Villager v, Polity polity, World world, Location center, double minR, double maxR) {
      Location existing = this.postAnchors.get(v.getUniqueId());
      if (existing != null
         && existing.getWorld() != null
         && existing.getWorld().equals(world)
         && Math.abs(existing.getBlockY() - center.getBlockY()) <= 10
         && (this.jail == null || !this.jail.isNearActiveJailPit(existing, 3.8))
         && !this.isInsideJailHouse(world, polity, existing)
         && isSafeStandSpot(world, existing.getBlockX(), existing.getBlockY(), existing.getBlockZ())) {
         return existing;
      }

      int hash = Math.abs(v.getUniqueId().hashCode());

      for (int attempt = 0; attempt < 8; attempt++) {
         double angle = (hash + attempt * 57) % 360 * Math.PI / 180.0;
         double r = minR + (hash / 360 + attempt * 19) % 100 * ((maxR - minR) / 100.0);
         int px = center.getBlockX() + (int)Math.round(Math.cos(angle) * r);
         int pz = center.getBlockZ() + (int)Math.round(Math.sin(angle) * r);
         if (world.isChunkLoaded(px >> 4, pz >> 4)) {
            Location cand = safeGroundAt(world, px, pz);
            if (Math.abs(cand.getBlockY() - center.getBlockY()) <= 10
               && (this.jail == null || !this.jail.isNearActiveJailPit(cand, 3.8))
               && !this.isInsideJailHouse(world, polity, cand)
               && isSafeStandSpot(world, cand.getBlockX(), cand.getBlockY(), cand.getBlockZ())) {
               this.postAnchors.put(v.getUniqueId(), cand);
               return cand;
            }
         }
      }

      this.postAnchors.put(v.getUniqueId(), center);
      return center;
   }

   private void runRioter(Villager v, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws, long now) {
      Location leaderHouse = this.politics != null ? this.politics.leaderHouseAnchor(polity, world) : null;
      Location marchTarget = leaderHouse != null ? leaderHouse : center;
      ws.state = TaskState.COMBAT;
      ws.detail = leaderHouse != null ? "Marching on Leader" : "Rioting";
      if (ws.target == null || v.getLocation().distanceSquared(ws.target) < 6.0 || this.tick % 14L == 0L) {
         if (leaderHouse != null && v.getLocation().distanceSquared(leaderHouse) > 36.0) {
            ws.target = this.radialSpreadSpot(v, world, leaderHouse, 1.5, 5.5);
         } else {
            double angle = Math.random() * Math.PI * 2.0;
            double r = 2.0 + Math.random() * 8.0;
            int tx = marchTarget.getBlockX() + (int)Math.round(Math.cos(angle) * r);
            int tz = marchTarget.getBlockZ() + (int)Math.round(Math.sin(angle) * r);
            if (world.isChunkLoaded(tx >> 4, tz >> 4)) {
               ws.target = safeGroundAt(world, tx, tz);
            }
         }
      }

      if (ws.target != null) {
         this.driveMove(v, ws.target, 0.64, ws);
      }

      if (this.tick % 6L == 0L) {
         this.swing(v);
         world.spawnParticle(Particle.ANGRY_VILLAGER, v.getEyeLocation().add(0.0, 0.4, 0.0), 2, 0.3, 0.2, 0.3, 0.0);
      }

      if (this.tick % 16L == 0L && Math.random() < 0.35) {
         world.playSound(v.getLocation(), Sound.BLOCK_BELL_USE, 0.85F, 0.6F + (float)(Math.random() * 0.4));
         String cry = "[RIOT] unrest=" + this.settlements.get(polity).unrest() + "%";

         for (Player p : world.getPlayers()) {
            if (p.getLocation().distanceSquared(v.getLocation()) <= 400.0) {
               p.sendActionBar(Component.text("[" + polity.name() + " Mob] \"" + cry + "\"", NamedTextColor.RED));
            }
         }
      }

      if (now - ws.lastAttackAt >= 1600L) {
         UUID leaderId = this.leadership.get(polity).leaderId();

         for (Entity e : world.getNearbyEntities(v.getLocation(), 3.2, 2.0, 3.2)) {
            if (e instanceof Villager other
               && !other.equals(v)
               && (
                  this.roles.hasRole(other, RoleType.MILITIA, polity.id())
                     || this.roles.hasRole(other, RoleType.HORSE_GUARD, polity.id())
                     || leaderId != null && leaderId.equals(other.getUniqueId())
               )) {
               ws.lastAttackAt = now;
               this.swing(v);
               other.damage(2.0, v);
               world.spawnParticle(Particle.CRIT, other.getEyeLocation(), 3, 0.2, 0.2, 0.2, 0.05);
               break;
            }
         }
      }

      double fireChance = this.plugin.getConfig().getDouble("politics.riot-fire-chance", 0.35);
      if (this.tick % 8L == 0L) {
         Location fl = v.getLocation().add(0.0, 1.0, 0.0);
         world.spawnParticle(Particle.LARGE_SMOKE, fl, 4, 0.35, 0.4, 0.35, 0.02);
         world.spawnParticle(Particle.FLAME, fl, 3, 0.25, 0.25, 0.25, 0.01);
         if (fireChance > 0.0 && now >= ws.nextArsonAt && Math.random() < fireChance) {
            boolean nearLeader = leaderHouse != null && v.getLocation().distanceSquared(leaderHouse) <= 144.0;

            for (int dx = -1; dx <= 1; dx++) {
               boolean lit = false;

               for (int dz = -1; dz <= 1; dz++) {
                  Block wall = v.getLocation().getBlock().getRelative(dx, 0, dz);
                  Block above = wall.getRelative(0, 1, 0);
                  if (!isFlammableBuildingMaterial(wall.getType()) || !above.getType().isAir()) {
                     continue;
                  }

                  Location wallLoc = wall.getLocation();
                  boolean structure = this.construction != null && this.construction.isStructureBlock(wallLoc);
                  if (!nearLeader && !(structure && marchTarget != null && wallLoc.distanceSquared(marchTarget) <= 400.0)) {
                     continue;
                  }

                  above.setType(Material.FIRE, false);
                  world.playSound(fl, Sound.ITEM_FLINTANDSTEEL_USE, 0.7F, 0.9F);
                  if (this.politics != null) {
                     this.politics.recordLeaderHouseFire(polity, world, above.getLocation());
                  }

                  if (this.construction != null) {
                     this.construction.queueRepair(wallLoc, 18000L);
                  }

                  ws.nextArsonAt = now + 8000L;
                  lit = true;
                  break;
               }

               if (lit) {
                  break;
               }
            }
         }
      }
   }

   private static boolean isFlammableBuildingMaterial(Material m) {
      if (m == Material.CHEST || m == Material.BARREL || m == Material.LECTERN) {
         return false;
      } else {
         return Tag.ALL_SIGNS.isTagged(m)
            ? false
            : Tag.PLANKS.isTagged(m)
               || Tag.LOGS.isTagged(m)
               || Tag.WOODEN_STAIRS.isTagged(m)
               || Tag.WOODEN_SLABS.isTagged(m)
               || Tag.WOODEN_FENCES.isTagged(m)
               || Tag.WOOL.isTagged(m)
               || Tag.BANNERS.isTagged(m);
      }
   }

   private void shadowLeaderWithBodyguard(
      Polity polity, World world, Villager leader, boolean crackdown, List<IronGolem> polityGolems, List<Villager> polityVillagers
   ) {
      long now = System.currentTimeMillis();
      boolean night = NightRules.isNight(world.getTime());
      boolean crowdControl = crackdown && this.politics != null && !night && this.politics.isProtesting(polity.id());

      for (IronGolem g : polityGolems) {
         if (g.isDead() || !this.roles.isLeaderBodyguard(g)) {
            continue;
         }

         if (crowdControl) {
            Location plaza = this.politics.protestRallySpot(polity, world);
            if (g.getLocation().distanceSquared(plaza) > 16.0 && (!g.getPathfinder().hasPath() || this.tick % 12L == 0L)) {
               g.getPathfinder().moveTo(plaza, 0.72);
            }

            VillagerBehaviorService.WorkerState gws = this.states.computeIfAbsent(g.getUniqueId(), k -> new VillagerBehaviorService.WorkerState());
            if (now - gws.lastAttackAt >= 1200L) {
               for (Villager pv : polityVillagers) {
                  if (!pv.isDead()
                     && pv.isAdult()
                     && !pv.equals(leader)
                     && !(pv.getLocation().distanceSquared(g.getLocation()) > 10.24)
                     && !this.roles.hasRole(pv, RoleType.MILITIA, polity.id())
                     && !this.roles.hasRole(pv, RoleType.HORSE_GUARD, polity.id())
                     && (this.jail == null || !this.jail.isVillagerJailed(pv.getUniqueId()))) {
                     gws.lastAttackAt = now;
                     pv.damage(2.5, g);
                     pv.setVelocity(safeKnockback(g.getLocation(), pv.getLocation(), 0.5, 0.28));
                     break;
                  }
               }
            }

            continue;
         }

         LivingEntity currentTarget = g.getTarget();
         if (currentTarget != null && !currentTarget.isDead()) {
            double threatDistSq = currentTarget.getLocation().distanceSquared(leader.getLocation());
            if (threatDistSq <= 169.0) {
               continue;
            }

            g.setTarget(null);
         }

         Location guardPost = leader.getLocation();
         if (leader.isSleeping()) {
            HomeRecord home = this.vanillaScanner != null ? this.vanillaScanner.homeOf(leader.getUniqueId()).orElse(null) : null;
            if (home != null && world.getUID().equals(home.worldId())) {
               guardPost = new Location(world, home.doorX() + 0.5, home.doorY(), home.doorZ() + 0.5);
            }
         }

         double distSq = g.getLocation().distanceSquared(guardPost);
         if (distSq > 16.0 && this.tick % 4L == 0L) {
            g.getPathfinder().moveTo(guardPost, 0.78);
         } else if (leader.isSleeping() && distSq <= 9.0 && g.getPathfinder().hasPath()) {
            g.getPathfinder().stopPathfinding();
         }
      }
   }

   private void applyApothecaryHealing(Polity polity, World world, List<Villager> polityVillagers, long now) {
      SettlementState st = this.settlements.get(polity);
      boolean wellFed = st.food() >= 4;
      int tier = Math.max(this.construction.buildingTier(polity.id(), "apothecary"), this.construction.buildingTier(polity.id(), "herbal-conservatory"));
      BuildFootprint fp = tier > 0
         ? this.construction
            .findFootprint(polity.id(), "apothecary")
            .or(() -> this.construction.findFootprint(polity.id(), "herbal-conservatory"))
            .or(() -> this.construction.findFootprint(polity.id(), "bathhouse"))
            .orElse(null)
         : this.construction.findFootprint(polity.id(), "bathhouse").orElse(null);
      Location spot = fp != null && world.isChunkLoaded(fp.centerX() >> 4, fp.centerZ() >> 4)
         ? new Location(world, fp.centerX() + 0.5, fp.baseY() + 1, fp.centerZ() + 0.5)
         : null;

      for (Villager v : polityVillagers) {
         if (!v.isDead() && now - this.lastDamagedByPlayerAt.getOrDefault(v.getUniqueId(), 0L) >= 12000L) {
            AttributeInstance maxAttr = v.getAttribute(Attribute.MAX_HEALTH);
            double max = maxAttr != null ? maxAttr.getValue() : 20.0;
            if (!(v.getHealth() >= max)) {
               double healAmt = 0.0;
               boolean nearWellness = spot != null && v.getLocation().distanceSquared(spot) <= 576.0;
               if (nearWellness) {
                  healAmt += 1.5 + Math.max(1, tier) * 0.75;
               } else if (wellFed && v.getHealth() > 0.0) {
                  healAmt++;
               }

               if (healAmt > 0.0) {
                  v.setHealth(Math.min(max, v.getHealth() + healAmt));
                  if (nearWellness) {
                     world.spawnParticle(Particle.HEART, v.getEyeLocation().add(0.0, 0.3, 0.0), 2, 0.2, 0.1, 0.2, 0.0);
                  }
               }
            }
         }
      }
   }

   private void runBuilder(Villager v, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws, long now) {
      if (this.politics == null || !this.politics.needsPostRiotCleanup(polity.id()) || !this.tryExtinguishNearbyFire(v, v, polity, world, center, ws, 0.56)) {
         List<BuildJob> active = this.construction.activeJobsFor(polity.id());
         active.removeIf(job -> {
            if (job.plan().isEmpty()) {
               return true;
            }

            int idx = Math.min(job.nextBlock(), job.plan().size() - 1);
            var task = job.plan().get(idx);
            return !world.isChunkLoaded(task.x() >> 4, task.z() >> 4);
         });
         ConstructionService.ClearPlotTask clearTask = this.construction.activeClearTask(polity.id());
         if (clearTask == null && active.isEmpty() && this.tick % 25L == 0L && world.isChunkLoaded(center.getBlockX() >> 4, center.getBlockZ() >> 4)) {
            this.construction.queueTownSpaceClearing(polity, world);
            clearTask = this.construction.activeClearTask(polity.id());
         }

         if (clearTask != null && world.getUID().equals(clearTask.worldId())) {
            Location clearTarget = this.construction.clearTaskWorkTarget(world, clearTask, v.getLocation());
            if (clearTarget != null) {
               ws.target = clearTarget;
               if (v.getLocation().distanceSquared(clearTarget) > 49.0) {
                  ws.state = TaskState.MOVE_TO_WORK;
                  ws.detail = "To Clear Land";
                  this.driveMove(v, clearTarget, 0.56, ws);
               } else {
                  ws.state = TaskState.WORKING;
                  ws.detail = clearTarget.getBlockY() > clearTask.targetY() + 1 ? "Clearing Trees" : "Leveling Land";
                  this.holdStation(v, clearTarget);
                  if (this.tick % 3L == 0L) {
                     this.swing(v);
                  }
               }

               return;
            }
         }

         if (active.isEmpty()) {
            this.triggerAutoExpand(polity, world, now);

            boolean isMaster = this.chainOfCommand != null && v.getUniqueId().equals(this.chainOfCommand.masterBuilderId(polity.id()));
            Location yard = this.findBuildingAnchor(world, polity, isMaster ? "builders-hq" : "lumberyard", "builders-hq", "warehouse", "town-hall");
            Location bench = this.findNearbyBlock(
               world, yard != null ? yard : center, 24, Material.STONECUTTER, Material.CRAFTING_TABLE, Material.SMITHING_TABLE
            );
            Location baseAnchor = yard != null ? yard : center;
            if (bench != null && !hasWaterNearby(world, bench.getBlockX(), bench.getBlockY(), bench.getBlockZ(), 3)) {
               baseAnchor = bench;
            } else if (hasWaterNearby(world, baseAnchor.getBlockX(), baseAnchor.getBlockY(), baseAnchor.getBlockZ(), 3)) {
               Location dry = findNearestSafeDryGround(world, baseAnchor, center, 16);
               if (dry != null && !hasWaterNearby(world, dry.getBlockX(), dry.getBlockY(), dry.getBlockZ(), 2)) {
                  baseAnchor = dry;
               } else if (dry != null) {
                  baseAnchor = dry;
               }
            }

            Location dest;
            if (ws.assemblySpot != null
               && ws.assemblySpotUntil > now
               && world.equals(ws.assemblySpot.getWorld())
               && !hasWaterNearby(world, ws.assemblySpot.getBlockX(), ws.assemblySpot.getBlockY(), ws.assemblySpot.getBlockZ(), 2)) {
               dest = ws.assemblySpot;
            } else {
               Location spread = this.radialSpreadSpot(v, world, baseAnchor, 2.2, 4.8);
               if (hasWaterNearby(world, spread.getBlockX(), spread.getBlockY(), spread.getBlockZ(), 2)) {
                  Location drySpread = findNearestSafeDryGround(world, spread, baseAnchor, 10);
                  if (drySpread != null) {
                     spread = drySpread;
                  }
               }

               ws.assemblySpot = spread;
               ws.assemblySpotUntil = now + 10000L;
               dest = spread;
            }

            ws.target = dest;
            if (v.getLocation().distanceSquared(dest) > 6.25) {
               ws.state = TaskState.MOVE_TO_WORK;
               ws.detail = "Workshop";
               this.driveMove(v, dest, 0.5, ws);
            } else {
               ws.state = TaskState.IDLE;
               ws.detail = "No Jobs";
               this.holdStation(v, baseAnchor);
               if (this.tick % 20L == 0L) {
                  face(v, baseAnchor);
               }
            }
         } else {
            Location builderLoc = v.getLocation();
            if (ws.skippedJobId != -1L) {
               if (now < ws.skippedJobUntil) {
                  long skipId = ws.skippedJobId;
                  active.removeIf(candidate -> candidate.id() == skipId);
               } else {
                  ws.skippedJobId = -1L;
               }
            }

            if (active.isEmpty()) {
               ws.skippedJobId = -1L;
               ws.state = TaskState.PATROLLING;
               ws.detail = "Scouting Site";
               this.holdStation(v, v.getLocation());
               return;
            }

            active.sort(
               Comparator.<BuildJob, Boolean>comparing(candidate -> !candidate.blueprint().equals("repair"))
                  .thenComparingDouble(candidate -> {
                     double dx = candidate.siteX() + 0.5 - builderLoc.getX();
                     double dz = candidate.siteZ() + 0.5 - builderLoc.getZ();
                     return dx * dx + dz * dz;
                  })
                  .thenComparingLong(BuildJob::createdAt)
                  .thenComparingLong(BuildJob::id)
            );
            BuildJob job = active.get(0);
            Location activeLoc = this.construction.builderWorkTarget(world, job, v.getLocation());
            if (isBadTarget(ws, activeLoc, now)) {
               this.construction.noteBadWorkTarget(job.id(), activeLoc, now + 120000L);
               activeLoc = this.construction.builderWorkTarget(world, job, v.getLocation());
            }

            for (int i = 1; i < active.size() && isBadTarget(ws, activeLoc, now); i++) {
               BuildJob alternative = active.get(i);
               Location alternativeLoc = this.construction.builderWorkTarget(world, alternative, v.getLocation());
               if (isBadTarget(ws, alternativeLoc, now)) {
                  this.construction.noteBadWorkTarget(alternative.id(), alternativeLoc, now + 120000L);
                  alternativeLoc = this.construction.builderWorkTarget(world, alternative, v.getLocation());
               }

               if (!isBadTarget(ws, alternativeLoc, now)) {
                  job = alternative;
                  activeLoc = alternativeLoc;
               }
            }

            int idx = Math.min(job.nextBlock(), Math.max(0, job.plan().size() - 1));
            ws.target = activeLoc;
            Location workLoc;
            if (!job.plan().isEmpty()) {
               BlockTask curTask = job.plan().get(idx);
               workLoc = new Location(world, curTask.x() + 0.5, Math.max(job.siteY(), curTask.y()), curTask.z() + 0.5);
            } else {
               workLoc = activeLoc;
            }

            boolean isSpanOrWall = BlueprintPlanner.isAdaptiveBlueprint(job.blueprint()) || job.kind() == StructureKind.WALL;
            double workDistSq = isSpanOrWall ? 324.0 : (job.blueprint().contains("road") ? 64.0 : 64.0);
            boolean isRepair = job.blueprint().equals("repair");
            IndustryService industry = this.economy != null ? this.economy.industry() : null;
            if (!isRepair && industry != null && industry.toolsOf(polity) > 0 && ws.toolJobId != job.id()) {
               Location smithy = this.findBuildingAnchor(world, polity, "smithy", "blacksmith-yard");
               if (smithy == null) {
                  ws.toolJobId = job.id();
               } else if (ws.toolFetchStartedAt == 0L) {
                  ws.toolFetchStartedAt = now;
               } else if (v.getLocation().distanceSquared(smithy) <= 25.0) {
                  ws.toolJobId = job.id();
                  ws.toolFetchStartedAt = 0L;
                  ws.target = smithy;
                  ws.state = TaskState.WORKING;
                  ws.detail = "Collecting Tools";
                  this.holdStation(v, smithy);
                  this.swing(v);
                  world.playSound(smithy, Sound.ITEM_ARMOR_EQUIP_IRON, 0.5F, 1.0F);
                  return;
               } else if (now - ws.toolFetchStartedAt > 15000L) {
                  ws.toolJobId = job.id();
                  ws.toolFetchStartedAt = 0L;
               } else {
                  ws.target = smithy;
                  ws.state = TaskState.MOVE_TO_WORK;
                  ws.detail = "Collecting Tools";
                  this.driveMove(v, smithy, 0.56, ws);
                  return;
               }
            }

            if (v.getLocation().distanceSquared(activeLoc) > workDistSq) {
               if (ws.workStallJob != job.id()) {
                  ws.workStallJob = job.id();
                  ws.workStallAt = now;
               } else if (now - ws.workStallAt > 25000L) {
                  this.construction.noteBadWorkTarget(job.id(), activeLoc, now + 120000L);
                  markBadTarget(ws, activeLoc, now + 60000L);
                  ws.skippedJobId = job.id();
                  ws.skippedJobUntil = now + 60000L;
                  ws.workStallJob = -1L;
                  ws.workStallAt = 0L;
                  ws.target = null;
                  ws.state = TaskState.PATROLLING;
                  ws.detail = "Scouting Site";
                  this.holdStation(v, v.getLocation());
                  return;
               }

               Location moveDest = activeLoc;
               if (isBadTarget(ws, activeLoc, now)) {
                  double approachRadius = Math.max(3.0, Math.sqrt(workDistSq) - 1.5);
                  moveDest = this.workApproachSpot(v, world, activeLoc, approachRadius, ws, now);
               }

               if (moveDest == null) {
                  this.construction.noteBadWorkTarget(job.id(), activeLoc, now + 120000L);
                  this.construction.releaseStalledJob(job.id());
                  ws.target = null;
                  ws.state = TaskState.PATROLLING;
                  ws.detail = "Scouting Site";
                  this.holdStation(v, v.getLocation());
                  return;
               }

               ws.target = moveDest;
               ws.state = TaskState.MOVE_TO_WORK;
               ws.detail = isRepair ? "To Rebuild Damage" : "To " + BlueprintPlanner.displayName(job.blueprint());
               this.driveMove(v, moveDest, 0.58, ws);
            } else {
               ws.workStallJob = -1L;
               ws.workStallAt = 0L;
               ws.state = TaskState.WORKING;
               ws.detail = isRepair ? "Rebuilding" : "Building " + BlueprintPlanner.displayName(job.blueprint());
               this.holdStation(v, workLoc);
               if (this.tick % 3L == 0L) {
                  this.swing(v);
               }
            }
         }
      }
   }

   private Location workApproachSpot(Villager v, World world, Location activeLoc, double workRadius, VillagerBehaviorService.WorkerState ws, long now) {
      if (v == null || world == null || activeLoc == null || !world.equals(v.getWorld())) {
         return null;
      }

      Location from = v.getLocation();
      int ax = activeLoc.getBlockX();
      int ay = activeLoc.getBlockY();
      int az = activeLoc.getBlockZ();
      int range = (int)Math.floor(workRadius);
      List<double[]> candidates = new ArrayList<>();
      for (int dx = -range; dx <= range; dx++) {
         for (int dz = -range; dz <= range; dz++) {
            if (dx * dx + dz * dz > workRadius * workRadius) {
               continue;
            }

            int x = ax + dx;
            int z = az + dz;
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
               continue;
            }

            double toBuilderSq = Math.pow(x + 0.5 - from.getX(), 2.0) + Math.pow(z + 0.5 - from.getZ(), 2.0);
            for (int dy = -3; dy <= 3; dy++) {
               int y = ay + dy;
               if (isSafeStandSpot(world, x, y, z)) {
                  if (!isBadTarget(ws, new Location(world, x + 0.5, y, z + 0.5), now)) {
                     candidates.add(new double[]{toBuilderSq, x, y, z});
                  }
                  break;
               }
            }
         }
      }

      candidates.sort(Comparator.comparingDouble(candidate -> candidate[0]));
      Pathfinder pathfinder = v.getPathfinder();
      int attempts = Math.min(candidates.size(), 6);
      for (int i = 0; i < attempts; i++) {
         double[] candidate = candidates.get(i);
         Location spot = new Location(world, candidate[1] + 0.5, candidate[2], candidate[3] + 0.5);
         if (pathfinder.moveTo(spot, 0.58) && pathfinder.hasPath() && pathEndsNear(pathfinder, spot)) {
            return spot;
         }
      }

      return null;
   }

   private boolean foodCrewExempt(Polity polity, RoleType role) {
      if (role != RoleType.FARMER && role != RoleType.HAULER && role != RoleType.LUMBERJACK) {
         return false;
      }

      return this.settlements.get(polity).food() < 12;
   }

   static int forageSearchRadius(int radiusChunks) {
      return Math.min(64, Math.max(32, radiusChunks * 24));
   }

   private void runLumberjack(Villager v, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws, long now) {
      if (ws.carryingResource != null) {
         ws.expeditionResource = null;
         ws.expeditionTarget = null;
         ws.detail = "Deliver Wood";
         this.deliverToStorage(v, polity, world, ContainerRole.WAREHOUSE, ws);
      } else {
         Material curTargetMat = ws.target != null && world.isChunkLoaded(ws.target.getBlockX() >> 4, ws.target.getBlockZ() >> 4)
            ? ws.target.getBlock().getType()
            : Material.AIR;
         boolean validTarget = ws.target != null
            && (
               (Tag.LOGS.isTagged(curTargetMat) || isForageableWoodScrap(curTargetMat)) && !this.construction.isStructureBlock(ws.target)
                  || curTargetMat == Material.STONECUTTER
            );
         if (!validTarget) {
            ws.target = null;
            ws.workTicks = 0;
            if (now >= ws.nextScanAt) {
               int searchRadius = forageSearchRadius(polity.radiusChunks());
               ws.target = this.findNaturalLog(polity.id(), world, center, searchRadius, now);
               if (ws.target == null) {
                  ws.target = this.findWoodScrap(world, center, searchRadius);
               }

               if (ws.target == null) {
                  ws.nextScanAt = now + 4000L;
               }
            }

            if (ws.target == null) {
               this.triggerAutoExpand(polity, world, now);
               Location yard = this.findBuildingAnchor(world, polity, "lumberyard");
               Location post = yard != null ? yard : this.getSpreadPost(v, polity, world, center, 12.0, 24.0);
               ws.state = TaskState.PATROLLING;
               ws.detail = "No Timber";
               if (v.getLocation().distanceSquared(post) > 9.0) {
                  this.driveMove(v, post, 0.48, ws);
               } else {
                  this.holdStation(v, post);
               }

               return;
            }
         }

         if (v.getLocation().distanceSquared(ws.target) > 10.5) {
            ws.state = TaskState.MOVE_TO_WORK;
            ws.detail = isForageableWoodScrap(curTargetMat) ? "Foraging Sticks" : "To Tree";
            this.driveMove(v, ws.target, 0.54, ws);
         } else {
            Block base = ws.target.getBlock();
            boolean isScrap = isForageableWoodScrap(base.getType());
            ws.state = TaskState.WORKING;
            ws.detail = isScrap ? "Foraging Sticks" : "Chopping";
            ws.workTicks++;
            this.holdStation(v, ws.target);
            this.swing(v);
            world.spawnParticle(Particle.BLOCK, ws.target.clone().add(0.5, 0.5, 0.5), 5, 0.25, 0.25, 0.25, base.getBlockData());
            world.playSound(ws.target, isScrap ? Sound.BLOCK_GRASS_HIT : Sound.BLOCK_WOOD_HIT, 0.5F, 0.95F);
            if (ws.workTicks >= (isScrap ? 2 : 3)) {
               Material logType = base.getType();
               int felled = 0;
               int yardTier = this.construction.buildingTier(polity.id(), "lumberyard");
               Location worked = ws.target;
               ws.target = null;
               ws.workTicks = 0;
               if (isScrap && worked != null && !this.isProtectedVillageBlock(worked)) {
                  base.setType(Material.AIR, false);
                  world.playSound(worked, Sound.BLOCK_GRASS_BREAK, 0.6F, 0.95F);
                  ws.carryingResource = "wood";
                  ws.carryAmount = Math.min(12, 2 + yardTier);
                  this.settlements.logHarvest(polity.id(), "wood", worked.getBlockX(), worked.getBlockY(), worked.getBlockZ());
               } else if (worked != null && Tag.LOGS.isTagged(logType) && !this.isProtectedVillageBlock(worked)) {
                  felled = this.fellTreeColumn(world, center, polity.id(), base.getX(), base.getY(), base.getZ(), logType);
                  if (felled > 0) {
                     this.settlements.logHarvest(polity.id(), "wood", base.getX(), base.getY(), base.getZ());
                     world.playSound(worked, Sound.BLOCK_WOOD_BREAK, 0.65F, 0.95F);
                     int baseYield = Math.max(1, this.plugin.getConfig().getInt("economy.lumberjack-log-yield", 6));
                     ws.carryingResource = "wood";
                     ws.carryAmount = Math.max(1, Math.min(18, Math.min(baseYield, felled * 2) + yardTier));
                  }
               }
            }
         }
      }
   }

   private boolean isProtectedVillageBlock(Location loc) {
      return loc != null && loc.getWorld() != null
         ? this.construction.isStructureBlock(loc)
            || this.construction.isInsideAnyFootprint(loc, 1)
            || this.vanillaScanner != null && this.vanillaScanner.homeNear(loc, 3).isPresent()
         : false;
   }

   private int fellTreeColumn(World world, Location center, long polityId, int x, int baseY, int z, Material logType) {
      List<Location> logs = new ArrayList<>();
      Set<String> seen = new HashSet<>();
      Queue<int[]> queue = new ArrayDeque<>();
      int[][] dirs = new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
      queue.add(new int[]{x, baseY, z});

      while (!queue.isEmpty() && logs.size() < 96) {
         int[] cur = queue.poll();
         String key = cur[0] + ":" + cur[1] + ":" + cur[2];
         if (!seen.add(key)
            || Math.abs(cur[0] - x) > 6
            || Math.abs(cur[2] - z) > 6
            || cur[1] < baseY - 1
            || cur[1] > baseY + 24
            || !world.isChunkLoaded(cur[0] >> 4, cur[2] >> 4)) {
            continue;
         }

         Block b = world.getBlockAt(cur[0], cur[1], cur[2]);
         if (!Tag.LOGS.isTagged(b.getType()) || this.isProtectedVillageBlock(b.getLocation())) {
            continue;
         }

         logs.add(b.getLocation());
         for (int[] d : dirs) {
            queue.add(new int[]{cur[0] + d[0], cur[1] + d[1], cur[2] + d[2]});
         }
      }

      int felled = 0;
      for (Location loc : logs) {
         world.getBlockAt(loc).setType(Material.AIR, false);
         felled++;
      }

      if (felled > 0) {
         int leavesCleared = 0;

         for (Location loc : logs) {
            for (int dx = -2; dx <= 2 && leavesCleared < 600; dx++) {
               for (int dy = -2; dy <= 2 && leavesCleared < 600; dy++) {
                  for (int dz = -2; dz <= 2 && leavesCleared < 600; dz++) {
                     Block leaf = world.getBlockAt(loc.getBlockX() + dx, loc.getBlockY() + dy, loc.getBlockZ() + dz);
                     if (Tag.LEAVES.isTagged(leaf.getType()) && !this.isProtectedVillageBlock(leaf.getLocation())) {
                        leaf.setType(Material.AIR, false);
                        leavesCleared++;
                     }
                  }
               }
            }
         }
      }

      return felled;
   }

   private void runMiner(Villager v, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws, long now) {
      if (ws.carryingResource != null) {
         ws.expeditionResource = null;
         ws.expeditionTarget = null;
         ws.detail = "Deliver " + ws.carryingResource;
         this.deliverToStorage(v, polity, world, ContainerRole.WAREHOUSE, ws);
      } else {
         if (ws.target == null
            || !isMineableBlock(ws.target.getBlock().getType())
               && ws.target.getBlock().getType() != Material.GRINDSTONE
               && ws.target.getBlock().getType() != Material.STONECUTTER) {
            ws.target = null;
            ws.workTicks = 0;
            if (now >= ws.nextScanAt) {
               int searchRadius = Math.min(48, Math.max(24, polity.radiusChunks() * 14));
               ws.target = this.findMineStation(world, polity, center, searchRadius, now);
               if (ws.target != null
                  && Math.pow(ws.target.getBlockX() - center.getBlockX(), 2.0) + Math.pow(ws.target.getBlockZ() - center.getBlockZ(), 2.0) <= 784.0
                  && this.fillQuarryPit(world, ws.target.getBlockX(), ws.target.getBlockY(), ws.target.getBlockZ())) {
                  ws.target = null;
               }

               if (ws.target == null) {
                  Location shaft = this.findBuildingAnchor(world, polity, "mine-shaft", "lumberyard");
                  Location post = shaft != null ? shaft : this.getSpreadPost(v, polity, world, center, 24.0, 34.0);
                  ws.target = this.findStarterQuarry(world, polity, center, post);
                  if (ws.target == null) {
                     ws.nextScanAt = now + 4000L;
                  }
               }
            }

            if (ws.target == null) {
               this.triggerAutoExpand(polity, world, now);
               Location shaft = this.findBuildingAnchor(world, polity, "mine-shaft", "lumberyard");
               Location post = shaft != null ? shaft : this.getSpreadPost(v, polity, world, center, 10.0, 18.0);
               ws.state = TaskState.PATROLLING;
               ws.detail = "Quarry";
               if (v.getLocation().distanceSquared(post) > 9.0) {
                  this.driveMove(v, post, 0.52, ws);
               } else {
                  this.holdStation(v, post);
               }

               return;
            }
         }

         if (v.getLocation().distanceSquared(ws.target) > 10.5) {
            ws.state = TaskState.MOVE_TO_WORK;
            ws.detail = "To Quarry";
            this.driveMove(v, ws.target, 0.52, ws);
         } else {
            ws.state = TaskState.WORKING;
            ws.detail = "Mining";
            ws.workTicks++;
            this.holdStation(v, ws.target);
            this.swing(v);
            Block block = ws.target.getBlock();
            Material broken = block.getType();
            if (broken.isBlock() && !broken.isAir()) {
               world.spawnParticle(Particle.BLOCK, ws.target.clone().add(0.5, 0.5, 0.5), 5, 0.25, 0.25, 0.25, block.getBlockData());
            } else {
               world.spawnParticle(Particle.CRIT, ws.target.clone().add(0.5, 0.5, 0.5), 3, 0.2, 0.2, 0.2, 0.02);
            }

            world.playSound(ws.target, Sound.BLOCK_STONE_HIT, 0.5F, 0.9F);
            if (ws.workTicks >= 3) {
               int mineTier = this.construction.buildingTier(polity.id(), "mine-shaft");
               boolean isIronOre = broken == Material.IRON_ORE || broken == Material.DEEPSLATE_IRON_ORE;
               boolean workFace = broken == Material.GRINDSTONE || broken == Material.STONECUTTER;
               Location worked = ws.target;
               ws.target = null;
               ws.workTicks = 0;
               if (worked != null && (workFace || isMineableBlock(broken) && !this.isProtectedVillageBlock(worked))) {
                  if (!workFace) {
                     block.setType(Material.DIRT, false);
                     world.playSound(worked, Sound.BLOCK_GRASS_PLACE, 0.55F, 1.05F);
                  }
                  if (isIronOre) {
                     ws.carryingResource = "iron";
                     ws.carryAmount = Math.max(1, 1 + mineTier);
                     this.settlements.logHarvest(polity.id(), "iron", worked.getBlockX(), worked.getBlockY(), worked.getBlockZ());
                  } else {
                     int baseYield = Math.max(1, this.plugin.getConfig().getInt("economy.miner-stone-yield", 6));
                     ws.carryingResource = "stone";
                     ws.carryAmount = baseYield + mineTier;
                     this.settlements.logHarvest(polity.id(), "stone", worked.getBlockX(), worked.getBlockY(), worked.getBlockZ());
                  }
               }
            }
         }
      }
   }

   private void runFarmer(Villager v, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws, long now) {
      if (ws.carryingResource != null) {
         if ("grain".equals(ws.carryingResource)) {
            ws.detail = "Deliver Grain";
            this.deliverGrain(v, polity, world, ws);
         } else {
            ws.detail = "Deliver Food";
            this.deliverToStorage(v, polity, world, ContainerRole.GRANARY, ws);
         }
      } else {
         Map<String, Long> visited = this.recentCropVisited.computeIfAbsent(v.getUniqueId(), k -> new HashMap<>());
         Location curLoc = v.getLocation();
         boolean validTarget = ws.target != null
            && ws.target.getWorld() != null
            && ws.target.getWorld().equals(world)
            && world.isChunkLoaded(ws.target.getBlockX() >> 4, ws.target.getBlockZ() >> 4)
            && (
               isMatureCrop(ws.target.getBlock())
                  || isEmptyFarmland(ws.target.getBlock())
                  || isTillableSoil(ws.target.getBlock())
                  || isAnyCropOrComposter(ws.target.getBlock())
                  || isSeedGrass(ws.target.getBlock())
            );
         boolean lowPriorityTarget = validTarget && !isMatureCrop(ws.target.getBlock()) && !isEmptyFarmland(ws.target.getBlock());
         if (!validTarget || lowPriorityTarget && now >= ws.nextScanAt) {
            if (!validTarget) {
               ws.target = null;
               ws.workTicks = 0;
            }

            if (now >= ws.nextScanAt) {
               int searchRadius = Math.min(32, Math.max(20, polity.radiusChunks() * 10));
               VillagerBehaviorService.FarmTargets found = this.scanFarmTargets(world, curLoc, center, searchRadius, visited, now);
               if (found.mature() != null) {
                  ws.target = found.mature();
                  ws.detail = "To Harvest";
                  ws.workTicks = 0;
               } else if (found.emptyFarmland() != null) {
                  ws.target = found.emptyFarmland();
                  ws.detail = "Planting";
                  ws.workTicks = 0;
               } else if (found.dirtToHoe() != null) {
                  ws.target = found.dirtToHoe();
                  ws.detail = "Hoeing Soil";
                  ws.workTicks = 0;
               } else if (!validTarget) {
                  ws.target = found.growingOrComposter();
                  ws.detail = ws.target != null ? "Tending Crops" : "Field Check";
                  ws.workTicks = 0;
                  if (ws.target == null && !this.hasSeedStock(polity)) {
                     ws.target = this.findSeedGrass(world, center, Math.min(16, searchRadius));
                     ws.detail = ws.target != null ? "Foraging Seed" : "Field Check";
                  }
               }

               ws.nextScanAt = now + (ws.target != null ? 1600L : 3500L);
            }
         }

         if (ws.target == null) {
            Location farm = this.findBuildingAnchor(world, polity, "farm-plot", "apiary-garden", "granary-mill", "windmill", "granary");
            Location dest = farm != null ? this.radialSpreadSpot(v, world, farm, 1.5, 4.5) : this.getSpreadPost(v, polity, world, center, 8.0, 20.0);
            ws.state = TaskState.PATROLLING;
            ws.detail = "Field Check";
            this.driveMove(v, dest, 0.46, ws);
         } else if (curLoc.distanceSquared(ws.target) > 9.0) {
            ws.state = TaskState.MOVE_TO_WORK;
            this.driveMove(v, ws.target, 0.52, ws);
         } else {
            ws.state = TaskState.WORKING;
            ws.workTicks++;
            this.holdStation(v, ws.target);
            Block block = ws.target.getBlock();
            String blockKey = block.getX() + ":" + block.getY() + ":" + block.getZ();
            if (isSeedGrass(block)) {
               ws.detail = "Foraging Seed";
               this.swing(v);
               if (ws.workTicks >= 2) {
                  Material grass = block.getType();
                  block.setType(Material.AIR, false);
                  world.playSound(ws.target, Sound.BLOCK_GRASS_BREAK, 0.6F, 1.0F);
                  world.spawnParticle(Particle.BLOCK, ws.target.clone().add(0.5, 0.3, 0.5), 4, 0.2, 0.1, 0.2, grass.createBlockData());
                  this.creditSeedHarvest(polity, block.getX(), block.getY(), block.getZ());
                  visited.put(blockKey, now + 5000L);
                  ws.target = null;
                  ws.workTicks = 0;
                  ws.nextScanAt = now + 300L;
               }
            } else if (isTillableSoil(block)) {
               ws.detail = "Hoeing Soil";
               this.swing(v);
               if (ws.workTicks >= 2) {
                  if (this.consumeSeedStock(polity)) {
                     block.setType(Material.FARMLAND, false);
                     world.spawnParticle(Particle.CRIT, ws.target.clone().add(0.5, 0.9, 0.5), 4, 0.2, 0.15, 0.2, 0.05);
                     world.playSound(ws.target, Sound.ITEM_HOE_TILL, 0.6F, 1.0F);
                     this.plantCropPlanted(polity, block);
                     visited.put(blockKey, now + 10000L);
                  } else {
                     visited.put(blockKey, now + 6000L);
                  }

                  ws.target = null;
                  ws.workTicks = 0;
                  ws.nextScanAt = now + 500L;
               }
            } else if (isEmptyFarmland(block)) {
               ws.detail = "Planting";
               this.swing(v);
               if (ws.workTicks >= 1) {
                  if (this.consumeSeedStock(polity)) {
                     this.plantCropPlanted(polity, block);
                     world.spawnParticle(Particle.HAPPY_VILLAGER, ws.target.clone().add(0.5, 1.1, 0.5), 3, 0.2, 0.1, 0.2, 0.0);
                     world.playSound(ws.target, Sound.ITEM_CROP_PLANT, 0.5F, 1.0F);
                     visited.put(blockKey, now + 12000L);
                  } else {
                     visited.put(blockKey, now + 6000L);
                  }

                  ws.target = null;
                  ws.workTicks = 0;
                  ws.nextScanAt = now + 500L;
               }
            } else {
               if (!(block.getBlockData() instanceof Ageable age && Tag.CROPS.isTagged(block.getType()))) {
                  ws.detail = "Composting";
                  this.swing(v);
                  world.spawnParticle(Particle.COMPOSTER, ws.target.clone().add(0.5, 1.0, 0.5), 3, 0.2, 0.1, 0.2, 0.0);
                  if (ws.workTicks >= 3) {
                     visited.put(blockKey, now + 22000L);
                     ws.target = null;
                     ws.workTicks = 0;
                     ws.nextScanAt = now + 600L;
                  }
               } else if (age.getAge() >= age.getMaximumAge()) {
                  ws.detail = "Harvesting";
                  this.swing(v);
                  age.setAge(0);
                  block.setBlockData(age, false);
                  world.spawnParticle(Particle.HAPPY_VILLAGER, ws.target.clone().add(0.5, 0.5, 0.5), 4, 0.2, 0.2, 0.2, 0.0);
                  world.playSound(ws.target, Sound.BLOCK_CROP_BREAK, 0.6F, 1.0F);
                  int baseYield = Math.max(1, this.plugin.getConfig().getInt("economy.farmer-harvest-yield", 6));
                  int granaryTier = this.construction.buildingTier(polity.id(), "granary");
                  boolean hasApiary = this.construction.countCompleted(polity.id(), "apiary-garden") > 0;
                  int total = baseYield + granaryTier + (hasApiary ? 2 : 0);
                  boolean millAvailable = this.economy != null && this.economy.mill() != null;
                  ws.carryingResource = millAvailable ? "grain" : "food";
                  ws.carryAmount = total;
                  this.settlements.logHarvest(polity.id(), ws.carryingResource, block.getX(), block.getY(), block.getZ());
                  visited.put(blockKey, now + 20000L);
                  ws.target = null;
                  ws.workTicks = 0;
                  ws.nextScanAt = now + 500L;
               } else {
                  ws.detail = "Tending Crops";
                  this.swing(v);
                  boolean hasApiary = this.construction.countCompleted(polity.id(), "apiary-garden") > 0;
                  world.spawnParticle(hasApiary ? Particle.WAX_ON : Particle.HAPPY_VILLAGER, ws.target.clone().add(0.5, 0.6, 0.5), 2, 0.2, 0.1, 0.2, 0.0);
                  if (ws.workTicks >= 2) {
                     int growthStep = hasApiary ? 2 : 1;
                     age.setAge(Math.min(age.getMaximumAge(), age.getAge() + growthStep));
                     block.setBlockData(age, false);
                     visited.put(blockKey, now + 18000L);
                     ws.target = null;
                     ws.workTicks = 0;
                     ws.nextScanAt = now + 500L;
                  }
               }
            }
         }
      }
   }

   private void deliverGrain(Villager v, Polity polity, World world, VillagerBehaviorService.WorkerState ws) {
      if (ws.target == null) {
         ws.target = this.storage
            .findNearestContainer(world, polity.id(), v.getLocation(), ContainerRole.GRANARY)
            .or(() -> this.storage.findNearestContainer(world, polity.id(), v.getLocation(), null))
            .orElse(villageCenter(world, polity));
      }

      if (v.getLocation().distanceSquared(ws.target) > 9.0) {
         ws.state = TaskState.CARRY_TO_STORAGE;
         this.driveMove(v, ws.target, 0.54, ws);
         return;
      }

      ws.state = TaskState.DEPOSITING;
      this.holdStation(v, ws.target);
      this.swing(v);
      MillService mill = this.economy != null ? this.economy.mill() : null;
      int amount = ws.carryAmount;
      if (mill != null) {
         int credited = mill.addGrain(polity, amount);
         int excess = amount - credited;
         if (credited > 0
            && world.isChunkLoaded(ws.target.getBlockX() >> 4, ws.target.getBlockZ() >> 4)
            && ws.target.getBlock().getState(false) instanceof Container container) {
            int wheat = Math.min(credited, Material.WHEAT.getMaxStackSize());
            excess += credited - wheat;
            for (ItemStack leftover : container.getInventory().addItem(new ItemStack(Material.WHEAT, wheat)).values()) {
               world.dropItemNaturally(ws.target.clone().add(0.5, 1.0, 0.5), leftover);
            }
         }

         while (excess > 0) {
            int stack = Math.min(excess, Material.WHEAT.getMaxStackSize());
            world.dropItemNaturally(ws.target.clone().add(0.5, 1.0, 0.5), new ItemStack(Material.WHEAT, stack));
            excess -= stack;
         }
      } else if (this.storage.depositFromWorker(polity, "food", amount, ws.target)) {
         if (this.economy != null) {
            this.economy.onWorkerDelivery(polity, "food", amount);
         }
      }

      world.playSound(ws.target, Sound.BLOCK_CHEST_CLOSE, 0.45F, 1.1F);
      ws.carryingResource = null;
      ws.carryAmount = 0;
      ws.target = null;
      ws.workTicks = 0;
   }

   private void runSmith(Villager v, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws, long now) {
      int smithyTier = Math.max(this.construction.buildingTier(polity.id(), "smithy"), this.construction.buildingTier(polity.id(), "blacksmith-yard"));
      IndustryService industry = this.economy != null ? this.economy.industry() : null;
      if (ws.carryingResource != null) {
         ws.detail = "Deliver Iron";
         this.deliverToStorage(v, polity, world, ContainerRole.ARMORY, ws);
      } else if (smithyTier <= 0 || industry == null) {
         Location workshop = this.findBuildingAnchor(world, polity, "smithy", "blacksmith-yard");
         Location post = workshop != null ? workshop : this.getSpreadPost(v, polity, world, center, 6.0, 14.0);
         ws.state = TaskState.PATROLLING;
         ws.detail = "Seeking Forge";
         if (v.getLocation().distanceSquared(post) > 6.25) {
            this.driveMove(v, post, 0.46, ws);
         } else {
            this.holdStation(v, post);
         }
      } else {
         if (ws.target == null || !isForgeStation(ws.target.getBlock().getType())) {
            ws.target = null;
            ws.workTicks = 0;
            if (now >= ws.nextScanAt) {
               ws.target = this.findNearbyBlock(
                  world,
                  center,
                  34,
                  Material.BLAST_FURNACE,
                  Material.SMITHING_TABLE,
                  Material.ANVIL,
                  Material.FURNACE,
                  Material.GRINDSTONE,
                  Material.SMOKER,
                  Material.STONECUTTER,
                  Material.CAMPFIRE
               );
               if (ws.target == null) {
                  ws.nextScanAt = now + 3500L;
               }
            }

            if (ws.target == null) {
               Location workshop = this.findBuildingAnchor(world, polity, "smithy", "blacksmith-yard");
               Location post = workshop != null ? workshop : this.getSpreadPost(v, polity, world, center, 6.0, 14.0);
               ws.state = TaskState.PATROLLING;
               ws.detail = "To Forge";
               this.driveMove(v, post, 0.48, ws);
               return;
            }
         }

         if (v.getLocation().distanceSquared(ws.target) > 9.0) {
            ws.state = TaskState.MOVE_TO_WORK;
            ws.detail = "To Forge";
            this.driveMove(v, ws.target, 0.5, ws);
         } else {
            boolean hasIron = this.settlements.get(polity).iron() >= 1;
            ws.state = TaskState.WORKING;
            ws.detail = hasIron ? "Forging" : "Awaiting Iron";
            ws.workTicks++;
            this.holdStation(v, ws.target);
            this.swing(v);
            world.spawnParticle(Particle.FLAME, ws.target.clone().add(0.5, 0.9, 0.5), 3, 0.15, 0.1, 0.15, 0.01);
            world.spawnParticle(Particle.SMOKE, ws.target.clone().add(0.5, 1.0, 0.5), 2, 0.1, 0.1, 0.1, 0.01);
            world.playSound(ws.target, Sound.BLOCK_ANVIL_LAND, 0.35F, 1.25F);
            if (ws.workTicks >= 4) {
               ws.workTicks = 0;
               boolean arms = this.construction.buildingTier(polity.id(), "blacksmith-yard") > 0
                  && ws.target.getBlock().getType() == Material.BLAST_FURNACE;
               if (hasIron && industry.smithForge(polity, arms)) {
                  world.spawnParticle(Particle.CRIT, ws.target.clone().add(0.5, 1.0, 0.5), 4, 0.2, 0.2, 0.2, 0.02);
                  world.playSound(ws.target, Sound.BLOCK_ANVIL_USE, 0.55F, 1.1F);
               }
            }
         }
      }
   }

   private void runHauler(Villager v, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws) {
      if (ws.haulStack != null) {
         Location dest = ws.haulDest;
         if (dest == null || dest.getWorld() == null || !world.equals(dest.getWorld()) || !world.isChunkLoaded(dest.getBlockX() >> 4, dest.getBlockZ() >> 4)) {
            this.dropHaulStack(world, v.getLocation(), ws);
            ws.carryingResource = null;
            ws.carryAmount = 0;
            ws.target = null;
            ws.workTicks = 0;
            return;
         }

         ws.target = dest;
         if (v.getLocation().distanceSquared(dest) > 9.0) {
            ws.state = TaskState.CARRY_TO_STORAGE;
            ws.detail = "Hauling " + ws.carryingResource;
            this.driveMove(v, dest, 0.54, ws);
            return;
         }

         ws.state = TaskState.DEPOSITING;
         ws.detail = "Unloading Crate";
         this.holdStation(v, dest);
         this.swing(v);
         boolean siteDelivery = ws.haulCrateJobId > 0L && this.construction.addSiteCrate(ws.haulCrateJobId, 1);
         if (siteDelivery) {
            world.playSound(dest, Sound.BLOCK_WOOD_PLACE, 0.6F, 0.95F);
         } else {
            this.storeHaulStack(world, v, dest, ws);
            world.playSound(dest, Sound.BLOCK_CHEST_OPEN, 0.45F, 1.05F);
         }

         ws.haulCrateJobId = 0L;
         ws.haulStack = null;
         ws.haulDest = null;
         ws.carryingResource = null;
         ws.carryAmount = 0;
         ws.target = null;
         ws.workTicks = 0;
         return;
      }

      if (ws.target == null) {
         Location source = this.pickHaulSource(world, polity, v.getLocation());
         if (source == null) {
            Location standby = this.storage.findNearestContainer(world, polity.id(), v.getLocation(), null)
               .orElse(this.getSpreadPost(v, polity, world, center, 8.0, 20.0));
            ws.state = TaskState.PATROLLING;
            ws.detail = "Waiting for Cargo";
            if (v.getLocation().distanceSquared(standby) > 9.0) {
               this.driveMove(v, standby, 0.46, ws);
            } else {
               this.holdStation(v, standby);
            }
            return;
         }

         ws.target = source;
         ws.workTicks = 0;
      }

      if (v.getLocation().distanceSquared(ws.target) > 9.0) {
         ws.state = TaskState.MOVE_TO_WORK;
         ws.detail = "Pickup";
         this.driveMove(v, ws.target, 0.52, ws);
         return;
      }

      ws.state = TaskState.WORKING;
      ws.detail = "Loading Crate";
      ws.workTicks++;
      this.holdStation(v, ws.target);
      this.swing(v);
      if (ws.workTicks >= 3) {
         this.withdrawHaulStack(world, polity, v, ws);
         ws.workTicks = 0;
         ws.target = null;
      }
   }

   private Location pickHaulSource(World world, Polity polity, Location from) {
      Location best = null;
      double bestDist = Double.MAX_VALUE;

      for (PolityContainer c : this.storage.containersOf(polity.id())) {
         if (!c.worldId().equals(world.getUID()) || !world.isChunkLoaded(c.x() >> 4, c.z() >> 4)) {
            continue;
         }

         Location loc = new Location(world, c.x() + 0.5, c.y(), c.z() + 0.5);
         double d = loc.distanceSquared(from);
         if (d < bestDist && this.hasHaulableStack(world, polity, c)) {
            bestDist = d;
            best = loc;
         }
      }

      return best;
   }

   private boolean hasHaulableStack(World world, Polity polity, PolityContainer source) {
      Block b = world.getBlockAt(source.x(), source.y(), source.z());
      if (!(b.getState(false) instanceof Container container)) {
         return false;
      }

      for (ItemStack stack : container.getInventory().getContents()) {
         if (stack != null && !stack.getType().isAir() && this.haulDestinationFor(world, polity, source, stack.getType()) != null) {
            return true;
         }
      }

      return false;
   }

   private Location haulDestinationFor(World world, Polity polity, PolityContainer source, Material material) {
      String resource = StorageService.resourceFor(material);
      if (resource == null) {
         return null;
      }

      ContainerRole wanted = haulRoleFor(resource);
      Location best = null;
      double bestDist = Double.MAX_VALUE;

      for (PolityContainer c : this.storage.containersOf(polity.id())) {
         if (c.key().equals(source.key()) || c.role() != wanted || !c.worldId().equals(world.getUID()) || !world.isChunkLoaded(c.x() >> 4, c.z() >> 4)) {
            continue;
         }

         Location loc = new Location(world, c.x() + 0.5, c.y(), c.z() + 0.5);
         double d = loc.distanceSquared(new Location(world, source.x() + 0.5, source.y(), source.z() + 0.5));
         if (d < bestDist) {
            bestDist = d;
            best = loc;
         }
      }

      return best;
   }

   private static ContainerRole haulRoleFor(String resource) {
      return switch (resource) {
         case "food" -> ContainerRole.GRANARY;
         case "iron" -> ContainerRole.ARMORY;
         default -> ContainerRole.WAREHOUSE;
      };
   }

   private void withdrawHaulStack(World world, Polity polity, Villager v, VillagerBehaviorService.WorkerState ws) {
      PolityContainer source = this.storage.at(ws.target).orElse(null);
      if (source == null || !(ws.target.getBlock().getState(false) instanceof Container container)) {
         return;
      }

      ItemStack[] contents = container.getInventory().getContents();

      for (int slot = 0; slot < contents.length; slot++) {
         ItemStack stack = contents[slot];
         if (stack == null || stack.getType().isAir()) {
            continue;
         }

         Location dest = this.haulDestinationFor(world, polity, source, stack.getType());
         if (dest == null) {
            continue;
         }

         String resource = StorageService.resourceFor(stack.getType());
         if (resource == null) {
            continue;
         }

         long crateJob = "wood".equals(resource) || "stone".equals(resource)
            ? this.construction.jobNeedingCrate(polity.id(), world.getUID())
            : -1L;
         if (crateJob > 0L) {
            Location dropSpot = this.construction.siteCrateDropSpot(crateJob, world);
            if (dropSpot != null) {
               int take = Math.min(2, stack.getAmount());
               ItemStack moved = stack.clone();
               moved.setAmount(take);
               if (stack.getAmount() <= take) {
                  container.getInventory().setItem(slot, null);
               } else {
                  stack.setAmount(stack.getAmount() - take);
                  container.getInventory().setItem(slot, stack);
               }

               ws.haulStack = moved;
               ws.haulDest = dropSpot;
               ws.haulCrateJobId = crateJob;
               ws.carryingResource = resource;
               ws.carryAmount = take;
               return;
            }
         }

         ws.haulCrateJobId = 0L;
         ItemStack moved = stack.clone();
         container.getInventory().setItem(slot, null);
         ws.haulStack = moved;
         ws.haulDest = dest;
         ws.carryingResource = resource;
         ws.carryAmount = moved.getAmount();
         return;
      }
   }

   private void storeHaulStack(World world, Villager v, Location dest, VillagerBehaviorService.WorkerState ws) {
      ItemStack stack = ws.haulStack;
      if (stack == null) {
         return;
      }

      if (dest.getBlock().getState(false) instanceof Container container) {
         for (ItemStack leftover : container.getInventory().addItem(stack.clone()).values()) {
            world.dropItemNaturally(dest.clone().add(0.5, 1.0, 0.5), leftover);
         }
      } else {
         world.dropItemNaturally(dest.clone().add(0.5, 1.0, 0.5), stack.clone());
      }
   }

   private void dropHaulStack(World world, Location at, VillagerBehaviorService.WorkerState ws) {
      ItemStack stack = ws.haulStack;
      if (stack != null) {
         world.dropItemNaturally(at.clone().add(0.5, 1.0, 0.5), stack.clone());
         ws.haulStack = null;
      }

      ws.haulDest = null;
      ws.haulCrateJobId = 0L;
   }

   private boolean runLaborGuardDuty(
      Mob mover, Mob guardEntity, Polity polity, World world, double chaseSpeed, double patrolSpeed, VillagerBehaviorService.WorkerState ws
   ) {
      if (this.jail == null) {
         return false;
      }

      JailService.LaborDuty duty = this.jail.laborDutyForGuard(guardEntity.getUniqueId());
      if (duty != null && duty.polityId() == polity.id()) {
         Player prisoner = this.plugin.getServer().getPlayer(duty.prisonerId());
         if (prisoner != null && !prisoner.isDead() && world.equals(prisoner.getWorld())) {
            boolean mounted = mover != guardEntity;
            double catchDistSq = mounted ? 16.0 : 12.25;
            double distSq = mover.getLocation().distanceSquared(prisoner.getLocation());
            ws.target = prisoner.getLocation();
            ws.phaseUntil = 0L;
            if (duty.fleeing()) {
               ws.state = TaskState.COMBAT;
               ws.detail = "Chasing Prisoner";
               face(guardEntity, prisoner.getEyeLocation());
               if (distSq <= catchDistSq && hasLineOfSight(mover, prisoner.getEyeLocation())) {
                  if (this.jail.catchFleeingConvict(polity, prisoner, guardEntity) && this.signBoard != null) {
                     this.signBoard.refreshPolity(polity);
                  }

                  return true;
               } else {
                  this.driveMove(mover, prisoner.getLocation(), chaseSpeed, ws);
                  if (mounted && this.tick % 4L == 0L) {
                     world.spawnParticle(Particle.CLOUD, mover.getLocation(), 2, 0.25, 0.05, 0.25, 0.01);
                  }

                  return true;
               }
            } else {
               ws.state = TaskState.PATROLLING;
               ws.detail = duty.arrived() ? "Guarding Labor" : "Escorting Prisoner";
               if (distSq > 25.0) {
                  double escortSpeed = mounted ? Math.max(patrolSpeed, 0.98) : Math.max(patrolSpeed, 0.56);
                  this.driveMove(mover, prisoner.getLocation(), escortSpeed, ws);
               } else {
                  this.holdStation(mover, prisoner.getEyeLocation());
               }

               return true;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private void runMilitia(
      Villager v,
      Polity polity,
      World world,
      Location center,
      boolean night,
      boolean rioting,
      boolean crackdown,
      List<Villager> polityVillagers,
      VillagerBehaviorService.WorldSnapshot snapshot,
      VillagerBehaviorService.WorkerState ws,
      long now
   ) {
      double leash = Math.max(24.0, this.plugin.getConfig().getDouble("crime.guard-leash-blocks", 52.0));
      double leashSq = leash * leash;
      double chaseSpeed = Math.max(0.48, Math.min(0.76, this.plugin.getConfig().getDouble("crime.militia-chase-speed", 0.68)));
      double basePatrol = Math.max(0.42, Math.min(0.58, this.plugin.getConfig().getDouble("crime.militia-patrol-speed", 0.48)));
      double patrolSpeed = night ? Math.max(basePatrol, 0.54) : basePatrol;
      boolean sleepTime = night || world.isThundering();
      if (!this.runLaborGuardDuty(v, v, polity, world, chaseSpeed, patrolSpeed, ws)) {
         boolean atWar = this.warfare != null && this.warfare.isAtWarAny(polity.id());
         double combatLeash = leash + 24.0;
         LivingEntity threat = this.resolveGuardTarget(v, polity, world, center, night, false, snapshot, ws, now);
         if (threat == null || !atWar && !(v.getLocation().distanceSquared(center) <= combatLeash * combatLeash)) {
            if (!atWar && !(v.getLocation().distanceSquared(center) <= combatLeash * combatLeash)
               || !this.respondToThreatAlarm(v, v, polity, world, chaseSpeed, ws, now)) {
               if (!atWar && (v.getLocation().distanceSquared(center) > leashSq || v.getLocation().getBlockY() < center.getBlockY() - 6)) {
                  ws.state = TaskState.RETREAT;
                  ws.detail = "Returning";
                  ws.target = center;
                  ws.phaseUntil = 0L;
                  this.driveMove(v, center, 0.58, ws);
               } else if (crackdown && this.politics != null && !night && this.politics.isProtesting(polity.id())) {
                  Location plaza = this.politics.protestRallySpot(polity, world);
                  ws.state = TaskState.COMBAT;
                  ws.detail = "Crackdown";
                  ws.target = plaza;
                  if (v.getLocation().distanceSquared(plaza) > 25.0) {
                     this.driveMove(v, plaza, chaseSpeed, ws);
                  }

                  if (now - ws.lastAttackAt >= 1200L) {
                     Leadership lead = this.leadership.get(polity);

                     for (Villager other : polityVillagers) {
                        if (!other.isDead()
                           && other.isAdult()
                           && !other.equals(v)
                           && !(other.getLocation().distanceSquared(v.getLocation()) > 11.56)
                           && !this.roles.hasRole(other, RoleType.MILITIA, polity.id())
                           && !this.roles.hasRole(other, RoleType.HORSE_GUARD, polity.id())
                           && (lead.leaderId() == null || !lead.leaderId().equals(other.getUniqueId()))
                           && (this.jail == null || !this.jail.isVillagerJailed(other.getUniqueId()))) {
                           ws.lastAttackAt = now;
                           this.swing(v);
                           other.damage(2.0, v);
                           other.setVelocity(safeKnockback(v.getLocation(), other.getLocation(), 0.42, 0.2));
                           world.spawnParticle(Particle.CRIT, other.getEyeLocation(), 4, 0.2, 0.2, 0.2, 0.04);
                           break;
                        }
                     }
                  }
               } else if (rioting) {
                  Location defendSpot = this.politics != null ? this.politics.leaderHouseAnchor(polity, world) : null;
                  if (defendSpot == null) {
                     Villager leader = this.findLeaderVillager(polity, world);
                     defendSpot = leader != null ? leader.getLocation() : center;
                  }

                  boolean hasJail = this.construction.findFootprint(polity.id(), "jail-house").isPresent();
                  ws.state = TaskState.COMBAT;
                  ws.detail = hasJail ? "Arresting Rioters" : "Defending Leader";
                  ws.target = defendSpot;
                  boolean swung = false;
                  if (now - ws.lastAttackAt >= 1200L) {
                     Leadership lead = this.leadership.get(polity);

                     for (Villager other : polityVillagers) {
                        if (!other.isDead()
                           && other.isAdult()
                           && !other.equals(v)
                           && !(other.getLocation().distanceSquared(v.getLocation()) > 12.25)
                           && !this.roles.hasRole(other, RoleType.MILITIA, polity.id())
                           && !this.roles.hasRole(other, RoleType.HORSE_GUARD, polity.id())
                           && (lead.leaderId() == null || !lead.leaderId().equals(other.getUniqueId()))
                           && (this.jail == null || !this.jail.isVillagerJailed(other.getUniqueId()))) {
                           ws.lastAttackAt = now;
                           swung = true;
                           this.swing(v);
                           if (hasJail && this.jail != null && Math.random() < 0.45 && this.jail.arrestVillager(polity, other, OffenseType.ASSAULT)) {
                              world.spawnParticle(Particle.HAPPY_VILLAGER, other.getEyeLocation(), 4, 0.25, 0.2, 0.25, 0.0);
                              if (this.politics != null) {
                                 String label = this.chainOfCommand != null && v.getUniqueId().equals(this.chainOfCommand.commanderId(polity.id()))
                                    ? "Captain of the Guard"
                                    : "Militia";
                                 this.politics.onRioterArrested(polity, world, label);
                              }
                           } else {
                              double riotDmg = 3.0 * (this.politics != null ? this.politics.guardDamageMultiplier(polity.id()) : 1.0);
                              if (this.isNearOfficer(v, polity.id(), polityVillagers, true, 14.0)) {
                                 riotDmg *= 1.18;
                              }

                              other.damage(riotDmg, v);
                              other.setVelocity(safeKnockback(v.getLocation(), other.getLocation(), 0.45, 0.2));
                              world.spawnParticle(Particle.CRIT, other.getEyeLocation(), 4, 0.2, 0.2, 0.2, 0.04);
                           }
                           break;
                        }
                     }
                  }

                  if (swung || !this.tryExtinguishNearbyFire(v, v, polity, world, center, ws, chaseSpeed)) {
                     if (v.getLocation().distanceSquared(defendSpot) > 64.0) {
                        this.driveMove(v, defendSpot, chaseSpeed, ws);
                     }
                  }
               } else if (!this.tryExtinguishNearbyFire(v, v, polity, world, center, ws, Math.max(patrolSpeed, 0.62))) {
                  boolean martialLaw = this.politics != null && this.politics.activeDecree(polity.id()) == PoliticsService.RulerDecree.MARTIAL_LAW;
                  if (sleepTime && !rioting && !crackdown && !martialLaw && !this.isNightWatch(v, polityVillagers, RoleType.MILITIA, polity.id())) {
                     this.runSleep(v, polity, world, center, ws);
                  } else {
                     if (night && this.tick % 10L == 0L) {
                        AttributeInstance maxHp = v.getAttribute(Attribute.MAX_HEALTH);
                        double cap = maxHp != null ? maxHp.getValue() : 34.0;
                        if (v.getHealth() < cap) {
                           v.setHealth(Math.min(cap, v.getHealth() + 1.5));
                        }
                     }

                     boolean isCaptain = this.chainOfCommand != null && v.getUniqueId().equals(this.chainOfCommand.commanderId(polity.id()));
                     if (isCaptain && (martialLaw || this.settlements.get(polity).unrest() >= 45)) {
                        Location post = this.politics != null ? this.politics.leaderHouseAnchor(polity, world) : null;
                        if (post == null) {
                           post = this.findBuildingAnchor(world, polity, "war-hq", "barracks");
                        }

                        if (post != null) {
                           ws.state = TaskState.PATROLLING;
                           ws.detail = martialLaw ? "Curfew Command" : "Guarding Leader";
                           if (v.getLocation().distanceSquared(post) > 25.0) {
                              this.driveMove(v, post, patrolSpeed, ws);
                           } else {
                              this.holdStation(v, post);
                           }

                           return;
                        }
                     }

                     VillagerBehaviorService.CachedPatrolRoutes routes = this.patrolRoutes(world, polity, center, now);
                     this.stepPatrolWaypoint(
                        v,
                        v,
                        routes.interior(),
                        center,
                        ws,
                        now,
                        false,
                        martialLaw ? "Curfew Patrol" : (night ? "Night Watch" : "Home & Gate Patrol"),
                        "On Watch",
                        patrolSpeed,
                        3
                     );
                  }
               }
            }
         } else {
            ws.state = TaskState.COMBAT;
            ws.detail = "Engaging";
            ws.target = threat.getLocation();
            ws.phaseUntil = 0L;
            ws.stickyTargetId = threat.getUniqueId();
            ws.stickyTargetUntil = now + 5000L;
            double distSq = v.getLocation().distanceSquared(threat.getLocation());
            gentleLookAt(v, threat.getEyeLocation());
            boolean hasLos = hasLineOfSight(v, threat.getEyeLocation());
            if (threat instanceof Player p && this.jail != null && !this.jail.isJailed(p.getUniqueId())) {
               if (this.jail.isFleeingLaborFor(polity.id(), p.getUniqueId())) {
                  if (distSq <= 12.25 && (hasLos || distSq <= 6.25) && this.jail.catchFleeingConvict(polity, p, v)) {
                     if (this.signBoard != null) {
                        this.signBoard.refreshPolity(polity);
                     }

                     return;
                  }

                  this.driveMove(v, p.getLocation(), chaseSpeed, ws);
                  return;
               }

               if (distSq <= 9.0 && (hasLos || distSq <= 5.25)) {
                  boolean arrestable = this.crimeResponse != null && this.crimeResponse.shouldArrest(polity.id(), p.getUniqueId());
                  if (arrestable && this.jail.arrest(polity, p)) {
                     if (this.signBoard != null) {
                        this.signBoard.refreshPolity(polity);
                     }

                     return;
                  }
               }
            }

            if (threat instanceof Villager outlaw
               && this.roles.polityOf(outlaw).orElse(-1L) == polity.id()
               && (this.roles.isFugitive(outlaw) || this.crimeResponse != null && this.crimeResponse.isWantedVillager(outlaw.getUniqueId()))) {
               if (this.jail != null && distSq <= 9.0 && (hasLos || distSq <= 5.25)) {
                  OffenseType offense = this.crimeResponse != null ? this.crimeResponse.wantedVillagerOffense(outlaw.getUniqueId()) : OffenseType.ASSAULT;
                  if (this.jail.arrestVillager(polity, outlaw, offense)) {
                     if (this.signBoard != null) {
                        this.signBoard.refreshPolity(polity);
                     }

                     return;
                  }
               }

               this.driveMove(v, outlaw.getLocation(), chaseSpeed, ws);
               return;
            }

            if (!(distSq > 6.25) && hasLos) {
               this.holdStation(v, threat.getEyeLocation());
               long cooldown = Math.max(400L, this.plugin.getConfig().getLong("crime.militia-attack-cooldown-millis", 1050L));
               if (now - ws.lastAttackAt >= cooldown) {
                  ws.lastAttackAt = now;
                  int barracksTier = this.construction.buildingTier(polity.id(), "barracks");
                  int yardBonus = this.construction.buildingTier(polity.id(), "training-yard") > 0 ? 1 : 0;
                  int smithBonus = Math.max(
                     this.construction.buildingTier(polity.id(), "smithy"), this.construction.buildingTier(polity.id(), "blacksmith-yard")
                  );
                  double baseDmg = Math.max(2.0, this.plugin.getConfig().getDouble("crime.militia-damage", 5.5));
                  double dmg = baseDmg + barracksTier + yardBonus * 2 + (smithBonus >= 2 ? 1.0 : 0.0);
                  if (this.politics != null) {
                     dmg *= this.politics.guardDamageMultiplier(polity.id());
                  }

                  if (this.isNearOfficer(v, polity.id(), polityVillagers, true, 14.0)) {
                     dmg *= 1.18;
                  }

                  this.swing(v);
                  threat.damage(dmg, v);
                  threat.setVelocity(safeKnockback(v.getLocation(), threat.getLocation(), 0.32, 0.16));
                  world.playSound(v.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.7F, 1.0F);
                  world.spawnParticle(Particle.CRIT, threat.getLocation().add(0.0, 1.0, 0.0), 5, 0.25, 0.25, 0.25, 0.08);
               }
            } else {
               ws.detail = hasLos ? "Pursuing" : "Closing In";
               this.driveMove(v, threat.getLocation(), chaseSpeed, ws);
            }
         }
      }
   }

   private boolean runSelfDefense(
      Villager v,
      Polity polity,
      World world,
      Location center,
      boolean night,
      List<Villager> polityVillagers,
      List<IronGolem> polityGolems,
      VillagerBehaviorService.WorldSnapshot snapshot,
      VillagerBehaviorService.WorkerState ws,
      long now
   ) {
      LivingEntity threat = null;
      double bestDistSq = Double.MAX_VALUE;
      Location vLoc = v.getLocation();
      UUID attackerId = this.lastDamagedByPlayerId.get(v.getUniqueId());
      Long attackedAt = this.lastDamagedByPlayerAt.get(v.getUniqueId());
      if (attackerId != null && attackedAt != null) {
         if (now - attackedAt > 10000L) {
            this.lastDamagedByPlayerId.remove(v.getUniqueId());
            this.lastDamagedByPlayerAt.remove(v.getUniqueId());
         } else {
            Player attacker = this.plugin.getServer().getPlayer(attackerId);
            if (attacker != null
               && !attacker.isDead()
               && attacker.getWorld().equals(world)
               && attacker.getGameMode() != GameMode.CREATIVE
               && attacker.getGameMode() != GameMode.SPECTATOR
               && (this.jail == null || !this.jail.isJailed(attacker.getUniqueId()))) {
               double dSq = attacker.getLocation().distanceSquared(vLoc);
               if (dSq <= 196.0) {
                  threat = attacker;
                  bestDistSq = dSq;
               }
            } else {
               this.lastDamagedByPlayerId.remove(v.getUniqueId());
               this.lastDamagedByPlayerAt.remove(v.getUniqueId());
            }
         }
      }

      if (threat == null) {
         UUID mobAttackerId = this.lastDamagedByEntityId.get(v.getUniqueId());
         Long mobAttackedAt = this.lastDamagedByEntityAt.get(v.getUniqueId());
         if (mobAttackerId != null && mobAttackedAt != null) {
            if (now - mobAttackedAt > 10000L) {
               this.lastDamagedByEntityId.remove(v.getUniqueId());
               this.lastDamagedByEntityAt.remove(v.getUniqueId());
            } else if (this.plugin.getServer().getEntity(mobAttackerId) instanceof LivingEntity le && !le.isDead() && le.getWorld().equals(world)) {
               double dSq = le.getLocation().distanceSquared(vLoc);
               if (dSq <= 196.0) {
                  threat = le;
                  bestDistSq = dSq;
               }
            } else {
               this.lastDamagedByEntityId.remove(v.getUniqueId());
               this.lastDamagedByEntityAt.remove(v.getUniqueId());
            }
         }
      }

      if (threat == null) {
         double maxRangeSq = 144.0;

         for (LivingEntity le : snapshot.potentialThreats()) {
            if (le != v && !le.isDead() && le instanceof Monster monster) {
               Location leLoc = monster.getLocation();
               if (!(Math.abs(leLoc.getY() - vLoc.getY()) > 6.0)) {
                  double dSq = leLoc.distanceSquared(vLoc);
                  if (!(dSq > maxRangeSq) && (monster.getTarget() == v || !(dSq > 49.0)) && dSq < bestDistSq) {
                     bestDistSq = dSq;
                     threat = monster;
                  }
               }
            }
         }
      }

      if (threat == null) {
         if (now >= ws.modeCommitUntil) {
            ws.combatTicks = 0;
            ws.committedDefenseMode = 0;
            if ("Self-Defense".equals(ws.detail)
               || "Falling Back".equals(ws.detail)
               || "Fleeing Strong Foe".equals(ws.detail)
               || "Fleeing to Shelter".equals(ws.detail)) {
               ws.state = TaskState.IDLE;
               ws.detail = "";
               ws.target = null;
               ws.lastPathDest = null;
            }
         }

         return false;
      } else {
         if (threat instanceof Monster) {
            this.reportThreatAlarm(polity.id(), threat);
         }

         if (v.isSleeping()) {
            v.wakeup();
            this.bedReservations.remove(v.getUniqueId());
         }

         RoleType role = this.roles.roleOf(v).orElse(null);
         boolean toughWorker = role == RoleType.SMITH || role == RoleType.MINER || role == RoleType.LUMBERJACK;
         boolean creeper = threat instanceof Creeper;
         boolean shouldFleeNow = creeper
            || v.getHealth() <= 10.0
            || this.isAttackerTooStrong(v, threat, polityVillagers)
            || threat instanceof Monster && !toughWorker && v.getHealth() < 16.0;
         if (ws.committedDefenseMode == 0 || now >= ws.modeCommitUntil || v.getHealth() <= 7.0 && ws.committedDefenseMode == 1) {
            ws.committedDefenseMode = shouldFleeNow ? 2 : 1;
            ws.modeCommitUntil = now + 6000L;
            ws.target = null;
         } else if (creeper && ws.committedDefenseMode != 2) {
            ws.committedDefenseMode = 2;
            ws.modeCommitUntil = now + 6000L;
            ws.target = null;
         }

         if (ws.committedDefenseMode == 2) {
            ws.state = TaskState.RETREAT;
            ws.detail = v.getHealth() <= 10.0 ? "Falling Back" : "Fleeing to Shelter";
            if (ws.target == null
               || ws.target.getWorld() == null
               || !ws.target.getWorld().equals(world)
               || ws.target.distanceSquared(threat.getLocation()) < 16.0) {
               Location safeAnchor = this.findShelterLocation(world, polity, center);
               double bestGuardSq = 1936.0;

               for (IronGolem g : polityGolems) {
                  if (!g.isDead()) {
                     double dSq = g.getLocation().distanceSquared(vLoc);
                     if (dSq < bestGuardSq && g.getLocation().distanceSquared(threat.getLocation()) > 16.0) {
                        bestGuardSq = dSq;
                        safeAnchor = g.getLocation();
                     }
                  }
               }

               for (Villager gv : polityVillagers) {
                  if (!gv.isDead()
                     && gv != v
                     && (this.roles.hasRole(gv, RoleType.HORSE_GUARD, polity.id()) || this.roles.hasRole(gv, RoleType.MILITIA, polity.id()))) {
                     double dSq = gv.getLocation().distanceSquared(vLoc);
                     if (dSq < bestGuardSq && gv.getLocation().distanceSquared(threat.getLocation()) > 16.0) {
                        bestGuardSq = dSq;
                        safeAnchor = gv.getLocation();
                     }
                  }
               }

               if (safeAnchor.distanceSquared(threat.getLocation()) < 25.0) {
                  Vector away = vLoc.toVector().subtract(threat.getLocation().toVector()).setY(0);
                  if (away.lengthSquared() < 0.1) {
                     away = new Vector(1, 0, 0);
                  }

                  away.normalize().multiply(14.0);
                  Location fled = vLoc.clone().add(away);
                  safeAnchor = safeGroundAt(world, fled.getBlockX(), fled.getBlockZ());
               }

               ws.target = safeAnchor;
            }

            if (bestDistSq <= 12.25) {
               Vector away = vLoc.toVector().subtract(threat.getLocation().toVector()).setY(0);
               if (away.lengthSquared() < 0.1) {
                  away = new Vector(1, 0, 0);
               }

               away.normalize().multiply(12.0);
               Location dash = safeGroundAt(world, vLoc.clone().add(away).getBlockX(), vLoc.clone().add(away).getBlockZ());
               this.driveMove(v, dash, 0.68, ws);
            } else if (vLoc.distanceSquared(ws.target) > 5.0) {
               this.openNearbyWoodenDoor(v);
               this.driveMove(v, ws.target, 0.66, ws);
            } else {
               this.holdStation(v, ws.target);
               closeHouseDoors(world, vLoc, 3, v.getUniqueId());
            }

            return true;
         } else {
            ws.state = TaskState.COMBAT;
            ws.detail = "Self-Defense";
            ws.target = threat.getLocation();
            if (bestDistSq > 5.76) {
               this.driveMove(v, threat.getLocation(), 0.62, ws);
            } else {
               this.holdStation(v, threat.getEyeLocation());
               gentleLookAt(v, threat.getEyeLocation());
               if (now - ws.lastAttackAt >= 950L) {
                  ws.lastAttackAt = now;
                  double dmg = toughWorker ? 4.0 : 2.5;
                  this.swing(v);
                  threat.damage(dmg, v);
                  threat.setVelocity(safeKnockback(vLoc, threat.getLocation(), 0.34, 0.14));
                  world.spawnParticle(Particle.CRIT, threat.getLocation().add(0.0, 1.0, 0.0), 4, 0.2, 0.2, 0.2, 0.06);
               }
            }

            return true;
         }
      }
   }

   private void runChild(
      Villager child,
      Polity polity,
      World world,
      Location center,
      boolean night,
      boolean danger,
      boolean celebrating,
      List<Villager> polityVillagers,
      List<IronGolem> polityGolems,
      VillagerBehaviorService.WorkerState ws,
      long now
   ) {
      int curAge = child.getAge();
      if (curAge < 0) {
         long growSecs = Math.max(45L, this.plugin.getConfig().getLong("migration.child-grow-seconds", 210L));
         int routineTicks = Math.max(1, this.plugin.getConfig().getInt("simulation.routine-interval-ticks", 8));
         double ticksPerSec = 20.0 / routineTicks;
         int step = (int)Math.max(1L, Math.round(24000.0 / (growSecs * ticksPerSec)) - routineTicks);
         int nextAge = curAge + step;
         if (nextAge >= 0) {
            child.setAdult();
            child.setAgeLock(false);
            String citizenName = this.roles.getOrCreateCitizenName(child);
            if (child.getCustomName() == null || child.getCustomName().isBlank()) {
               child.setCustomName(citizenName);
               child.setCustomNameVisible(false);
            }

            SettlementState st = this.settlements.get(polity);
            RoleType starterRole = st.food() < 24 ? RoleType.FARMER : RoleType.HAULER;
            this.roles.assign(child, starterRole, polity.id());
            ws.state = TaskState.IDLE;
            ws.detail = "New Adult";
            world.spawnParticle(Particle.HAPPY_VILLAGER, child.getEyeLocation().add(0.0, 0.3, 0.0), 10, 0.35, 0.35, 0.35, 0.02);
            world.playSound(child.getLocation(), Sound.ENTITY_VILLAGER_CELEBRATE, 0.6F, 1.15F);
            return;
         }

         child.setAge(nextAge);
      }

      if (!night && !danger) {
         if (child.isSleeping()) {
            child.wakeup();
            this.bedReservations.remove(child.getUniqueId());
         }

         if (celebrating) {
            Location plaza = this.politics != null ? this.politics.protestRallySpot(polity, world) : center;
            Location danceSpot = this.radialSpreadSpot(child, world, plaza, 1.5, 5.5);
            ws.state = TaskState.ASSEMBLY;
            ws.detail = "Festival Dance";
            if (child.getLocation().distanceSquared(danceSpot) > 9.0) {
               this.driveMove(child, danceSpot, 0.62, ws);
            } else {
               this.holdStation(child, plaza);
               int h = Math.floorMod(child.getUniqueId().hashCode(), 9);
               if (child.isOnGround() && (this.tick + h) % 3L == 0L) {
                  Vector vel = child.getVelocity();
                  child.setVelocity(new Vector(vel.getX() * 0.2, 0.38, vel.getZ() * 0.2));
               }

               if ((this.tick + h) % 6L == 0L) {
                  world.spawnParticle(Particle.HAPPY_VILLAGER, child.getEyeLocation(), 2, 0.2, 0.15, 0.2, 0.0);
               }
            }
         } else {
            Villager playmate = null;
            double bestPlaySq = 324.0;
            Location cLoc = child.getLocation();

            for (Villager other : polityVillagers) {
               if (other != child && !other.isAdult() && !other.isDead()) {
                  double dSq = other.getLocation().distanceSquared(cLoc);
                  if (dSq < bestPlaySq) {
                     bestPlaySq = dSq;
                     playmate = other;
                  }
               }
            }

            if (playmate != null && Math.floorMod((int)(now / 15000L) + child.getUniqueId().hashCode(), 4) == 0) {
               boolean newTagChase = !"Playing Tag".equals(ws.detail) || ws.target == null || now >= ws.phaseUntil;
               ws.state = TaskState.IDLE;
               ws.detail = "Playing Tag";
               if (newTagChase) {
                  ws.phaseUntil = now + 1600L;
                  ws.target = bestPlaySq > 16.0
                     ? this.radialSpreadSpot(child, world, playmate.getLocation(), 2.0, 4.0)
                     : this.radialSpreadSpot(child, world, center, 4.5, 13.0);
               }

               this.driveMove(child, ws.target, 0.58, ws);
            } else {
               if (ws.target == null || now >= ws.phaseUntil) {
                  ws.target = this.radialSpreadSpot(child, world, center, 3.0, 13.0);
                  ws.phaseUntil = now + 9000L;
               }

               ws.state = TaskState.IDLE;
               ws.detail = "Playing";
               if (child.getLocation().distanceSquared(ws.target) > 4.0) {
                  this.driveMove(child, ws.target, 0.54, ws);
               } else {
                  this.holdStation(child, center);
                  if (this.tick % 24L == 0L) {
                     world.spawnParticle(Particle.HAPPY_VILLAGER, child.getEyeLocation(), 1, 0.15, 0.1, 0.15, 0.0);
                  }
               }
            }
         }
      } else if (child.isSleeping()) {
         ws.state = TaskState.SLEEPING;
         ws.detail = "Asleep";
      } else {
         Location safeSpot = center;
         if (this.vanillaScanner != null) {
            HomeRecord home = this.vanillaScanner.homeOf(child.getUniqueId()).orElse(null);
            if (home != null && home.worldId().equals(world.getUID())) {
               safeSpot = new Location(world, home.bedX() + 0.5, home.bedY(), home.bedZ() + 0.5);
            }
         }

         ws.state = night ? TaskState.SLEEPING : TaskState.RETREAT;
         ws.detail = danger ? "Hiding" : "Going Home";
         if (child.getLocation().distanceSquared(safeSpot) > 6.25) {
            if (night) {
               this.walkToBed(child, safeSpot, 0.72, ws);
            } else {
               this.driveMove(child, safeSpot, 0.72, ws);
            }
         } else if (night) {
            this.runSleep(child, polity, world, center, ws);
         } else {
            this.holdStation(child, center);
         }
      }
   }

   private boolean isAttackerTooStrong(Villager self, LivingEntity threat, List<Villager> polityVillagers) {
      if (threat instanceof Player p) {
         AttributeInstance armorAttr = p.getAttribute(Attribute.ARMOR);
         double armor = armorAttr != null ? armorAttr.getValue() : 0.0;
         EntityEquipment eq = p.getEquipment();
         ItemStack hand = eq != null ? eq.getItemInMainHand() : null;
         String handName = hand != null ? hand.getType().name() : "";
         boolean heavyWeapon = handName.contains("DIAMOND_") || handName.contains("NETHERITE_") || handName.contains("TRIDENT") || handName.contains("MACE");
         boolean buffed = p.hasPotionEffect(PotionEffectType.STRENGTH) || p.hasPotionEffect(PotionEffectType.RESISTANCE);
         int nearbyAllies = 0;
         Location selfLoc = self.getLocation();

         for (Villager other : polityVillagers) {
            if (other != self && !other.isDead() && other.isAdult() && other.getLocation().distanceSquared(selfLoc) <= 100.0) {
               nearbyAllies++;
            }
         }

         return !(armor >= 12.0) && (!heavyWeapon || !(armor >= 6.0)) && !buffed ? (armor >= 7.0 || heavyWeapon) && nearbyAllies < 2 : true;
      } else {
         return false;
      }
   }

   private void runGolemGuard(
      IronGolem golem,
      Polity polity,
      World world,
      Location center,
      boolean night,
      boolean crackdown,
      VillagerBehaviorService.WorldSnapshot snapshot,
      VillagerBehaviorService.WorkerState ws,
      long now
   ) {
      if (!crackdown) {
         if (!this.runLaborGuardDuty(golem, golem, polity, world, 0.82, 0.72, ws)) {
            if (this.roles.isLeaderBodyguard(golem)) {
               Villager leader = this.findLeaderVillager(polity, world);
               LivingEntity leaderThreat = leader != null && !leader.isDead() ? this.findThreatNearLeader(golem, leader, polity, snapshot, now) : null;
               if (leaderThreat != null) {
                  ws.state = TaskState.COMBAT;
                  ws.detail = "Guarding Leader";
                  ws.target = leaderThreat.getLocation();
                  ws.phaseUntil = 0L;
                  double distSq = golem.getLocation().distanceSquared(leaderThreat.getLocation());
                  if (leaderThreat instanceof Player p
                     && this.jail != null
                     && !this.jail.isJailed(p.getUniqueId())
                     && this.crimeResponse != null
                     && this.crimeResponse.shouldArrest(polity.id(), p.getUniqueId())) {
                     golem.setTarget(null);
                     if (distSq <= 10.24) {
                        if (this.jail.arrest(polity, p) && this.signBoard != null) {
                           this.signBoard.refreshPolity(polity);
                        }
                     } else {
                        this.driveMove(golem, p.getLocation(), 0.82, ws);
                     }
                  } else {
                     if (golem.getTarget() != leaderThreat) {
                        golem.setTarget(leaderThreat);
                     }
                  }
               } else {
                  if (golem.getTarget() != null) {
                     golem.setTarget(null);
                  }

                  ws.state = TaskState.PATROLLING;
                  ws.detail = "Bodyguard";
               }
            } else {
               LivingEntity threat = this.findThreat(golem, polity, world, center, night, false, snapshot, now);
               if (threat == null) {
                  if (golem.getTarget() != null) {
                     golem.setTarget(null);
                  }

                  if (!this.respondToThreatAlarm(golem, golem, polity, world, 0.8, ws, now)) {
                     VillagerBehaviorService.CachedPatrolRoutes routes = this.patrolRoutes(world, polity, center, now);
                     this.stepPatrolWaypoint(
                        golem, golem, routes.golem(), center, ws, now, false, night ? "Night Golem Patrol" : "Golem Patrol", "Holding Post", 1.0, 1
                     );
                  }
               } else {
                  ws.state = TaskState.COMBAT;
                  ws.detail = "Engaging";
                  ws.target = threat.getLocation();
                  ws.phaseUntil = 0L;
                  double distSq = golem.getLocation().distanceSquared(threat.getLocation());
                  if (threat instanceof Player p && this.jail != null && !this.jail.isJailed(p.getUniqueId())) {
                     if (this.jail.isFleeingLaborFor(polity.id(), p.getUniqueId())) {
                        golem.setTarget(null);
                        if (distSq <= 12.25 && (distSq <= 6.25 || hasLineOfSight(golem, p.getEyeLocation()))) {
                           if (this.jail.catchFleeingConvict(polity, p, golem) && this.signBoard != null) {
                              this.signBoard.refreshPolity(polity);
                           }

                           return;
                        }

                        this.driveMove(golem, p.getLocation(), 0.82, ws);
                        return;
                     }

                     if (this.crimeResponse != null && this.crimeResponse.shouldArrest(polity.id(), p.getUniqueId())) {
                        golem.setTarget(null);
                        if (distSq <= 10.24) {
                           if (this.jail.arrest(polity, p) && this.signBoard != null) {
                              this.signBoard.refreshPolity(polity);
                           }

                           return;
                        }

                        this.driveMove(golem, p.getLocation(), 0.8, ws);
                        return;
                     }
                  }

                  if (golem.getTarget() != threat) {
                     golem.setTarget(threat);
                  }
               }
            }
         }
      }
   }

   private void runHorseGuard(
      Villager rider,
      Polity polity,
      World world,
      Location center,
      boolean night,
      boolean rioting,
      boolean crackdown,
      List<Villager> polityVillagers,
      VillagerBehaviorService.WorldSnapshot snapshot,
      VillagerBehaviorService.WorkerState ws,
      long now
   ) {
      Mob mover = rider;
      if (rider.getVehicle() instanceof Horse horse && !horse.isDead()) {
         mover = horse;
      }

      boolean mounted = mover != rider;
      double patrolSpeed = mounted ? (night ? 1.04 : 0.96) : 0.5;
      double chaseSpeed = mounted ? Math.max(1.0, Math.min(1.5, this.plugin.getConfig().getDouble("crime.horse-guard-speed", 1.32))) : 0.7;
      boolean sleepTime = night || world.isThundering();
      double leash = Math.max(40.0, this.plugin.getConfig().getDouble("crime.guard-leash-blocks", 52.0) + 20.0);
      if (!this.runLaborGuardDuty(mover, rider, polity, world, chaseSpeed, patrolSpeed, ws)) {
         boolean atWar = this.warfare != null && this.warfare.isAtWarAny(polity.id());
         double combatLeash = leash + 28.0;
         LivingEntity threat = this.resolveGuardTarget(rider, polity, world, center, night, true, snapshot, ws, now);
         if (threat == null || !atWar && !(mover.getLocation().distanceSquared(center) <= combatLeash * combatLeash)) {
            if (!atWar && (mover.getLocation().distanceSquared(center) > leash * leash || mover.getLocation().getBlockY() < center.getBlockY() - 6)) {
               ws.state = TaskState.RETREAT;
               ws.detail = "Returning";
               ws.target = center;
               ws.phaseUntil = 0L;
               this.driveMove(mover, center, mounted ? 1.15 : 0.58, ws);
            } else {
               if (night && this.tick % 12L == 0L) {
                  AttributeInstance maxHp = rider.getAttribute(Attribute.MAX_HEALTH);
                  double cap = maxHp != null ? maxHp.getValue() : 48.0;
                  if (rider.getHealth() < cap) {
                     rider.setHealth(Math.min(cap, rider.getHealth() + 2.0));
                  }

                  if (mounted && mover instanceof Horse h) {
                     AttributeInstance hMax = h.getAttribute(Attribute.MAX_HEALTH);
                     double hCap = hMax != null ? hMax.getValue() : 42.0;
                     if (h.getHealth() < hCap) {
                        h.setHealth(Math.min(hCap, h.getHealth() + 2.0));
                     }
                  }
               }

               if (!this.respondToThreatAlarm(rider, mover, polity, world, chaseSpeed, ws, now)) {
                  if (crackdown && this.politics != null && !night && this.politics.isProtesting(polity.id())) {
                     Location plaza = this.politics.protestRallySpot(polity, world);
                     ws.state = TaskState.COMBAT;
                     ws.detail = "Crackdown";
                     ws.target = plaza;
                     if (mover.getLocation().distanceSquared(plaza) > 81.0) {
                        this.driveMove(mover, plaza, chaseSpeed, ws);
                     }

                     if (now - ws.lastAttackAt >= 1100L) {
                        Leadership lead = this.leadership.get(polity);

                        for (Villager other : polityVillagers) {
                           if (!other.isDead()
                              && other.isAdult()
                              && !other.equals(rider)
                              && !(other.getLocation().distanceSquared(mover.getLocation()) > 16.0)
                              && !this.roles.hasRole(other, RoleType.MILITIA, polity.id())
                              && !this.roles.hasRole(other, RoleType.HORSE_GUARD, polity.id())
                              && (lead.leaderId() == null || !lead.leaderId().equals(other.getUniqueId()))
                              && (this.jail == null || !this.jail.isVillagerJailed(other.getUniqueId()))) {
                              ws.lastAttackAt = now;
                              this.swing(rider);
                              double dmg = 4.0 * (this.politics != null ? this.politics.guardDamageMultiplier(polity.id()) : 1.0);
                              if (this.isNearOfficer(mover, polity.id(), polityVillagers, false, 18.0)) {
                                 dmg *= 1.15;
                              }

                              other.damage(dmg, rider);
                              other.setVelocity(safeKnockback(mover.getLocation(), other.getLocation(), 0.55, 0.22));
                              world.spawnParticle(Particle.CRIT, other.getEyeLocation(), 5, 0.25, 0.25, 0.25, 0.06);
                              break;
                           }
                        }
                     }
                  } else if (rioting) {
                     Location defendSpot = this.politics != null ? this.politics.leaderHouseAnchor(polity, world) : null;
                     if (defendSpot == null) {
                        Villager leader = this.findLeaderVillager(polity, world);
                        defendSpot = leader != null ? leader.getLocation() : center;
                     }

                     boolean hasJail = this.construction.findFootprint(polity.id(), "jail-house").isPresent();
                     ws.state = TaskState.COMBAT;
                     ws.detail = hasJail ? "Cavalry Arrest" : "Defending Leader";
                     ws.target = defendSpot;
                     if (mover.getLocation().distanceSquared(defendSpot) > 81.0) {
                        this.driveMove(mover, defendSpot, chaseSpeed, ws);
                     }

                     if (now - ws.lastAttackAt >= 1100L) {
                        Leadership lead = this.leadership.get(polity);

                        for (Villager other : polityVillagers) {
                           if (!other.isDead()
                              && other.isAdult()
                              && !other.equals(rider)
                              && !(other.getLocation().distanceSquared(mover.getLocation()) > 16.0)
                              && !this.roles.hasRole(other, RoleType.MILITIA, polity.id())
                              && !this.roles.hasRole(other, RoleType.HORSE_GUARD, polity.id())
                              && (lead.leaderId() == null || !lead.leaderId().equals(other.getUniqueId()))
                              && (this.jail == null || !this.jail.isVillagerJailed(other.getUniqueId()))) {
                              ws.lastAttackAt = now;
                              this.swing(rider);
                              if (hasJail && this.jail != null && Math.random() < 0.55 && this.jail.arrestVillager(polity, other, OffenseType.ASSAULT)) {
                                 world.spawnParticle(Particle.HAPPY_VILLAGER, other.getEyeLocation(), 4, 0.25, 0.2, 0.25, 0.0);
                                 if (this.politics != null) {
                                    String label = this.chainOfCommand != null && rider.getUniqueId().equals(this.chainOfCommand.cavalryLeaderId(polity.id()))
                                       ? "Horse Squadron Leader"
                                       : "Cavalry";
                                    this.politics.onRioterArrested(polity, world, label);
                                 }
                              } else {
                                 double dmg = 4.0 * (this.politics != null ? this.politics.guardDamageMultiplier(polity.id()) : 1.0);
                                 if (this.isNearOfficer(mover, polity.id(), polityVillagers, false, 18.0)) {
                                    dmg *= 1.15;
                                 }

                                 other.damage(dmg, rider);
                                 other.setVelocity(safeKnockback(mover.getLocation(), other.getLocation(), 0.55, 0.22));
                                 world.spawnParticle(Particle.CRIT, other.getEyeLocation(), 5, 0.25, 0.25, 0.25, 0.06);
                              }
                              break;
                           }
                        }
                     }
                  } else if (!this.tryExtinguishNearbyFire(rider, mover, polity, world, center, ws, patrolSpeed)) {
                     if (sleepTime && !atWar && !this.isNightWatch(rider, polityVillagers, RoleType.HORSE_GUARD, polity.id())) {
                        this.runSleep(rider, polity, world, center, ws);
                     } else {
                        VillagerBehaviorService.CachedPatrolRoutes routes = this.patrolRoutes(world, polity, center, now);
                        this.stepPatrolWaypoint(
                           rider,
                           mover,
                           routes.perimeter(),
                           center,
                           ws,
                           now,
                           mounted,
                           mounted ? (night ? "Night Cavalry" : "Perimeter Patrol") : "Foot Patrol",
                           mounted ? "Cavalry Watch" : "On Post",
                           patrolSpeed,
                           mounted ? 2 : 3
                        );
                     }
                  }
               }
            }
         } else {
            ws.state = TaskState.COMBAT;
            ws.target = threat.getLocation();
            ws.phaseUntil = 0L;
            ws.stickyTargetId = threat.getUniqueId();
            ws.stickyTargetUntil = now + 5000L;
            double distSq = mover.getLocation().distanceSquared(threat.getLocation());
            gentleLookAt(rider, threat.getEyeLocation());
            boolean hasLos = hasLineOfSight(mover, threat.getEyeLocation());
            if (threat instanceof Player p) {
               if (this.jail != null && this.jail.isFleeingLaborFor(polity.id(), p.getUniqueId())) {
                  ws.detail = "Chasing Prisoner";
                  if (!(distSq <= (mounted ? 16.0 : 12.25)) || !hasLos && !(distSq <= 6.25)) {
                     this.driveMove(mover, p.getLocation(), chaseSpeed, ws);
                     if (mounted && this.tick % 4L == 0L) {
                        world.spawnParticle(Particle.CLOUD, mover.getLocation(), 2, 0.25, 0.05, 0.25, 0.01);
                     }

                     return;
                  }

                  if (this.jail.catchFleeingConvict(polity, p, rider) && this.signBoard != null) {
                     this.signBoard.refreshPolity(polity);
                  }

                  return;
               }

               if (this.crimeResponse != null) {
                  this.crimeResponse.trackPursuitStart(polity.id(), p.getUniqueId());
               }

               boolean killMode = this.crimeResponse != null && this.crimeResponse.shouldHorseGuardKill(polity.id(), p.getUniqueId());
               ws.detail = killMode ? "Charge (Lethal)" : "Arrest Pursuit";
               if (!killMode && distSq <= (mounted ? 12.25 : 9.0) && (hasLos || distSq <= 6.25) && this.jail != null && !this.jail.isJailed(p.getUniqueId())) {
                  if (this.jail.arrest(polity, p)) {
                     if (this.signBoard != null) {
                        this.signBoard.refreshPolity(polity);
                     }

                     return;
                  }

                  if (this.crimeResponse != null) {
                     this.crimeResponse.markSuspectResisted(polity.id(), p.getUniqueId());
                  }
               }
            } else {
               ws.detail = "Cavalry Charge";
            }

            if (!(distSq > (mounted ? 9.0 : 6.25)) && hasLos) {
               this.holdStation(mover, threat.getEyeLocation());
               long cooldown = 850L;
               if (now - ws.lastAttackAt >= cooldown) {
                  ws.lastAttackAt = now;
                  int smithyBonus = Math.max(
                     this.construction.buildingTier(polity.id(), "smithy"), this.construction.buildingTier(polity.id(), "blacksmith-yard")
                  );
                  int yardBonus = this.construction.buildingTier(polity.id(), "training-yard") > 0 ? 2 : 0;
                  double baseDmg = Math.max(4.0, this.plugin.getConfig().getDouble("crime.horse-guard-damage", 9.0));
                  double dmg = baseDmg + smithyBonus * 1.5 + yardBonus;
                  if (this.politics != null) {
                     dmg *= this.politics.guardDamageMultiplier(polity.id());
                  }

                  if (this.isNearOfficer(mover, polity.id(), polityVillagers, false, 18.0)) {
                     dmg *= 1.15;
                  }

                  this.swing(rider);
                  threat.damage(dmg, rider);
                  Vector kb = threat.getLocation().toVector().subtract(mover.getLocation().toVector());
                  if (kb.lengthSquared() > 1.0E-4) {
                     kb.normalize().multiply(0.55);
                  } else {
                     kb.zero();
                  }

                  kb.setY(0.24);
                  threat.setVelocity(kb);
                  world.playSound(mover.getLocation(), Sound.ENTITY_HORSE_GALLOP, 0.7F, 1.0F);
                  world.playSound(mover.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.75F, 0.95F);
                  world.spawnParticle(Particle.CRIT, threat.getLocation().add(0.0, 1.0, 0.0), 7, 0.3, 0.3, 0.3, 0.1);
               }
            } else {
               this.driveMove(mover, threat.getLocation(), chaseSpeed, ws);
               if (mounted && this.tick % 4L == 0L) {
                  world.spawnParticle(Particle.CLOUD, mover.getLocation(), 2, 0.25, 0.05, 0.25, 0.01);
               }
            }
         }
      }
   }

   private boolean isNearOfficer(Entity unit, long polityId, List<Villager> polityVillagers, boolean militaryCommander, double radius) {
      if (this.chainOfCommand != null && unit != null && !this.chainOfCommand.isInDisarray(polityId)) {
         UUID officerId = militaryCommander ? this.chainOfCommand.commanderId(polityId) : this.chainOfCommand.cavalryLeaderId(polityId);
         if (officerId == null) {
            return false;
         }

         if (officerId.equals(unit.getUniqueId())) {
            return true;
         }

         double rSq = radius * radius;
         Location loc = unit.getLocation();

         for (Villager other : polityVillagers) {
            if (!other.isDead() && officerId.equals(other.getUniqueId()) && other.getLocation().distanceSquared(loc) <= rSq) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private Location findActiveTownFire(Polity polity, World world, Location near, Location center, long now) {
      VillagerBehaviorService.CachedBlock cached = this.activeTownFireCache.get(polity.id());
      if (cached != null && now < cached.expiresAt() && cached.loc() != null && world.equals(cached.loc().getWorld())) {
         Block cb = cached.loc().getBlock();
         if (cb.getType() == Material.FIRE || cb.getType() == Material.SOUL_FIRE) {
            return cached.loc();
         }

         this.activeTownFireCache.remove(polity.id());
      } else if (cached != null && now < cached.expiresAt()) {
         return null;
      }

      Location localFire = scanNearestFire(world, near, 14, 1);
      if (localFire == null && center != null) {
         localFire = scanNearestFire(world, center, 28, 1);
      }

      this.activeTownFireCache.put(polity.id(), new VillagerBehaviorService.CachedBlock(localFire, now + 2200L));
      return localFire;
   }

   private static Location scanNearestFire(World world, Location anchor, int radius, int step) {
      if (anchor != null && anchor.getWorld() != null) {
         int bx = anchor.getBlockX();
         int by = anchor.getBlockY();
         int bz = anchor.getBlockZ();
         Block best = null;
         double bestDistSq = Double.MAX_VALUE;
         int dx = -radius;

         while (dx <= radius) {
            for (int dz = -radius; dz <= radius; dz += step) {
               int x = bx + dx;
               int z = bz + dz;
               if (world.isChunkLoaded(x >> 4, z >> 4)) {
                  for (int dy = -3; dy <= 7; dy++) {
                     Block b = world.getBlockAt(x, by + dy, z);
                     Material m = b.getType();
                     if (m == Material.FIRE || m == Material.SOUL_FIRE) {
                        double dSq = dx * dx + dy * dy + dz * dz;
                        if (dSq < bestDistSq) {
                           bestDistSq = dSq;
                           best = b;
                        }
                     }
                  }
               }
            }

            dx += step;
         }

         return best != null ? best.getLocation().add(0.5, 0.2, 0.5) : null;
      } else {
         return null;
      }
   }

   private boolean tryExtinguishNearbyFire(
      Villager identity, Mob mover, Polity polity, World world, Location center, VillagerBehaviorService.WorkerState ws, double speed
   ) {
      long now = System.currentTimeMillis();
      Location base = mover.getLocation();
      Location target = scanNearestFire(world, base, 14, 1);
      if (target == null) {
         target = this.findActiveTownFire(polity, world, base, center, now);
      }

      if (target == null) {
         return false;
      }

      double distSq = base.distanceSquared(target);
      ws.state = TaskState.WORKING;
      ws.detail = "Rebuild";
      ws.target = target;
      if (distSq > 12.25) {
         this.driveMove(mover, target, speed, ws);
      } else {
         int fx = target.getBlockX();
         int fy = target.getBlockY();
         int fz = target.getBlockZ();
         int doused = 0;

         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               for (int dy = -1; dy <= 2; dy++) {
                  Block b = world.getBlockAt(fx + dx, fy + dy, fz + dz);
                  if (b.getType() == Material.FIRE || b.getType() == Material.SOUL_FIRE) {
                     b.setType(Material.AIR, false);
                     doused++;
                     Block below = b.getRelative(0, -1, 0);
                     if (this.construction != null
                        && !below.getType().isAir()
                        && (this.construction.isStructureBlock(below.getLocation())
                           || this.construction.isInsideAnyFootprint(below.getLocation(), 1))) {
                        this.construction.queueRepair(below.getLocation(), 8000L);
                     }
                  }
               }
            }
         }

         if (doused > 0) {
            world.playSound(target, Sound.BLOCK_FIRE_EXTINGUISH, 0.85F, 1.0F);
            world.spawnParticle(Particle.SPLASH, target, 12, 0.45, 0.3, 0.45, 0.05);
            world.spawnParticle(Particle.CLOUD, target, 5, 0.25, 0.2, 0.25, 0.02);
            this.swing(identity);
            this.activeTownFireCache.remove(polity.id());
         }
      }

      return true;
   }

   private boolean respondToThreatAlarm(
      LivingEntity identity, Mob mover, Polity polity, World world, double chaseSpeed, VillagerBehaviorService.WorkerState ws, long now
   ) {
      VillagerBehaviorService.ThreatAlarm alarm = this.activeThreatAlarms.get(polity.id());
      if (alarm != null && now < alarm.expiresAt) {
         if (alarm.location.getWorld() != null && alarm.location.getWorld().equals(world)) {
            if (this.plugin.getServer().getEntity(alarm.threatId) instanceof LivingEntity le && !le.isDead() && le.getWorld().equals(world)) {
               if (!(
                  le instanceof Player p
                     && (
                        this.jail != null && this.jail.isJailed(p.getUniqueId())
                           || !this.wanted.isWanted(polity.id(), p.getUniqueId(), now)
                              && (this.jail == null || !this.jail.isFleeingLaborFor(polity.id(), p.getUniqueId()))
                     )
               )) {
                  Location rally = le.getLocation();
                  int centerY = ConstructionService.naturalGroundY(
                     world, (polity.centerChunkX() << 4) + 8, (polity.centerChunkZ() << 4) + 8
                  );
                  if (rally.getBlockY() < centerY - 6 || isInCaveOrOverhang(world, rally)) {
                     this.activeThreatAlarms.remove(polity.id());
                     return false;
                  }

                  if (mover.getLocation().distanceSquared(rally) <= 6.25) {
                     this.holdStation(mover, rally);
                     return true;
                  } else {
                     ws.state = TaskState.COMBAT;
                     ws.detail = "Responding to Alarm";
                     ws.target = rally;
                     ws.phaseUntil = 0L;
                     this.driveMove(mover, rally, chaseSpeed, ws);
                     return true;
                  }
               } else {
                  this.activeThreatAlarms.remove(polity.id());
                  return false;
               }
            } else {
               this.activeThreatAlarms.remove(polity.id());
               return false;
            }
         } else {
            return false;
         }
      } else {
         if (alarm != null) {
            this.activeThreatAlarms.remove(polity.id());
         }

         return false;
      }
   }

   private void stepPatrolWaypoint(
      LivingEntity identity,
      Mob mover,
      List<Location> route,
      Location center,
      VillagerBehaviorService.WorkerState ws,
      long now,
      boolean mounted,
      String travelDetail,
      String holdDetail,
      double patrolSpeed,
      int holdMaxTicks
   ) {
      if (!route.isEmpty()) {
         if (ws.target == null || ws.target.getWorld() == null || !ws.target.getWorld().equals(mover.getWorld()) || now >= ws.phaseUntil) {
            int dir = Math.floorMod(identity.getUniqueId().hashCode(), 2) == 0 ? 1 : -1;
            if (ws.target == null) {
               ws.subPhase = Math.floorMod(identity.getUniqueId().hashCode(), route.size());
            } else {
               ws.subPhase = Math.floorMod(ws.subPhase + dir, route.size());
            }

            ws.subPhase = Math.floorMod(ws.subPhase, route.size());
            ws.target = route.get(ws.subPhase);
            long phaseMillis = mounted ? 14000L : (identity instanceof IronGolem ? 45000L : 16000L);
            ws.phaseUntil = now + phaseMillis;
            ws.workTicks = 0;
         }

         double arrivalSq = mounted ? 16.0 : 9.0;
         if (mover.getLocation().distanceSquared(ws.target) > arrivalSq) {
            ws.state = TaskState.PATROLLING;
            ws.detail = travelDetail;
            this.driveMove(mover, ws.target, patrolSpeed, ws);
         } else {
            ws.state = TaskState.PATROLLING;
            ws.detail = holdDetail;
            this.holdStation(mover, ws.target);
            ws.workTicks++;
            if (ws.workTicks >= holdMaxTicks) {
               ws.phaseUntil = 0L;
            }
         }
      }
   }

   private Villager findLeaderVillager(Polity polity, World world) {
      UUID lid = this.leadership.get(polity).leaderId();
      if (lid == null) {
         return null;
      } else {
         return this.plugin.getServer().getEntity(lid) instanceof Villager v && !v.isDead() && v.getWorld().equals(world) ? v : null;
      }
   }

   private LivingEntity findThreatNearLeader(IronGolem guard, Villager leader, Polity polity, VillagerBehaviorService.WorldSnapshot snapshot, long now) {
      LivingEntity best = null;
      double bestDist = Double.MAX_VALUE;
      Location leaderLoc = leader.getLocation();

      for (LivingEntity le : snapshot.potentialThreats()) {
         if (!le.equals(guard) && !le.isDead()) {
            long otherPolityId = this.roles.polityOf(le).orElse(-1L);
            if (otherPolityId != polity.id()) {
               Location leLoc = le.getLocation();
               if (!(Math.abs(leLoc.getY() - leaderLoc.getY()) > 8.0) && !isInCaveOrOverhang(leaderLoc.getWorld(), leLoc)) {
                  double d = leLoc.distanceSquared(leaderLoc);
                  if (!(d > 121.0)) {
                     boolean hostile = false;
                     if (le instanceof Player p) {
                        boolean attackedLeader = p.getUniqueId().equals(this.lastDamagedByPlayerId.get(leader.getUniqueId()))
                           && now - this.lastDamagedByPlayerAt.getOrDefault(leader.getUniqueId(), 0L) <= 15000L;
                        if ((this.jail == null || !this.jail.isJailed(p.getUniqueId()))
                           && (attackedLeader || this.wanted.isWanted(polity.id(), p.getUniqueId(), now))) {
                           hostile = true;
                        }
                     } else if (le instanceof Monster) {
                        hostile = true;
                     }

                     if (hostile && d < bestDist) {
                        bestDist = d;
                        best = le;
                     }
                  }
               }
            }
         }
      }

      return best;
   }

   private VillagerBehaviorService.CachedPatrolRoutes patrolRoutes(World world, Polity polity, Location center, long now) {
      VillagerBehaviorService.CachedPatrolRoutes cached = this.patrolRouteCache.get(polity.id() + ":" + world.getUID());
      if (cached != null && now < cached.expiresAt && !cached.interior.isEmpty() && !cached.perimeter.isEmpty() && !cached.golem.isEmpty()) {
         return cached;
      }

      List<Location> interior = new ArrayList<>();
      List<Location> perimeter = new ArrayList<>();
      List<Location> golem = new ArrayList<>();
      if (this.vanillaScanner != null) {
         for (HomeRecord home : this.vanillaScanner.homesOf(polity.id())) {
            if (world.getUID().equals(home.worldId()) && world.isChunkLoaded(home.doorX() >> 4, home.doorZ() >> 4)) {
               Location doorPt = safeGroundAt(world, home.doorX(), home.doorZ());
               addUniqueWaypoint(interior, doorPt, 25.0);
               if (doorPt.distanceSquared(center) >= 169.0 && hasHorseHeadroom(world, doorPt)) {
                  addUniqueWaypoint(perimeter, doorPt, 36.0);
               }
            }
         }
      }

      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         if (fp.completed() && world.equals(this.plugin.getServer().getWorld(fp.worldId())) && world.isChunkLoaded(fp.centerX() >> 4, fp.centerZ() >> 4)) {
            String bp = fp.blueprint();
            boolean innerPost = ConstructionService.isResidentialBlueprint(bp)
               || bp.equals("granary")
               || bp.equals("guard-post")
               || bp.equals("barracks")
               || bp.equals("town-square")
               || bp.equals("notice-kiosk")
               || bp.equals("gatehouse")
               || bp.equals("town-entrance")
               || bp.equals("town-gate-keep")
               || bp.equals("chapel")
               || bp.equals("guild-hall");
            boolean outerPost = bp.equals("town-entrance")
               || bp.equals("gatehouse")
               || bp.equals("town-gate-keep")
               || bp.equals("watchtower")
               || bp.equals("guard-post")
               || bp.equals("border-post")
               || ConstructionService.isResidentialBlueprint(bp)
               || bp.equals("farm-plot")
               || bp.equals("dock-pier");
            if (innerPost || outerPost) {
               Location pt = safeGroundAt(world, fp.centerX(), fp.centerZ());
               if (this.jail == null || !this.jail.isNearActiveJailPit(pt, 3.8)) {
                  if (innerPost && Math.abs(pt.getBlockY() - center.getBlockY()) <= 12) {
                     addUniqueWaypoint(interior, pt, 25.0);
                  }

                  if (outerPost && Math.abs(pt.getBlockY() - center.getBlockY()) <= 12 && hasHorseHeadroom(world, pt)) {
                     addUniqueWaypoint(perimeter, pt, 49.0);
                  }

                  if ((bp.equals("town-square") || bp.equals("notice-kiosk") || bp.equals("street-lamp"))
                     && Math.abs(pt.getBlockY() - center.getBlockY()) <= 12
                     && hasHorseHeadroom(world, pt)) {
                     addUniqueWaypoint(golem, pt, 25.0);
                  }
               }
            }
         }
      }

      if (interior.size() < 4) {
         int[][] ring = new int[][]{{12, 0}, {0, 12}, {-12, 0}, {0, -12}};

         for (int[] off : ring) {
            int x = center.getBlockX() + off[0];
            int z = center.getBlockZ() + off[1];
            if (world.isChunkLoaded(x >> 4, z >> 4)) {
               Location pt = safeGroundAt(world, x, z);
               if (Math.abs(pt.getBlockY() - center.getBlockY()) <= 12 && (this.jail == null || !this.jail.isNearActiveJailPit(pt, 3.8))) {
                  addUniqueWaypoint(interior, pt, 25.0);
               }
            }
         }

         if (interior.isEmpty()) {
            interior.add(center);
         }
      }

      int ringRadius = Math.max(18, Math.min(26, polity.radiusChunks() * 11));
      int[][] outerRing = new int[][]{
         {ringRadius, 0},
         {ringRadius, ringRadius},
         {0, ringRadius},
         {-ringRadius, ringRadius},
         {-ringRadius, 0},
         {-ringRadius, -ringRadius},
         {0, -ringRadius},
         {ringRadius, -ringRadius}
      };

      for (int[] off : outerRing) {
         if (perimeter.size() >= 10) {
            break;
         }

         int x = center.getBlockX() + off[0];
         int z = center.getBlockZ() + off[1];
         if (world.isChunkLoaded(x >> 4, z >> 4)) {
            Location pt = safeGroundAt(world, x, z);
            if (Math.abs(pt.getBlockY() - center.getBlockY()) <= 12
               && (this.jail == null || !this.jail.isNearActiveJailPit(pt, 3.8))
               && hasHorseHeadroom(world, pt)) {
               addUniqueWaypoint(perimeter, pt, 49.0);
            }
         }
      }

      if (hasHorseHeadroom(world, center)) {
         addUniqueWaypoint(golem, center, 25.0);
      }

      int[][] midRing = new int[][]{{9, 0}, {0, 9}, {-9, 0}, {0, -9}, {9, 9}, {-9, 9}, {-9, -9}, {9, -9}};

      for (int[] off : midRing) {
         int x = center.getBlockX() + off[0];
         int z = center.getBlockZ() + off[1];
         if (world.isChunkLoaded(x >> 4, z >> 4)) {
            Location pt = safeGroundAt(world, x, z);
            if (Math.abs(pt.getBlockY() - center.getBlockY()) <= 12
               && (this.jail == null || !this.jail.isNearActiveJailPit(pt, 3.8))
               && hasHorseHeadroom(world, pt)) {
               addUniqueWaypoint(golem, pt, 25.0);
            }
         }
      }

      if (golem.size() < 4) {
         for (Location pt : interior) {
            if (hasHorseHeadroom(world, pt)) {
               addUniqueWaypoint(golem, pt, 25.0);
            }
         }
      }

      if (golem.isEmpty()) {
         golem.addAll(interior);
      }

      if (perimeter.isEmpty()) {
         perimeter.addAll(interior);
      }

      Comparator<Location> angular = Comparator.comparingDouble(loc -> Math.atan2(loc.getZ() - center.getZ(), loc.getX() - center.getX()));
      interior.sort(angular);
      perimeter.sort(angular);
      golem.sort(angular);
      VillagerBehaviorService.CachedPatrolRoutes routes = new VillagerBehaviorService.CachedPatrolRoutes(interior, perimeter, golem, now + 15000L);
      this.patrolRouteCache.put(polity.id() + ":" + world.getUID(), routes);
      return routes;
   }

   private static void addUniqueWaypoint(List<Location> list, Location cand, double minSpacingSq) {
      for (Location existing : list) {
         if (existing.getWorld().equals(cand.getWorld()) && existing.distanceSquared(cand) < minSpacingSq) {
            return;
         }
      }

      list.add(cand);
   }

   private static boolean hasHorseHeadroom(World world, Location loc) {
      int x = loc.getBlockX();
      int y = loc.getBlockY();
      int z = loc.getBlockZ();
      return world.getBlockAt(x, y, z).isPassable() && world.getBlockAt(x, y + 1, z).isPassable() && world.getBlockAt(x, y + 2, z).isPassable();
   }

   private LivingEntity resolveGuardTarget(
      LivingEntity guard,
      Polity polity,
      World world,
      Location center,
      boolean night,
      boolean isHorseGuard,
      VillagerBehaviorService.WorldSnapshot snapshot,
      VillagerBehaviorService.WorkerState ws,
      long now
   ) {
      LivingEntity fresh = this.findThreat(guard, polity, world, center, night, isHorseGuard, snapshot, now);
      if (ws.stickyTargetId != null && now < ws.stickyTargetUntil) {
         if (this.plugin.getServer().getEntity(ws.stickyTargetId) instanceof LivingEntity le
            && !le.isDead()
            && le.getWorld().equals(world)
            && le.getLocation().getBlockY() >= center.getBlockY() - 6
            && Math.abs(le.getLocation().getY() - guard.getLocation().getY()) <= 20.0
            && !isInCaveOrOverhang(world, le.getLocation())) {
            double maxStay = isHorseGuard ? 64.0 : 48.0;
            double curDistSq = le.getLocation().distanceSquared(guard.getLocation());
            boolean stillHostile = true;
            if (le instanceof Player p) {
               stillHostile = p.getGameMode() != GameMode.CREATIVE
                  && p.getGameMode() != GameMode.SPECTATOR
                  && (this.jail == null || !this.jail.isJailed(p.getUniqueId()))
                  && (this.wanted.isWanted(polity.id(), p.getUniqueId(), now) || this.jail != null && this.jail.isFleeingLaborFor(polity.id(), p.getUniqueId()));
            }

            if (stillHostile && curDistSq <= maxStay * maxStay) {
               if (fresh != null && !fresh.getUniqueId().equals(le.getUniqueId())) {
                  double freshDistSq = fresh.getLocation().distanceSquared(guard.getLocation());
                  if (fresh instanceof Player && !(le instanceof Player) && freshDistSq <= 225.0 || freshDistSq * 2.5 < curDistSq) {
                     return fresh;
                  }
               }

               return le;
            }
         }

         ws.stickyTargetId = null;
         ws.stickyTargetUntil = 0L;
      }

      return fresh;
   }

   private LivingEntity findThreat(
      LivingEntity guard,
      Polity polity,
      World world,
      Location center,
      boolean night,
      boolean isHorseGuard,
      VillagerBehaviorService.WorldSnapshot snapshot,
      long now
   ) {
      LivingEntity best = null;
      double bestDist = Double.MAX_VALUE;
      int lowestThreatY = center.getBlockY() - 6;
      int watchtowerBonus = Math.min(20, this.construction.countCompleted(polity.id(), "watchtower") * 6);
      int baseRange = isHorseGuard ? 58 : (night ? 50 : 46);
      int range = baseRange + watchtowerBonus;
      double rangeSq = (double)range * range;
      Location gLoc = guard.getLocation();
      if (gLoc.getBlockY() < lowestThreatY || isInCaveOrOverhang(world, gLoc)) {
         return null;
      }

      VillagerBehaviorService.ThreatAlarm alarm = this.activeThreatAlarms.get(polity.id());
      UUID alarmId = alarm != null && now < alarm.expiresAt ? alarm.threatId : null;

      for (LivingEntity le : snapshot.potentialThreats()) {
         if (!le.equals(guard) && !le.isDead()) {
            Location leLoc = le.getLocation();
            if (leLoc.getBlockY() >= lowestThreatY
               && !(Math.abs(leLoc.getY() - gLoc.getY()) > 20.0)
               && !isInCaveOrOverhang(world, leLoc)) {
               double d = leLoc.distanceSquared(gLoc);
               if (!(d > rangeSq) || le.getUniqueId().equals(alarmId)) {
                  long otherPolityId = this.roles.polityOf(le).orElse(-1L);
                  boolean outlawTarget = le instanceof Villager outlaw
                     && otherPolityId == polity.id()
                     && (this.roles.isFugitive(outlaw) || this.crimeResponse != null && this.crimeResponse.isWantedVillager(outlaw.getUniqueId()));
                  if (otherPolityId != polity.id() || outlawTarget) {
                     boolean hostile = false;
                     if (outlawTarget) {
                        hostile = true;
                     } else if (le instanceof Player p) {
                        if ((this.jail == null || !this.jail.isJailed(p.getUniqueId()))
                           && (
                              this.wanted.isWanted(polity.id(), p.getUniqueId(), now)
                                 || this.jail != null && this.jail.isFleeingLaborFor(polity.id(), p.getUniqueId())
                           )) {
                           hostile = true;
                        }
                     } else if (le instanceof Monster) {
                        hostile = true;
                     } else if (le instanceof Villager other
                        && otherPolityId > 0L
                        && this.relations.isAtWar(polity.id(), otherPolityId)
                        && (this.roles.hasRole(other, RoleType.MILITIA, otherPolityId) || this.roles.hasRole(other, RoleType.HORSE_GUARD, otherPolityId))) {
                        hostile = true;
                     } else if (le instanceof IronGolem golem
                        && otherPolityId > 0L
                        && this.relations.isAtWar(polity.id(), otherPolityId)
                        && this.roles.hasRole(golem, RoleType.GUARD, otherPolityId)) {
                        hostile = true;
                     }

                     if (hostile) {
                        double weighted = le instanceof Player ? d * 0.4 : (le instanceof ZombieVillager ? d * 0.35 : d);
                        if (le.getUniqueId().equals(alarmId)) {
                           weighted *= 0.5;
                        }

                        if (weighted < bestDist) {
                           bestDist = weighted;
                           best = le;
                        }
                     }
                  }
               }
            }
         }
      }

      return best;
   }

   private void triggerAutoExpand(Polity polity, World world, long now) {
      if (this.expansion != null) {
         long prev = this.lastAutoExpandAt.getOrDefault(polity.id(), 0L);
         if (now - prev >= 50000L) {
            this.lastAutoExpandAt.put(polity.id(), now);
            if (this.expansion.housingFirst(polity.id(), this.expandResidentCount(polity, world))) {
               return;
            }

            int maxRadius = this.plugin.getConfig().getInt("territory.max-radius-chunks", 7);
            this.expansion.expandBorderChunk(polity, world, maxRadius);
         }
      }
   }

   private int expandResidentCount(Polity polity, World world) {
      int residents = 0;

      for (Villager villager : world.getEntitiesByClass(Villager.class)) {
         if (!villager.isDead()
            && (
               this.registry.at(villager.getLocation()).filter(polity::equals).isPresent()
                  || this.roles.polityOf(villager).orElse(-1L) == polity.id()
                     && this.registry.near(villager.getLocation(), 12).filter(polity::equals).isPresent()
            )) {
            residents++;
         }
      }

      return residents;
   }

   private void deliverToStorage(Villager v, Polity polity, World world, ContainerRole preferredRole, VillagerBehaviorService.WorkerState ws) {
      if (ws.target == null) {
         ws.target = this.storage
            .findNearestContainer(world, polity.id(), v.getLocation(), preferredRole)
            .or(() -> this.storage.findNearestContainer(world, polity.id(), v.getLocation(), null))
            .orElse(villageCenter(world, polity));
      }

      if (v.getLocation().distanceSquared(ws.target) > 9.0) {
         ws.state = TaskState.CARRY_TO_STORAGE;
         this.driveMove(v, ws.target, 0.54, ws);
      } else {
         ws.state = TaskState.DEPOSITING;
         this.holdStation(v, ws.target);
         this.swing(v);
         if (!this.storage.depositFromWorker(polity, ws.carryingResource, ws.carryAmount, ws.target)) {
            ws.workTicks++;
            if (ws.workTicks < 5) {
               return;
            }

            String resource = ws.carryingResource;
            int carried = ws.carryAmount;
            Material material = StorageService.representativeMaterial(resource);
            while (carried > 0) {
               int stack = Math.min(carried, material.getMaxStackSize());
               world.dropItemNaturally(ws.target.clone().add(0.5, 1.0, 0.5), new ItemStack(material, stack));
               carried -= stack;
            }
         } else if (this.economy != null) {
            this.economy.onWorkerDelivery(polity, ws.carryingResource, ws.carryAmount);
         }

         world.playSound(ws.target, Sound.BLOCK_CHEST_CLOSE, 0.45F, 1.1F);
         ws.carryingResource = null;
         ws.carryAmount = 0;
         ws.target = null;
         ws.workTicks = 0;
      }
   }

   private Location findBuildingAnchor(World world, Polity polity, String... blueprints) {
      for (String bp : blueprints) {
         BuildFootprint fp = this.construction.findFootprint(polity.id(), bp).orElse(null);
         if (fp != null && world.isChunkLoaded(fp.centerX() >> 4, fp.centerZ() >> 4)) {
            return safeGroundAt(world, fp.centerX(), fp.centerZ());
         }
      }

      return null;
   }

   private Location findNaturalLog(long polityId, World world, Location near, int radius, long now) {
      VillagerBehaviorService.CachedLocList cached = this.cachedLogsByPolity.get(polityId);
      List<Location> logs;
      if (cached != null
         && cached.expiresAt() > now
         && (cached.locations().isEmpty() || world.equals(cached.locations().get(0).getWorld()))) {
         logs = cached.locations();
      } else {
         int bx = near.getBlockX();
         int bz = near.getBlockZ();
         int minH = world.getMinHeight() + 1;
         int maxH = world.getMaxHeight() - 1;
         Map<Long, ChunkSnapshot> snapshots = new HashMap<>();
         List<Location> scanned = new ArrayList<>();

         for (int dx = -radius; dx <= radius; dx++) {
            int x = bx + dx;
            int cx = x >> 4;
            int lx = x & 15;

            for (int dz = -radius; dz <= radius; dz++) {
               int z = bz + dz;
               int cz = z >> 4;
               if (world.isChunkLoaded(cx, cz)) {
                  ChunkSnapshot snap = getChunkSnapshotCached(world, snapshots, cx, cz);
                  int lz = z & 15;
                  int gy = ConstructionService.naturalGroundY(snap, lx, lz, minH, maxH);
                  int yEnd = Math.min(maxH - 1, gy + 6);

                  for (int y = Math.max(minH, gy); y <= yEnd; y++) {
                     if (Tag.LOGS.isTagged(snap.getBlockType(lx, y, lz))) {
                        Location loc = new Location(world, x, y, z);
                        if (!this.isProtectedVillageBlock(loc)) {
                           scanned.add(loc);
                        }
                        break;
                     }
                  }
               }
            }
         }

         this.cachedLogsByPolity.put(polityId, new VillagerBehaviorService.CachedLocList(scanned, now + 8000L));
         logs = scanned;
      }

      Location best = null;
      double bestDist = Double.MAX_VALUE;

      for (Location loc : logs) {
         if (world.equals(loc.getWorld())
            && world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)
            && Tag.LOGS.isTagged(loc.getBlock().getType())
            && !this.isProtectedVillageBlock(loc)) {
            double d = loc.distanceSquared(near);
            if (d < bestDist) {
               bestDist = d;
               best = loc;
            }
         }
      }

      return best;
   }

   private VillagerBehaviorService.FarmTargets scanFarmTargets(World world, Location near, Location center, int radius, Map<String, Long> visited, long now) {
      int bx = near.getBlockX();
      int bz = near.getBlockZ();
      int minY = world.getMinHeight();
      int maxY = world.getMaxHeight();
      Map<Long, ChunkSnapshot> snapshots = new HashMap<>();
      Location bestMature = null;
      double bestMatureScore = Double.MAX_VALUE;
      Location bestEmpty = null;
      double bestEmptyScore = Double.MAX_VALUE;
      Location bestDirt = null;
      double bestDirtScore = Double.MAX_VALUE;
      Location bestGrowing = null;
      double bestGrowingScore = Double.MAX_VALUE;
      double nearX = near.getX();
      double nearY = near.getY();
      double nearZ = near.getZ();

      for (int dx = -radius; dx <= radius; dx++) {
         int x = bx + dx;
         int cx = x >> 4;
         int lx = x & 15;

         for (int dz = -radius; dz <= radius; dz++) {
            int z = bz + dz;
            int cz = z >> 4;
            if (world.isChunkLoaded(cx, cz)) {
               ChunkSnapshot snap = getChunkSnapshotCached(world, snapshots, cx, cz);
               int lz = z & 15;
               int highest = snap.getHighestBlockYAt(lx, lz);
               int yStart = Math.max(minY, highest - 6);
               int yEnd = Math.min(maxY - 2, highest + 1);
               boolean foundMatureCol = false;
               boolean foundEmptyCol = false;
               boolean foundDirtCol = false;
               boolean foundGrowingCol = false;

               for (int y = yStart; y <= yEnd; y++) {
                  Material m = snap.getBlockType(lx, y, lz);
                  if (!m.isAir()) {
                     double dSq = (x - nearX) * (x - nearX) + (y - nearY) * (y - nearY) + (z - nearZ) * (z - nearZ);
                     if (Tag.CROPS.isTagged(m)) {
                        if (snap.getBlockData(lx, y, lz) instanceof Ageable age && age.getAge() >= age.getMaximumAge()) {
                           if (!foundMatureCol) {
                              String key = x + ":" + y + ":" + z;
                              double penalty = visited.getOrDefault(key, 0L) > now ? 400.0 : 0.0;
                              double score = dSq + penalty;
                              if (score < bestMatureScore) {
                                 bestMatureScore = score;
                                 bestMature = new Location(world, x, y, z);
                              }

                              foundMatureCol = true;
                           }
                        } else if (!foundGrowingCol) {
                           String key = x + ":" + y + ":" + z;
                           if (visited.getOrDefault(key, 0L) <= now && dSq < bestGrowingScore) {
                              bestGrowingScore = dSq;
                              bestGrowing = new Location(world, x, y, z);
                           }

                           foundGrowingCol = true;
                        }
                     } else if (m == Material.COMPOSTER && !foundGrowingCol) {
                        String key = x + ":" + y + ":" + z;
                        if (visited.getOrDefault(key, 0L) <= now && dSq < bestGrowingScore) {
                           bestGrowingScore = dSq;
                           bestGrowing = new Location(world, x, y, z);
                        }

                        foundGrowingCol = true;
                     } else if (m == Material.FARMLAND && !foundEmptyCol && snap.getBlockType(lx, y + 1, lz).isAir()) {
                        String key = x + ":" + y + ":" + z;
                        double penalty = visited.getOrDefault(key, 0L) > now ? 400.0 : 0.0;
                        double score = dSq + penalty;
                        if (score < bestEmptyScore) {
                           bestEmptyScore = score;
                           bestEmpty = new Location(world, x, y, z);
                        }

                        foundEmptyCol = true;
                     } else if (!foundDirtCol
                        && bestMature == null
                        && bestEmpty == null
                        && dSq < bestDirtScore
                        && isTillableSnapshot(world, snapshots, snap, m, x, y, z, lx, lz, minY, maxY)) {
                        String key = x + ":" + y + ":" + z;
                        Location dirtLoc = new Location(world, x, y, z);
                        if (visited.getOrDefault(key, 0L) <= now
                           && !this.construction.isInsideAnyFootprint(dirtLoc, 0)
                           && !this.isProtectedVillageBlock(dirtLoc)) {
                           bestDirtScore = dSq;
                           bestDirt = dirtLoc;
                        }

                        foundDirtCol = true;
                     }
                  }
               }
            }
         }
      }

      return new VillagerBehaviorService.FarmTargets(bestMature, bestEmpty, bestDirt, bestGrowing);
   }

   private static ChunkSnapshot getChunkSnapshotCached(World world, Map<Long, ChunkSnapshot> cache, int cx, int cz) {
      long key = (long)cx << 32 | cz & 4294967295L;
      ChunkSnapshot snap = cache.get(key);
      if (snap != null) {
         return snap;
      }

      long now = System.currentTimeMillis();
      String sharedKey = world.getUID() + ":" + cx + ":" + cz;
      CachedChunkSnapshot cached = SHARED_CHUNK_SNAPSHOTS.get(sharedKey);
      if (cached != null && cached.expiresAt() > now) {
         cache.put(key, cached.snapshot());
         return cached.snapshot();
      }

      snap = world.getChunkAt(cx, cz).getChunkSnapshot(true, false, false);
      cache.put(key, snap);
      if (SHARED_CHUNK_SNAPSHOTS.size() > 1024) {
         SHARED_CHUNK_SNAPSHOTS.entrySet().removeIf(entry -> entry.getValue().expiresAt() < now);
      }

      SHARED_CHUNK_SNAPSHOTS.put(sharedKey, new CachedChunkSnapshot(snap, now + 1200L));
      return snap;
   }

   private static boolean isTillableSnapshot(
      World world, Map<Long, ChunkSnapshot> cache, ChunkSnapshot snap, Material m, int x, int y, int z, int lx, int lz, int minY, int maxY
   ) {
      if (m != Material.DIRT && m != Material.COARSE_DIRT && m != Material.GRASS_BLOCK) {
         return false;
      }

      if (y + 1 < maxY && snap.getBlockType(lx, y + 1, lz).isAir()) {
         int adjFarmland = countAdjacentFarmlandSnapshot(world, cache, x, y, z);
         if (m == Material.GRASS_BLOCK) {
            return adjFarmland >= 3;
         } else {
            return adjFarmland >= 1 ? true : m == Material.DIRT && hasWaterNearbySnapshot(world, cache, x, y, z, 4, minY, maxY);
         }
      } else {
         return false;
      }
   }

   private static int countAdjacentFarmlandSnapshot(World world, Map<Long, ChunkSnapshot> cache, int x, int y, int z) {
      int count = 0;
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

      for (int[] d : dirs) {
         int nx = x + d[0];
         int nz = z + d[1];
         int ncx = nx >> 4;
         int ncz = nz >> 4;
         if (world.isChunkLoaded(ncx, ncz)) {
            ChunkSnapshot ns = getChunkSnapshotCached(world, cache, ncx, ncz);
            if (ns.getBlockType(nx & 15, y, nz & 15) == Material.FARMLAND) {
               count++;
            }
         }
      }

      return count;
   }

   private static boolean hasWaterNearbySnapshot(World world, Map<Long, ChunkSnapshot> cache, int x, int y, int z, int radius, int minY, int maxY) {
      int yLo = Math.max(minY, y - 1);
      int yHi = Math.min(maxY - 1, y + 1);

      for (int dx = -radius; dx <= radius; dx++) {
         int nx = x + dx;
         int ncx = nx >> 4;
         int nlx = nx & 15;

         for (int dz = -radius; dz <= radius; dz++) {
            int nz = z + dz;
            int ncz = nz >> 4;
            if (world.isChunkLoaded(ncx, ncz)) {
               ChunkSnapshot ns = getChunkSnapshotCached(world, cache, ncx, ncz);
               int nlz = nz & 15;

               for (int ny = yLo; ny <= yHi; ny++) {
                  Material type = ns.getBlockType(nlx, ny, nlz);
                  if (type == Material.WATER || type == Material.FROSTED_ICE || type == Material.ICE) {
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   private static boolean isOpenQuarrySky(ChunkSnapshot snap, int lx, int y, int lz, int maxH) {
      for (int dy = 1; dy <= 5; dy++) {
         int yy = y + dy;
         if (yy > maxH - 1) {
            return true;
         }

         Material a = snap.getBlockType(lx, yy, lz);
         if (a.isSolid() || a == Material.WATER || a == Material.LAVA) {
            return false;
         }
      }

      return true;
   }

   private Location findMineStation(World world, Polity polity, Location center, int radius, long now) {
      BuildFootprint shaft = this.construction.findFootprint(polity.id(), "mine-shaft").orElse(null);
      Location anchor = shaft != null ? new Location(world, shaft.centerX() + 0.5, shaft.baseY(), shaft.centerZ() + 0.5) : center;
      if (shaft != null && world.isChunkLoaded(shaft.centerX() >> 4, shaft.centerZ() >> 4)) {
         Location face = this.shaftWorkFace(world, shaft);
         if (face != null) {
            return face;
         }

         Location builtStation = this.findNearbyBlock(
            world, anchor, 4, Material.IRON_ORE, Material.COAL_ORE, Material.GRINDSTONE, Material.STONE, Material.COBBLESTONE
         );
         if (builtStation != null
            && !this.isProtectedVillageBlock(builtStation)
            && builtStation.getBlock().getRelative(0, 1, 0).getType().isAir()) {
            return builtStation;
         }
      }

      VillagerBehaviorService.CachedLocList cached = this.cachedMinesByPolity.get(polity.id());
      List<Location> spots;
      if (cached != null
         && cached.expiresAt() > now
         && (cached.locations().isEmpty() || world.equals(cached.locations().get(0).getWorld()))) {
         spots = cached.locations();
      } else {
         int ax = anchor.getBlockX();
         int az = anchor.getBlockZ();
         int minH = world.getMinHeight() + 1;
         int maxH = world.getMaxHeight() - 1;
         Map<Long, ChunkSnapshot> snapshots = new HashMap<>();
         List<Location> scanned = new ArrayList<>();

         for (int dx = -radius; dx <= radius; dx += 2) {
            int x = ax + dx;
            int cx = x >> 4;
            int lx = x & 15;

            for (int dz = -radius; dz <= radius; dz += 2) {
               int z = az + dz;
               int cz = z >> 4;
               if (world.isChunkLoaded(cx, cz)) {
                  ChunkSnapshot snap = getChunkSnapshotCached(world, snapshots, cx, cz);
                  int lz = z & 15;
                  int gy = ConstructionService.naturalGroundY(snap, lx, lz, minH, maxH);
                  int yStart = Math.max(minH, gy - 7);
                  int yEnd = Math.min(maxH - 1, gy + 4);

                  for (int y = yStart; y <= yEnd; y++) {
                     Material m = snap.getBlockType(lx, y, lz);
                     if (isMineableBlock(m)) {
                        Material above = snap.getBlockType(lx, y + 1, lz);
                        if (!above.isSolid() && above != Material.WATER && above != Material.LAVA && isOpenQuarrySky(snap, lx, y, lz, maxH)) {
                           Location loc = new Location(world, x, y, z);
                           if (!this.isProtectedVillageBlock(loc)) {
                              scanned.add(loc);
                           }
                           break;
                        }
                     }
                  }
               }
            }
         }

         this.cachedMinesByPolity.put(polity.id(), new VillagerBehaviorService.CachedLocList(scanned, now + 8000L));
         spots = scanned;
      }

      Location best = null;
      double bestDist = Double.MAX_VALUE;

      for (Location loc : spots) {
         if (world.equals(loc.getWorld())
            && world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)
            && isMineableBlock(loc.getBlock().getType())
            && !this.isProtectedVillageBlock(loc)) {
            double d = loc.distanceSquared(anchor);
            if (d < bestDist) {
               bestDist = d;
               best = loc;
            }
         }
      }

      return best;
   }

   private Location shaftWorkFace(World world, BuildFootprint shaft) {
      for (int y = shaft.baseY() + 1; y <= shaft.baseY() + 8; y++) {
         for (int x = shaft.minX(); x <= shaft.maxX(); x++) {
            for (int z = shaft.minZ(); z <= shaft.maxZ(); z++) {
               if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                  continue;
               }

               Material type = world.getBlockAt(x, y, z).getType();
               if (type == Material.GRINDSTONE || type == Material.STONECUTTER) {
                  return new Location(world, x, y, z);
               }
            }
         }
      }

      return null;
   }

   private Location findNearbyLecternOrSign(World world, Location center, int radius) {
      int cx = center.getBlockX();
      int cy = center.getBlockY();
      int cz = center.getBlockZ();
      long now = System.currentTimeMillis();
      String cacheKey = world.getUID() + ":LS:" + (cx >> 2) + ":" + (cy >> 2) + ":" + (cz >> 2) + ":" + radius;
      VillagerBehaviorService.CachedBlock hit = this.nearbyBlockCache.get(cacheKey);
      if (hit != null && hit.expiresAt() > now) {
         if (hit.loc() == null) {
            return null;
         }

         if (world.isChunkLoaded(hit.loc().getBlockX() >> 4, hit.loc().getBlockZ() >> 4)) {
            Material cm = hit.loc().getBlock().getType();
            if (cm == Material.LECTERN || Tag.ALL_SIGNS.isTagged(cm)) {
               return hit.loc();
            }
         }
      }

      Map<Long, ChunkSnapshot> snapshots = new HashMap<>();
      int minY = world.getMinHeight();
      int maxY = world.getMaxHeight() - 1;
      Location best = null;
      double bestDist = Double.MAX_VALUE;

      for (int dx = -radius; dx <= radius; dx += 2) {
         int x = cx + dx;
         int chunkX = x >> 4;
         int lx = x & 15;

         for (int dz = -radius; dz <= radius; dz += 2) {
            int z = cz + dz;
            int chunkZ = z >> 4;
            if (world.isChunkLoaded(chunkX, chunkZ)) {
               ChunkSnapshot snap = getChunkSnapshotCached(world, snapshots, chunkX, chunkZ);
               int lz = z & 15;
               int yLo = Math.max(minY, cy - 4);
               int yHi = Math.min(maxY, cy + 6);

               for (int y = yLo; y <= yHi; y++) {
                  Material type = snap.getBlockType(lx, y, lz);
                  if (type == Material.LECTERN || Tag.ALL_SIGNS.isTagged(type)) {
                     double d = (x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz);
                     if (d < bestDist) {
                        bestDist = d;
                        best = new Location(world, x, y, z);
                     }
                  }
               }
            }
         }
      }

      this.nearbyBlockCache.put(cacheKey, new VillagerBehaviorService.CachedBlock(best, now + 10000L));
      return best;
   }

   private Location findNearbyBlock(World world, Location center, int radius, Material... targets) {
      int cx = center.getBlockX();
      int cy = center.getBlockY();
      int cz = center.getBlockZ();
      long now = System.currentTimeMillis();
      StringBuilder kb = new StringBuilder(64).append(world.getUID()).append(':').append(cx >> 2).append(':').append(cy >> 2).append(':').append(cz >> 2).append(':').append(radius);

      for (Material t : targets) {
         kb.append(':').append(t.ordinal());
      }

      String cacheKey = kb.toString();
      VillagerBehaviorService.CachedBlock hit = this.nearbyBlockCache.get(cacheKey);
      if (hit != null && hit.expiresAt() > now) {
         if (hit.loc() == null) {
            return null;
         }

         if (world.isChunkLoaded(hit.loc().getBlockX() >> 4, hit.loc().getBlockZ() >> 4)) {
            Material cm = hit.loc().getBlock().getType();

            for (Material t : targets) {
               if (cm == t) {
                  return hit.loc();
               }
            }
         }
      }

      Map<Long, ChunkSnapshot> snapshots = new HashMap<>();
      int minY = world.getMinHeight();
      int maxY = world.getMaxHeight() - 1;
      Location best = null;
      double bestDist = Double.MAX_VALUE;

      for (int dx = -radius; dx <= radius; dx += 2) {
         int x = cx + dx;
         int chunkX = x >> 4;
         int lx = x & 15;

         for (int dz = -radius; dz <= radius; dz += 2) {
            int z = cz + dz;
            int chunkZ = z >> 4;
            if (world.isChunkLoaded(chunkX, chunkZ)) {
               ChunkSnapshot snap = getChunkSnapshotCached(world, snapshots, chunkX, chunkZ);
               int lz = z & 15;
               int yLo = Math.max(minY, cy - 4);
               int yHi = Math.min(maxY, cy + 6);

               for (int y = yLo; y <= yHi; y++) {
                  Material type = snap.getBlockType(lx, y, lz);

                  for (Material t : targets) {
                     if (type == t) {
                        double d = (x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz);
                        if (d < bestDist) {
                           bestDist = d;
                           best = new Location(world, x, y, z);
                        }
                     }
                  }
               }
            }
         }
      }

      this.nearbyBlockCache.put(cacheKey, new VillagerBehaviorService.CachedBlock(best, now + 10000L));
      return best;
   }

   private static boolean isMatureCrop(Block b) {
      return Tag.CROPS.isTagged(b.getType()) && b.getBlockData() instanceof Ageable age && age.getAge() >= age.getMaximumAge();
   }

   private static boolean isEmptyFarmland(Block b) {
      return b.getType() == Material.FARMLAND && b.getRelative(0, 1, 0).getType().isAir();
   }

   private static boolean isTillableSoil(Block b) {
      Material m = b.getType();
      if (m != Material.DIRT && m != Material.COARSE_DIRT && m != Material.GRASS_BLOCK) {
         return false;
      } else if (!b.getRelative(0, 1, 0).getType().isAir()) {
         return false;
      } else {
         World w = b.getWorld();
         int x = b.getX();
         int y = b.getY();
         int z = b.getZ();
         int adjFarmland = countAdjacentFarmland(w, x, y, z);
         if (m == Material.GRASS_BLOCK) {
            return adjFarmland >= 3;
         } else {
            return adjFarmland >= 1 ? true : m == Material.DIRT && hasWaterNearby(w, x, y, z, 4);
         }
      }
   }

   private static int countAdjacentFarmland(World w, int x, int y, int z) {
      int count = 0;
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

      for (int[] d : dirs) {
         if (w.isChunkLoaded(x + d[0] >> 4, z + d[1] >> 4) && w.getBlockAt(x + d[0], y, z + d[1]).getType() == Material.FARMLAND) {
            count++;
         }
      }

      return count;
   }

   private static boolean hasWaterNearby(World world, int x, int y, int z, int radius) {
      for (int dx = -radius; dx <= radius; dx++) {
         for (int dz = -radius; dz <= radius; dz++) {
            for (int dy = -1; dy <= 1; dy++) {
               if (world.isChunkLoaded(x + dx >> 4, z + dz >> 4)) {
                  Material type = world.getBlockAt(x + dx, y + dy, z + dz).getType();
                  if (type == Material.WATER || type == Material.FROSTED_ICE || type == Material.ICE) {
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   private void plantCropPlanted(Polity polity, Block farmland) {
      Block above = farmland.getRelative(0, 1, 0);
      if (!above.getType().isAir()) {
         return;
      }

      Material crop = switch ((int)(Math.random() * 4.0)) {
         case 0 -> Material.WHEAT;
         case 1 -> Material.CARROTS;
         case 2 -> Material.POTATOES;
         default -> Material.BEETROOTS;
      };
      above.setType(crop, false);
      if (above.getBlockData() instanceof Ageable age) {
         age.setAge(0);
         above.setBlockData(age, false);
      }
   }

   private static boolean isSeedGrass(Block b) {
      if (b == null) {
         return false;
      }

      Material m = b.getType();
      return m == Material.SHORT_GRASS || m == Material.TALL_GRASS || m == Material.FERN || m == Material.LARGE_FERN;
   }

   private Location findSeedGrass(World world, Location center, int radius) {
      int bx = center.getBlockX();
      int bz = center.getBlockZ();
      Location best = null;
      double bestDist = Double.MAX_VALUE;

      for (int dx = -radius; dx <= radius; dx++) {
         for (int dz = -radius; dz <= radius; dz++) {
            if (dx * dx + dz * dz > radius * radius) {
               continue;
            }

            int x = bx + dx;
            int z = bz + dz;
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
               continue;
            }

            int gy = ConstructionService.naturalGroundY(world, x, z);
            for (int y = gy; y <= gy + 2; y++) {
               Block b = world.getBlockAt(x, y, z);
               if (isSeedGrass(b) && !this.isProtectedVillageBlock(b.getLocation())) {
                  double d = b.getLocation().distanceSquared(center);
                  if (d < bestDist) {
                     bestDist = d;
                     best = b.getLocation();
                  }
               }
            }
         }
      }

      return best;
   }

   private boolean hasSeedStock(Polity polity) {
      MillService mill = this.economy != null ? this.economy.mill() : null;
      if (mill != null && mill.grainOf(polity) > 0) {
         return true;
      }

      return this.settlements.get(polity).food() > 0;
   }

   private void creditSeedHarvest(Polity polity, int x, int y, int z) {
      MillService mill = this.economy != null ? this.economy.mill() : null;
      boolean credited = mill != null && mill.addGrain(polity, 1) > 0;
      if (!credited) {
         try {
            this.settlements.deposit(polity, "food", 1);
         } catch (SQLException ignored) {
         }
      }

      this.settlements.logHarvest(polity.id(), "food", x, y, z);
   }

   private boolean consumeSeedStock(Polity polity) {
      MillService mill = this.economy != null ? this.economy.mill() : null;
      if (mill != null && mill.takeGrain(polity, 1) > 0) {
         return true;
      }

      try {
         return this.settlements.withdraw(polity, "food", 1);
      } catch (SQLException exception) {
         return false;
      }
   }

   private static boolean isAnyCropOrComposter(Block b) {
      return Tag.CROPS.isTagged(b.getType()) || b.getType() == Material.COMPOSTER;
   }

   private static boolean isForageableWoodScrap(Material m) {
      return m == Material.DEAD_BUSH
         || m == Material.CACTUS
         || m == Material.BAMBOO
         || m == Material.BROWN_MUSHROOM_BLOCK
         || m == Material.RED_MUSHROOM_BLOCK
         || m == Material.MANGROVE_ROOTS
         || m == Material.AZALEA
         || m == Material.FLOWERING_AZALEA;
   }

   private Location findWoodScrap(World world, Location near, int radius) {
      int bx = near.getBlockX();
      int bz = near.getBlockZ();
      int minH = world.getMinHeight() + 1;
      int maxH = world.getMaxHeight() - 1;
      Map<Long, ChunkSnapshot> snapshots = new HashMap<>();
      Location best = null;
      double bestDist = Double.MAX_VALUE;

      for (int dx = -radius; dx <= radius; dx += 2) {
         int x = bx + dx;
         int cx = x >> 4;
         int lx = x & 15;

         for (int dz = -radius; dz <= radius; dz += 2) {
            int z = bz + dz;
            int cz = z >> 4;
            if (world.isChunkLoaded(cx, cz)) {
               ChunkSnapshot snap = getChunkSnapshotCached(world, snapshots, cx, cz);
               int lz = z & 15;
               int gy = ConstructionService.naturalGroundY(snap, lx, lz, minH, maxH);

               for (int y = Math.max(minH, gy); y <= Math.min(maxH - 1, gy + 3); y++) {
                  Material m = snap.getBlockType(lx, y, lz);
                  if (isForageableWoodScrap(m)) {
                     Location loc = new Location(world, x, y, z);
                     if (!this.isProtectedVillageBlock(loc)) {
                        double d = loc.distanceSquared(near);
                        if (d < bestDist) {
                           bestDist = d;
                           best = loc;
                        }
                        break;
                     }
                  }
               }
            }
         }
      }

      return best;
   }

   private boolean tryPlantBiomeSapling(World world, Location center, long polityId) {
      int bx = center.getBlockX();
      int bz = center.getBlockZ();
      int saplings = 0;
      int trees = 0;

      for (int dx = -36; dx <= 36; dx += 3) {
         for (int dz = -36; dz <= 36; dz += 3) {
            int x = bx + dx;
            int z = bz + dz;
            if (world.isChunkLoaded(x >> 4, z >> 4)) {
               int y = ConstructionService.naturalGroundY(world, x, z);

               for (int dy = 0; dy <= 3; dy++) {
                  Material m = world.getBlockAt(x, y + dy, z).getType();
                  if (Tag.SAPLINGS.isTagged(m)) {
                     saplings++;
                  }

                  if (dy >= 1 && Tag.LOGS.isTagged(m)) {
                     trees++;
                     break;
                  }
               }

               if (saplings >= 5 || trees >= 12) {
                  return false;
               }
            }
         }
      }

      for (int attempt = 0; attempt < 24; attempt++) {
         double angle = Math.random() * Math.PI * 2.0;
         int r = 18 + (int)(Math.random() * 18.0);
         int x = bx + (int)Math.round(Math.cos(angle) * r);
         int z = bz + (int)Math.round(Math.sin(angle) * r);
         if (world.isChunkLoaded(x >> 4, z >> 4)) {
            int y = ConstructionService.naturalGroundY(world, x, z);
            Location spot = new Location(world, x, y, z);
            Block ground = world.getBlockAt(x, y - 1, z);
            Material gm = ground.getType();
            if (this.canPlantSaplingCleanly(world, center, polityId, x, y, z)) {
               String biomeKey = world.getBiome(spot).getKey().getKey();
               Material sapling = biomeSaplingFor(biomeKey);
               world.getBlockAt(x, y, z).setType(sapling, false);
               world.spawnParticle(Particle.HAPPY_VILLAGER, spot.clone().add(0.5, 0.3, 0.5), 4, 0.2, 0.1, 0.2, 0.0);
               return true;
            }

            if ((gm == Material.SAND || gm == Material.RED_SAND || gm == Material.GRAVEL)
               && hasWaterNearby(world, x, y - 1, z, 5)
               && this.hasSaplingClearanceAndSpacing(world, center, polityId, x, y, z, true)) {
               ground.setType(Material.DIRT, false);
               world.getBlockAt(x, y, z).setType(Material.ACACIA_SAPLING, false);
               world.spawnParticle(Particle.HAPPY_VILLAGER, spot.clone().add(0.5, 0.3, 0.5), 5, 0.2, 0.1, 0.2, 0.0);
               return true;
            }
         }
      }

      return false;
   }

   private boolean canPlantSaplingCleanly(World world, Location center, long polityId, int x, int y, int z) {
      Block ground = world.getBlockAt(x, y - 1, z);
      return !isSaplingSoil(ground.getType()) ? false : this.hasSaplingClearanceAndSpacing(world, center, polityId, x, y, z, false);
   }

   private boolean hasSaplingClearanceAndSpacing(World world, Location center, long polityId, int x, int y, int z, boolean oasisSand) {
      double dxC = x - center.getX();
      double dzC = z - center.getZ();
      double distSq = dxC * dxC + dzC * dzC;
      if (!(distSq < 324.0) && !(distSq > 1764.0)) {
         Location spot = new Location(world, x, y, z);
         if (!this.isProtectedVillageBlock(spot) && !this.construction.isInsideAnyFootprint(spot, 5)) {
            if (this.vanillaScanner != null && this.vanillaScanner.overlapsHomeOrDoorway(world.getUID(), x - 4, z - 4, x + 4, z + 4, 1)) {
               return false;
            }

            Block target = world.getBlockAt(x, y, z);
            if (!target.getType().isAir()) {
               return false;
            }

            for (int dy = 1; dy <= 6; dy++) {
               Block above = world.getBlockAt(x, y + dy, z);
               Material am = above.getType();
               if (!am.isAir()) {
                  return false;
               }
            }

            for (int dx = -5; dx <= 5; dx++) {
               for (int dz = -5; dz <= 5; dz++) {
                  int nx = x + dx;
                  int nz = z + dz;
                  if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                     return false;
                  }

                  for (int dy = -2; dy <= 5; dy++) {
                     Material m = world.getBlockAt(nx, y + dy, nz).getType();
                     if (!m.isAir()) {
                        if (Tag.SAPLINGS.isTagged(m)
                           || Tag.LOGS.isTagged(m)
                           || Tag.DOORS.isTagged(m)
                           || Tag.BEDS.isTagged(m)
                           || Tag.FENCES.isTagged(m)
                           || Tag.WALLS.isTagged(m)
                           || Tag.ALL_SIGNS.isTagged(m)
                           || m == Material.CHEST
                           || m == Material.BARREL
                           || RoadStandard.isRoadSurface(m)) {
                           return false;
                        }

                        if (!oasisSand && (m == Material.WATER || m == Material.LAVA)) {
                           return false;
                        }
                     }
                  }
               }
            }

            for (int[] off : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               int ny = ConstructionService.naturalGroundY(world, x + off[0], z + off[1]);
               if (Math.abs(ny - y) > 1) {
                  return false;
               }
            }

            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static Material biomeSaplingFor(String biomeKey) {
      if (biomeKey.contains("desert") || biomeKey.contains("badlands") || biomeKey.contains("savanna")) {
         return Material.ACACIA_SAPLING;
      } else if (biomeKey.contains("taiga") || biomeKey.contains("snow") || biomeKey.contains("peaks")) {
         return Material.SPRUCE_SAPLING;
      } else if (biomeKey.contains("birch")) {
         return Material.BIRCH_SAPLING;
      } else if (biomeKey.contains("jungle")) {
         return Material.JUNGLE_SAPLING;
      } else {
         return biomeKey.contains("cherry") ? Material.CHERRY_SAPLING : Material.OAK_SAPLING;
      }
   }

   private boolean fillQuarryPit(World world, int x, int y, int z) {
      int level = y;

      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         int tx = x + d[0];
         int tz = z + d[1];
         if (!world.isChunkLoaded(tx >> 4, tz >> 4)) {
            return false;
         }

         for (int yy = y + 4; yy >= y; yy--) {
            Material m = world.getBlockAt(tx, yy, tz).getType();
            if (m.isSolid() && !Tag.LEAVES.isTagged(m) && !Tag.LOGS.isTagged(m)) {
               level = Math.max(level, yy);
               break;
            }
         }
      }

      if (level <= y) {
         return false;
      }

      for (int yy = y; yy <= level; yy++) {
         world.getBlockAt(x, yy, z).setType(yy == level ? Material.GRASS_BLOCK : Material.DIRT, false);
      }

      return true;
   }

   private Location findStarterQuarry(World world, Polity polity, Location center, Location near) {
      int minH = world.getMinHeight() + 1;
      int maxH = world.getMaxHeight() - 1;
      int bx = near.getBlockX();
      int bz = near.getBlockZ();
      Location best = null;
      double bestDist = Double.MAX_VALUE;

      for (int dx = -10; dx <= 10; dx++) {
         for (int dz = -10; dz <= 10; dz++) {
            int x = bx + dx;
            int z = bz + dz;
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
               continue;
            }

            double fromCenter = Math.hypot(x - center.getBlockX(), z - center.getBlockZ());
            if (fromCenter < 24.0 || fromCenter > 48.0) {
               continue;
            }

            Location probe = new Location(world, x, 0, z);
            if (this.construction.isInsideAnyFootprint(probe, 8)) {
               continue;
            }

            int topY = Math.min(maxH - 1, world.getHighestBlockYAt(x, z));
            if (topY <= minH + 2 || !isQuarryCap(world.getBlockAt(x, topY, z).getType())) {
               continue;
            }

            int stoneY = -1;

            for (int d = 1; d <= 3 && topY - d > minH; d++) {
               Material below = world.getBlockAt(x, topY - d, z).getType();
               if (below == Material.STONE || below == Material.ANDESITE || below == Material.DIORITE || below == Material.GRANITE) {
                  stoneY = topY - d;
                  break;
               }

               if (!isQuarryCap(below)) {
                  break;
               }
            }

            if (stoneY < 0) {
               continue;
            }

            Location stone = new Location(world, x, stoneY, z);
            if (this.isProtectedVillageBlock(stone)) {
               continue;
            }

            double d2 = stone.distanceSquared(near);
            if (d2 < bestDist) {
               bestDist = d2;
               best = stone;
            }
         }
      }

      return best;
   }

   private static boolean isQuarryCap(Material m) {
      return m == Material.GRASS_BLOCK
         || m == Material.DIRT
         || m == Material.COARSE_DIRT
         || m == Material.PODZOL
         || m == Material.ROOTED_DIRT
         || m == Material.MYCELIUM
         || m == Material.SAND
         || m == Material.RED_SAND
         || m == Material.GRAVEL
         || m == Material.MUD
         || m == Material.CLAY;
   }

   private static boolean isMineableBlock(Material m) {
      return m == Material.IRON_ORE
         || m == Material.DEEPSLATE_IRON_ORE
         || m == Material.COAL_ORE
         || m == Material.DEEPSLATE_COAL_ORE
         || m == Material.COBBLESTONE
         || m == Material.STONE
         || m == Material.ANDESITE
         || m == Material.DIORITE
         || m == Material.GRANITE
         || m == Material.DEEPSLATE
         || m == Material.SANDSTONE
         || m == Material.RED_SANDSTONE
         || m == Material.TERRACOTTA
         || m == Material.GRAVEL
         || m == Material.PACKED_MUD
         || m == Material.TUFF
         || m == Material.CALCITE
         || m == Material.BASALT
         || m == Material.BLACKSTONE;
   }

   private static boolean isSaplingSoil(Material m) {
      return m == Material.GRASS_BLOCK || m == Material.DIRT || m == Material.COARSE_DIRT || m == Material.PODZOL || m == Material.ROOTED_DIRT;
   }

   private static Material matchingSapling(Material logType) {
      String n = logType.name();
      if (n.startsWith("SPRUCE")) {
         return Material.SPRUCE_SAPLING;
      } else if (n.startsWith("BIRCH")) {
         return Material.BIRCH_SAPLING;
      } else if (n.startsWith("ACACIA")) {
         return Material.ACACIA_SAPLING;
      } else if (n.startsWith("JUNGLE")) {
         return Material.JUNGLE_SAPLING;
      } else {
         return n.startsWith("CHERRY") ? Material.CHERRY_SAPLING : Material.OAK_SAPLING;
      }
   }

   private static boolean isForgeStation(Material m) {
      return m == Material.BLAST_FURNACE
         || m == Material.SMITHING_TABLE
         || m == Material.ANVIL
         || m == Material.FURNACE
         || m == Material.GRINDSTONE
         || m == Material.SMOKER
         || m == Material.STONECUTTER
         || m == Material.CAMPFIRE;
   }

   private static Location villageCenter(World world, Polity polity) {
      int x = (polity.centerChunkX() << 4) + 8;
      int z = (polity.centerChunkZ() << 4) + 8;
      return safeGroundAt(world, x, z);
   }

   private static void face(Mob mob, Location target) {
      Vector dir = target.toVector().subtract(mob.getEyeLocation().toVector());
      if (!(dir.lengthSquared() < 0.001)) {
         float yaw = (float)Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
         float pitch = (float)Math.toDegrees(-Math.atan2(dir.getY(), Math.hypot(dir.getX(), dir.getZ())));
         mob.setRotation(yaw, pitch);
      }
   }

   private static void gentleLookAt(Mob mob, Location target) {
      if (target != null && target.getWorld() != null && target.getWorld().equals(mob.getWorld())) {
         Vector dir = target.toVector().subtract(mob.getEyeLocation().toVector());
         if (!(dir.lengthSquared() < 0.04)) {
            float desiredYaw = (float)Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
            float curYaw = mob.getLocation().getYaw();
            float delta = desiredYaw - curYaw;

            while (delta > 180.0F) {
               delta -= 360.0F;
            }

            while (delta < -180.0F) {
               delta += 360.0F;
            }

            float step = Math.max(-20.0F, Math.min(20.0F, delta));
            float desiredPitch = (float)Math.toDegrees(-Math.atan2(dir.getY(), Math.hypot(dir.getX(), dir.getZ())));
            float clampedPitch = Math.max(-14.0F, Math.min(14.0F, desiredPitch));
            mob.setRotation(curYaw + step, clampedPitch);
         }
      }
   }

   private static boolean hasLineOfSight(Mob mob, Location target) {
      Location start = mob.getEyeLocation();
      Vector dir = target.toVector().subtract(start.toVector());
      double len = dir.length();
      if (len < 0.5) {
         return true;
      }

      dir.normalize();
      World w = mob.getWorld();
      int steps = (int)Math.ceil(len / 0.5);

      for (int i = 1; i <= steps; i++) {
         Location check = start.clone().add(dir.getX() * i * 0.5, dir.getY() * i * 0.5, dir.getZ() * i * 0.5);
         if (!w.isChunkLoaded(check.getBlockX() >> 4, check.getBlockZ() >> 4)) {
            return false;
         }

         Block b = w.getBlockAt(check.getBlockX(), check.getBlockY(), check.getBlockZ());
         if (!b.isPassable() && !b.isLiquid()) {
            return false;
         }
      }

      return true;
   }

   private record CachedBlock(Location loc, long expiresAt) {
   }

   private record CachedLocList(List<Location> locations, long expiresAt) {
   }

   private record CachedChunkSnapshot(ChunkSnapshot snapshot, long expiresAt) {
   }

   private record CachedPatrolRoutes(List<Location> interior, List<Location> perimeter, List<Location> golem, long expiresAt) {
   }

   private record ContourNode(int dx, int dy, int dz, int steps, double gCost, double fScore) {
   }

   private record FarmTargets(Location mature, Location emptyFarmland, Location dirtToHoe, Location growingOrComposter) {
   }

   private record RescueBlockRecord(Location loc, BlockData previousData, long expiresAt) {
   }

   private record ThreatAlarm(UUID threatId, Location location, long expiresAt) {
   }

   private static final class WorkerState {
      TaskState state = TaskState.IDLE;
      String detail = "";
      Location target;
      Location lastPathDest;
      Location activeWaypoint;
      long waypointUntil;
      String carryingResource;
      int carryAmount;
      int workTicks;
      int subPhase;
      long phaseUntil;
      long lastAttackAt;
      long nextScanAt;
      long nextBedScanAt;
      String bedKey;
      long bedDeadline;
      double bedBestDistSq = Double.MAX_VALUE;
      int bedFailures;
      double lastX;
      double lastY;
      double lastZ;
      int stagnantTicks;
      int rooftopTicks;
      int moveFailCount;
      int descentRetries;
      double lastBestDistSq = Double.MAX_VALUE;
      int combatTicks;
      long selfDefenseCooldownUntil;
      long nextRepathAt;
      String temporaryDetail;
      long temporaryDetailUntil;
      String lastAvatarSig;
      Location assemblySpot;
      long assemblySpotUntil;
      double anchorX;
      double anchorY;
      double anchorZ;
      boolean anchorInitialized;
      int stuckNearAnchorTicks;
      boolean stillTrackInit;
      double stillTrackX;
      double stillTrackZ;
      long stillSinceMs;
      long waterHazardSince;
      long nextEscapeDigAt;
      long nextArsonAt;
      long toolJobId = -1L;
      long toolFetchStartedAt;
      long workStallJob = -1L;
      long workStallAt;
      long skippedJobId = -1L;
      long skippedJobUntil;
      long escapeWindowStartMs;
      int escapeDigsInWindow;
      long nextEscapeRouteCheckAt;
      boolean escapeRouteOpen;
      int escapeEpisodeDigs;
      boolean escapeEpisodeInit;
      double escapeEpisodeX;
      double escapeEpisodeY;
      double escapeEpisodeZ;
      float lastYaw;
      boolean yawInitialized;
      float spinAccumDeg;
      int recoveryCount;
      Location recoveryForTarget;
      Map<String, Long> badTargets;
      UUID stickyTargetId;
      long stickyTargetUntil;
      int committedDefenseMode;
      long modeCommitUntil;
      String expeditionResource;
      Location haulDest;
      ItemStack haulStack;
      long haulCrateJobId;
      Location expeditionTarget;
      long expeditionUntil;
      long nextExpeditionAt;
      Location cachedContourStep;
      long nextContourAt;
      long nextWaterRescueAt;
      Location cachedWaterSafe;
   }

   private record WorldSnapshot(Map<Long, List<Villager>> villagersByPolity, Map<Long, List<IronGolem>> golemsByPolity, List<LivingEntity> potentialThreats) {
   }
}
