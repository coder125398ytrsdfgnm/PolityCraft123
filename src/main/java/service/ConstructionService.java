package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BlockTask;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.BuildJob;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoadStandard;
import dev.politycraft.model.PolityContainer;
import dev.politycraft.model.PolitySign;
import dev.politycraft.model.RepairEntry;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.SignRole;
import dev.politycraft.model.StructureBlock;
import dev.politycraft.model.StructureKind;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Axis;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Bisected.Half;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Lantern;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.block.data.type.Bed.Part;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

public final class ConstructionService {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final SettlementLedger settlements;
   private final StorageService storage;
   private final RoleService roles;
   private final HeraldryService heraldry;
   private final SignBoardService signBoard;
   private LeadershipLedger leadership;
   private VanillaVillageScanner vanilla;
   private PoliticsService politics;
   private RoadModernizationService roadModernization;
   private EconomyService economy;
   private final Map<Long, BuildJob> jobs = new HashMap<>();
   private final Map<Long, Location> siteSigns = new HashMap<>();
   private final Map<Long, List<Location>> siteScaffolding = new HashMap<>();
   private final Map<Long, Long> upgradeTargetFootprint = new HashMap<>();
   private final Map<String, RepairEntry> pendingRepairs = new HashMap<>();
   private final List<BuildFootprint> footprints = new ArrayList<>();
   private final Map<Long, List<BuildFootprint>> footprintsByPolity = new HashMap<>();
   private final Map<UUID, List<BuildFootprint>> footprintsByWorld = new HashMap<>();
   private final Map<Long, ConstructionService.ClearPlotTask> activeClearTasks = new ConcurrentHashMap<>();
   private final Map<UUID, Map<Long, Boolean>> siteColumnChecks = new HashMap<>();
   private final Map<Long, Long> nextAutoClearProbeAt = new ConcurrentHashMap<>();
   private final Map<Long, Map<Long, Long>> clearSpotCooldownUntil = new ConcurrentHashMap<>();
   private final Map<Long, Long> clearTaskProgressAt = new ConcurrentHashMap<>();
   private final Map<Long, Integer> aqueductWater = new ConcurrentHashMap<>();
   private final Map<Long, Long> aqueductLastRefillAt = new ConcurrentHashMap<>();
   private final Set<Long> aqueductDryLogged = ConcurrentHashMap.newKeySet();
   private final Map<Long, int[]> newlyClearedRoadConnect = new ConcurrentHashMap<>();
   private final Map<Long, Map<String, Long>> jobBadWorkTargets = new ConcurrentHashMap<>();
   private final Map<Long, Integer> siteCrates = new ConcurrentHashMap<>();
   private final Map<Long, Integer> siteCrateBlocks = new ConcurrentHashMap<>();
   private final Map<Long, Long> nextSiteFetchAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> siteWaitSince = new ConcurrentHashMap<>();
   private final Map<Long, Long> jobProgressAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> repairProgressAt = new ConcurrentHashMap<>();
   private final Map<Long, Integer> repairSeenBlock = new ConcurrentHashMap<>();
   private final Map<String, Long> emptyStructureChunkCache = new ConcurrentHashMap<>();
   private final Map<Long, Integer> repairsCompleted = new ConcurrentHashMap<>();
   private final Map<Long, String> blueprintUpgradeTargets = new ConcurrentHashMap<>();
   private long tick;
   private ChainOfCommandService chainOfCommand;

   public ConstructionService(
      JavaPlugin plugin,
      PolityStore store,
      PolityRegistry registry,
      SettlementLedger settlements,
      StorageService storage,
      RoleService roles,
      HeraldryService heraldry,
      SignBoardService signBoard
   ) throws SQLException {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.settlements = settlements;
      this.storage = storage;
      this.roles = roles;
      this.heraldry = heraldry;
      this.signBoard = signBoard;

      for (BuildJob job : store.loadBuildJobs()) {
         if (job.nextBlock() < job.plan().size()) {
            if ("repair".equals(job.blueprint()) && this.isOrphanRepair(job)) {
               try {
                  store.deleteBuildJob(job.id());
               } catch (SQLException ignored) {
               }
               continue;
            }

            this.jobs.put(job.id(), job);
            this.restoreBuildMeta(job);
         }
      }

      for (RepairEntry entry : store.loadRepairs()) {
         this.pendingRepairs.put(entry.key(), entry);
      }

      this.footprints.addAll(store.loadFootprints());
      this.rebuildFootprintIndex();
      this.loadAqueductState();
      this.loadClearTasks();
   }

   private void rebuildFootprintIndex() {
      this.footprintsByPolity.clear();
      this.footprintsByWorld.clear();

      for (BuildFootprint fp : this.footprints) {
         this.footprintsByPolity.computeIfAbsent(fp.polityId(), k -> new ArrayList<>()).add(fp);
         this.footprintsByWorld.computeIfAbsent(fp.worldId(), k -> new ArrayList<>()).add(fp);
      }
   }

   private List<BuildFootprint> footprintsInWorld(UUID worldId) {
      List<BuildFootprint> list = this.footprintsByWorld.get(worldId);
      return list == null ? List.of() : list;
   }

   public void setLeadership(LeadershipLedger leadership) {
      this.leadership = leadership;
   }

   public void setChainOfCommand(ChainOfCommandService chainOfCommand) {
      this.chainOfCommand = chainOfCommand;
   }

   public void setRoadModernization(RoadModernizationService roadModernization) {
      this.roadModernization = roadModernization;
   }

   public void setVanillaScanner(VanillaVillageScanner vanilla) {
      this.vanilla = vanilla;
   }

   public void setPolitics(PoliticsService politics) {
      this.politics = politics;
   }

   public void setEconomy(EconomyService economy) {
      this.economy = economy;
   }

   public int rushActiveBuild(Polity polity, World world, int maxBlocks) {
      if (polity == null || world == null || maxBlocks <= 0) {
         return 0;
      }

      BuildJob target = null;

      for (BuildJob j : this.jobs.values()) {
         if (j.polityId() == polity.id() && j.worldId().equals(world.getUID()) && j.nextBlock() < j.plan().size()) {
            if (target == null) {
               target = j;
               continue;
            }

            boolean jResidential = isResidentialBlueprint(j.blueprint());
            boolean tResidential = isResidentialBlueprint(target.blueprint());
            if (jResidential != tResidential ? jResidential : j.createdAt() < target.createdAt()) {
               target = j;
            }
         }
      }

      if (target == null) {
         return 0;
      }

      boolean isUpgrade = this.upgradeTargetFootprint.containsKey(target.id()) || this.blueprintUpgradeTargets.containsKey(target.id());
      boolean isRepair = "repair".equals(target.blueprint());
      if (!isRepair) {
         long tod = world.getTime() % 24000L;
         if (tod >= 13000L && tod < 23000L) {
            return 0;
         }

         Location workTarget = this.builderWorkTarget(world, target, null);
         Villager builder = this.findBuilder(new ArrayList<>(world.getEntitiesByClass(Villager.class)), target);
         if (builder == null || workTarget == null) {
            return 0;
         }

         double workRadius = Math.max(5.0, this.plugin.getConfig().getDouble("building.builder-work-radius", 9.0));
         double bdx = builder.getLocation().getX() - workTarget.getX();
         double bdz = builder.getLocation().getZ() - workTarget.getZ();
         if (bdx * bdx + bdz * bdz > workRadius * workRadius) {
            return 0;
         }

         if (!this.ensureSiteMaterials(polity, target)) {
            return 0;
         }
      }

      int cap = Math.max(target.nextBlock(), target.plan().size() - 1);
      int placed = 0;
      Location last = null;

      while (placed < maxBlocks && target.nextBlock() < cap) {
         BlockTask task = target.plan().get(target.nextBlock());
         if (!world.isChunkLoaded(task.x() >> 4, task.z() >> 4)) {
            break;
         }

         if (task.material() != Material.AIR && !task.material().isBlock()) {
            target = target.withProgress(target.nextBlock() + 1);
            this.jobs.put(target.id(), target);
            continue;
         }

         Block block = world.getBlockAt(task.x(), task.y(), task.z());
         if (block.getType() != task.material()) {
            if (task.material() == Material.AIR) {
               if (isRepair) {
                  break;
               }

               Material current = block.getType();
               if (current == Material.SCAFFOLDING || isNaturalObstruction(current)) {
                  block.setType(Material.AIR, false);
                  last = block.getLocation().add(0.5, 0.5, 0.5);
                  placed++;
               } else {
                  break;
               }
            } else if (isUpgrade || isRepair || block.isPassable() || !this.isProtectedPolityBlock(block)) {
               this.place(block, task, polity);
               last = block.getLocation().add(0.5, 0.5, 0.5);
               placed++;
            } else {
               break;
            }
         }

         target = target.withProgress(target.nextBlock() + 1);
         this.jobs.put(target.id(), target);
         this.jobProgressAt.put(target.id(), System.currentTimeMillis());
      }

      if (placed > 0) {
         this.consumeSiteCrateBlocks(target.id(), placed);

         try {
            this.store.saveBuildProgress(target);
         } catch (SQLException var12) {
         }

         if (last != null) {
            world.spawnParticle(Particle.HAPPY_VILLAGER, last, 10, 0.4, 0.4, 0.4, 0.02);
            world.playSound(last, Sound.BLOCK_ANVIL_USE, 0.55F, 1.25F);
         }
      }

      return placed;
   }

   public int footprintCount(long polityId) {
      List<BuildFootprint> list = this.footprintsByPolity.get(polityId);
      return list == null ? 0 : list.size();
   }

   public List<BuildFootprint> footprintsOf(long polityId) {
      List<BuildFootprint> list = this.footprintsByPolity.get(polityId);
      return list == null ? List.of() : list;
   }

   public boolean removeStructureFootprint(Polity polity, BuildFootprint fp, World world, int topMargin) {
      if (polity == null || fp == null || world == null || !world.getUID().equals(fp.worldId())) {
         return false;
      }

      int maxY = Math.min(world.getMaxHeight() - 1, fp.baseY() + topMargin);
      int minY = Math.max(world.getMinHeight(), fp.baseY());

      for (int x = fp.minX(); x <= fp.maxX(); x++) {
         for (int z = fp.minZ(); z <= fp.maxZ(); z++) {
            for (int y = minY; y <= maxY; y++) {
               Block b = world.getBlockAt(x, y, z);
               if (!b.getType().isAir() && b.getType() != Material.BEDROCK) {
                  b.setType(Material.AIR, false);
               }
            }
         }
      }

      try {
         this.store.deleteStructureBlocksInBox(world.getUID(), fp.minX(), minY, fp.minZ(), fp.maxX(), maxY, fp.maxZ());
         this.store.deleteFootprint(fp.id());

         for (BuildJob job : new ArrayList<>(this.jobs.values())) {
            if (job.polityId() == polity.id()
               && job.blueprint().equals(fp.blueprint())
               && job.siteX() == fp.centerX()
               && job.siteZ() == fp.centerZ()) {
               this.jobs.remove(job.id());
               this.jobProgressAt.remove(job.id());
               this.clearSiteCrateState(job.id());
               this.store.deleteBuildJob(job.id());
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not remove structure footprint: " + exception.getMessage());
         return false;
      }

      this.footprints.removeIf(existing -> existing.id() == fp.id());
      this.rebuildFootprintIndex();
      return true;
   }

   private static final Set<String> WATER_BUILDING_BLUEPRINTS = Set.of(
      "well-fountain", "bathhouse", "farm-plot", "aqueduct", "dock-pier", "fisher-hut", "timber-bridge", "stone-bridge", "sky-bridge"
   );

   public int repairSettlementFlooding(Polity polity, World world) {
      if (polity == null || world == null || !world.getUID().equals(polity.worldId())) {
         return 0;
      }

      int reclaimed = 0;

      for (BuildFootprint fp : this.footprintsOf(polity.id())) {
         if (!fp.completed() || !fp.worldId().equals(world.getUID())) {
            continue;
         }

         String bp = fp.blueprint();
         if (bp.equals("border-post") || bp.equals("road-segment") || bp.equals("paved-road") || WATER_BUILDING_BLUEPRINTS.contains(bp)) {
            continue;
         }

         int floorY = fp.baseY();
         int minY = Math.max(world.getMinHeight() + 1, floorY - 6);
         int maxY = Math.min(world.getMaxHeight() - 1, floorY + 4);

         for (int x = fp.minX(); x <= fp.maxX(); x++) {
            for (int z = fp.minZ(); z <= fp.maxZ(); z++) {
               if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                  continue;
               }

               boolean hasWater = false;

               for (int y = minY; y <= maxY; y++) {
                  if (world.getBlockAt(x, y, z).getType() == Material.WATER) {
                     hasWater = true;
                     break;
                  }
               }

               if (!hasWater) {
                  continue;
               }

               for (int y = minY; y <= maxY; y++) {
                  Block b = world.getBlockAt(x, y, z);
                  if (b.getType() == Material.WATER) {
                     b.setType(y < floorY ? Material.DIRT : Material.AIR, false);
                     reclaimed++;
                  }
               }
            }
         }
      }

      return reclaimed;
   }

   public int hydrateDryFarms(Polity polity, World world) {
      if (polity == null || world == null || !world.getUID().equals(polity.worldId())) {
         return 0;
      }

      int hydrated = 0;
      Set<Long> visitedColumns = new java.util.HashSet<>();

      for (BuildFootprint fp : this.footprintsOf(polity.id())) {
         if (!fp.completed() || !fp.worldId().equals(world.getUID())) {
            continue;
         }

         String bp = fp.blueprint();
         if (bp.equals("border-post") || bp.equals("road-segment") || bp.equals("paved-road")) {
            continue;
         }

         int minY = Math.max(world.getMinHeight() + 1, fp.baseY() - 4);
         int maxY = Math.min(world.getMaxHeight() - 1, fp.baseY() + 4);

         for (int x = fp.minX() - 2; x <= fp.maxX() + 2; x++) {
            for (int z = fp.minZ() - 2; z <= fp.maxZ() + 2; z++) {
               long columnKey = (long)x << 32 ^ z & 4294967295L;
               if (!visitedColumns.add(columnKey) || !world.isChunkLoaded(x >> 4, z >> 4)) {
                  continue;
               }

               for (int y = minY; y <= maxY; y++) {
                  if (world.getBlockAt(x, y, z).getType() == Material.FARMLAND) {
                     boolean hasWater = false;

                     for (int dx = -4; dx <= 4 && !hasWater; dx++) {
                        for (int dz = -4; dz <= 4 && !hasWater; dz++) {
                           if (!world.isChunkLoaded(x + dx >> 4, z + dz >> 4)) {
                              continue;
                           }

                           for (int dy = -1; dy <= 1; dy++) {
                              if (world.getBlockAt(x + dx, y + dy, z + dz).getType() == Material.WATER) {
                                 hasWater = true;
                                 break;
                              }
                           }
                        }
                     }

                     if (!hasWater) {
                        BuildFootprint feeder = this.flowingAqueductAt(polity, world, x, z);
                        if (feeder == null) {
                           continue;
                        }

                        int tx = 0;
                        int tz = 0;
                        boolean found = false;

                        for (int[] dir : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                           int nx = x + dir[0];
                           int nz = z + dir[1];
                           if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                              continue;
                           }

                           Material side = world.getBlockAt(nx, y, nz).getType();
                           Material above = world.getBlockAt(nx, y + 1, nz).getType();
                           if ((side == Material.DIRT || side == Material.GRASS_BLOCK || side == Material.COARSE_DIRT) && above.isAir()) {
                              tx = nx;
                              tz = nz;
                              found = true;
                              break;
                           }
                        }

                        if (!found) {
                           continue;
                        }

                        world.getBlockAt(tx, y, tz).setType(Material.WATER, true);
                        hydrated++;
                        int level = Math.max(0, this.aqueductWater.getOrDefault(feeder.id(), 0) - 1);
                        this.aqueductWater.put(feeder.id(), level);
                        this.persistAqueduct(feeder.id());
                        if (level == 0 && this.aqueductDryLogged.add(feeder.id())) {
                           this.store.logEvent(polity.id(), "AQUEDUCT_DRY", "Aqueduct #" + feeder.id() + " ran dry");
                        }

                        break;
                     }
                  }
               }
            }
         }
      }

      return hydrated;
   }

   public boolean aqueductSupplies(Polity polity, World world, int x, int z) {
      return this.flowingAqueductAt(polity, world, x, z) != null;
   }

   private BuildFootprint flowingAqueductAt(Polity polity, World world, int x, int z) {
      int radius = Math.max(4, this.plugin.getConfig().getInt("building.aqueduct-radius", 18));
      long now = System.currentTimeMillis();

      for (BuildFootprint fp : this.footprintsOf(polity.id())) {
         if (fp.completed() && "aqueduct".equals(fp.blueprint()) && fp.worldId().equals(world.getUID())
            && x >= fp.minX() - radius && x <= fp.maxX() + radius && z >= fp.minZ() - radius && z <= fp.maxZ() + radius
            && this.aqueductWaterLevel(fp, world, now) > 0) {
            return fp;
         }
      }

      return null;
   }

   private int aqueductWaterLevel(BuildFootprint fp, World world, long now) {
      int capacity = this.aqueductCapacity(fp);
      int level = this.aqueductWater.computeIfAbsent(fp.id(), id -> capacity);
      long last = this.aqueductLastRefillAt.getOrDefault(fp.id(), 0L);
      if (now - last >= 60000L) {
         this.aqueductLastRefillAt.put(fp.id(), now);
         if (level < capacity && this.hasExternalWaterSource(fp, world)) {
            int next = Math.min(capacity, level + Math.max(2, capacity / 6));
            this.aqueductWater.put(fp.id(), next);
            this.persistAqueduct(fp.id());
            if (next > 0 && this.aqueductDryLogged.remove(fp.id())) {
               this.store.logEvent(fp.polityId(), "AQUEDUCT_FLOWING", "Aqueduct #" + fp.id() + " is being fed by a water source");
            }

            level = next;
         }
      }

      return level;
   }

   private void loadAqueductState() {
      try {
         for (Map.Entry<String, String> entry : this.store.loadRuntimeState("aqueduct").entrySet()) {
            String[] parts = entry.getValue().split(",");
            if (parts.length != 2) {
               continue;
            }

            try {
               long fpId = Long.parseLong(entry.getKey().trim());
               this.aqueductWater.put(fpId, Math.max(0, Integer.parseInt(parts[0].trim())));
               this.aqueductLastRefillAt.put(fpId, Long.parseLong(parts[1].trim()));
            } catch (NumberFormatException ignored) {
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not load aqueduct water budgets: " + exception.getMessage());
      }
   }

   private void persistAqueduct(long fpId) {
      this.store.saveRuntimeState("aqueduct", Map.of(Long.toString(fpId), this.aqueductWater.getOrDefault(fpId, 0) + "," + this.aqueductLastRefillAt.getOrDefault(fpId, 0L)));
   }

   private static final String CLEAR_TASK_STATE_NAMESPACE = "land_clearing";

   private void loadClearTasks() {
      try {
         for (Map.Entry<String, String> entry : this.store.loadRuntimeState(CLEAR_TASK_STATE_NAMESPACE).entrySet()) {
            String[] parts = entry.getValue().split(",");
            if (parts.length < 11) {
               continue;
            }

            try {
               long polityId = Long.parseLong(entry.getKey().trim());
               this.activeClearTasks.put(
                  polityId,
                  new ConstructionService.ClearPlotTask(
                     polityId,
                     UUID.fromString(parts[0].trim()),
                     parts[1].trim(),
                     BlockFace.valueOf(parts[2].trim()),
                     Integer.parseInt(parts[3].trim()),
                     Integer.parseInt(parts[4].trim()),
                     Integer.parseInt(parts[5].trim()),
                     Integer.parseInt(parts[6].trim()),
                     Integer.parseInt(parts[7].trim()),
                     Integer.parseInt(parts[8].trim()),
                     Integer.parseInt(parts[9].trim()),
                     Long.parseLong(parts[10].trim())
                  )
               );
               this.clearTaskProgressAt.put(polityId, System.currentTimeMillis());
            } catch (IllegalArgumentException ignored) {
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not load land clearing tasks: " + exception.getMessage());
      }
   }

   private void persistClearTasks() {
      Map<String, String> entries = new java.util.LinkedHashMap<>();

      for (Map.Entry<Long, ConstructionService.ClearPlotTask> entry : this.activeClearTasks.entrySet()) {
         ConstructionService.ClearPlotTask task = entry.getValue();
         entries.put(
            Long.toString(entry.getKey()),
            task.worldId()
               + ","
               + task.blueprint()
               + ","
               + task.facing().name()
               + ","
               + task.centerX()
               + ","
               + task.targetY()
               + ","
               + task.centerZ()
               + ","
               + task.minX()
               + ","
               + task.minZ()
               + ","
               + task.maxX()
               + ","
               + task.maxZ()
               + ","
               + task.createdAt()
         );
      }

      if (!entries.isEmpty()) {
         this.store.saveRuntimeState(CLEAR_TASK_STATE_NAMESPACE, entries);
      }

      try {
         List<String> stale = new ArrayList<>();
         for (String key : this.store.loadRuntimeState(CLEAR_TASK_STATE_NAMESPACE).keySet()) {
            if (!entries.containsKey(key)) {
               stale.add(key);
            }
         }

         this.store.deleteRuntimeState(CLEAR_TASK_STATE_NAMESPACE, stale);
      } catch (SQLException exception) {
      }
   }

   public void flushRuntimeState() {
      Map<String, String> entries = new java.util.LinkedHashMap<>();

      for (Map.Entry<Long, Integer> entry : this.aqueductWater.entrySet()) {
         entries.put(Long.toString(entry.getKey()), entry.getValue() + "," + this.aqueductLastRefillAt.getOrDefault(entry.getKey(), 0L));
      }

      if (!entries.isEmpty()) {
         this.store.saveRuntimeState("aqueduct", entries);
      }

      this.persistClearTasks();
   }

   private int aqueductCapacity(BuildFootprint fp) {
      int span = Math.max(fp.maxX() - fp.minX(), fp.maxZ() - fp.minZ());
      int factor = Math.max(1, this.plugin.getConfig().getInt("building.aqueduct-water-capacity-factor", 2));
      return Math.max(8, span * factor);
   }

   private boolean hasExternalWaterSource(BuildFootprint fp, World world) {
      int pad = 6;
      int minY = Math.max(world.getMinHeight() + 1, fp.baseY() - 6);
      int maxY = Math.min(world.getMaxHeight() - 1, fp.baseY() + 10);

      for (int x = fp.minX() - pad; x <= fp.maxX() + pad; x++) {
         for (int z = fp.minZ() - pad; z <= fp.maxZ() + pad; z++) {
            if ((x < fp.minX() || x > fp.maxX() || z < fp.minZ() || z > fp.maxZ()) && world.isChunkLoaded(x >> 4, z >> 4)) {
               for (int y = minY; y <= maxY; y++) {
                  if (world.getBlockAt(x, y, z).getType() == Material.WATER) {
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   public Optional<BuildFootprint> findFootprint(long polityId, String blueprint) {
      for (BuildFootprint fp : this.footprintsOf(polityId)) {
         if (fp.completed() && fp.blueprint().equals(blueprint)) {
            return Optional.of(fp);
         }
      }

      return Optional.empty();
   }

   public int buildingTier(long polityId, String blueprint) {
      int best = 0;

      for (BuildFootprint fp : this.footprintsOf(polityId)) {
         if (fp.completed() && fp.blueprint().equals(blueprint)) {
            best = Math.max(best, fp.tier());
         }
      }

      return best;
   }

   public int countCompleted(long polityId, String blueprint) {
      int count = 0;

      for (BuildFootprint fp : this.footprintsOf(polityId)) {
         if (fp.completed() && fp.blueprint().equals(blueprint)) {
            count++;
         }
      }

      return count;
   }

   public void noteBadWorkTarget(long jobId, Location loc, long expiresAt) {
      if (loc == null) {
         return;
      }

      this.jobBadWorkTargets.computeIfAbsent(jobId, id -> new ConcurrentHashMap<>())
         .put(loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ(), expiresAt);
   }

   private boolean isBadWorkTarget(long jobId, int x, int y, int z) {
      Map<String, Long> bad = this.jobBadWorkTargets.get(jobId);
      if (bad == null || bad.isEmpty()) {
         return false;
      }

      String key = x + ":" + y + ":" + z;
      Long until = bad.get(key);
      if (until == null) {
         return false;
      }

      if (until <= System.currentTimeMillis()) {
         bad.remove(key);
         return false;
      }

      return true;
   }

   public int siteCrates(long jobId) {
      return this.siteCrates.getOrDefault(jobId, 0);
   }

   public boolean addSiteCrate(long jobId, int amount) {
      if (amount <= 0 || !this.jobs.containsKey(jobId)) {
         return false;
      }

      int current = this.siteCrates.getOrDefault(jobId, 0);
      if (current >= 4) {
         return false;
      }

      this.siteCrates.put(jobId, Math.min(4, current + amount));
      this.nextSiteFetchAt.remove(jobId);
      this.siteWaitSince.remove(jobId);
      return true;
   }

   public long jobNeedingCrate(long polityId, UUID worldId) {
      long bestId = -1L;
      long bestCreated = Long.MAX_VALUE;

      for (BuildJob job : this.jobs.values()) {
         if (job.polityId() == polityId
            && job.worldId().equals(worldId)
            && !job.blueprint().equals("repair")
            && this.siteCrates.getOrDefault(job.id(), 0) <= 0
            && job.createdAt() < bestCreated) {
            bestId = job.id();
            bestCreated = job.createdAt();
         }
      }

      return bestId;
   }

   public Location siteCrateDropSpot(long jobId, World world) {
      BuildJob job = this.jobs.get(jobId);
      if (job == null || world == null || !world.getUID().equals(job.worldId()) || !world.isChunkLoaded(job.siteX() >> 4, job.siteZ() >> 4)) {
         return null;
      }

      Location sign = this.siteSigns.get(jobId);
      if (sign != null && sign.getWorld() != null && sign.getWorld().equals(world)) {
         return sign.clone();
      }

      return new Location(world, job.siteX() + 0.5, job.siteY(), job.siteZ() + 0.5);
   }

   private boolean ensureSiteMaterials(Polity polity, BuildJob job) {
      if (this.siteCrates.getOrDefault(job.id(), 0) > 0) {
         return true;
      }

      long now = System.currentTimeMillis();
      long nextAt = this.nextSiteFetchAt.getOrDefault(job.id(), 0L);
      if (nextAt == 0L) {
         this.nextSiteFetchAt.put(job.id(), now + 5000L);
         this.siteWaitSince.put(job.id(), now);
         return false;
      }

      if (now >= nextAt) {
         String crateResource = this.siteCrateResource(job);
         if (crateResource != null && this.storage.withdraw(polity, crateResource, 2)) {
            this.siteCrates.put(job.id(), 1);
            this.nextSiteFetchAt.remove(job.id());
            this.siteWaitSince.remove(job.id());
            return true;
         }

         this.nextSiteFetchAt.put(job.id(), now + 5000L);
      }

      return false;
   }

   private String siteCrateResource(BuildJob job) {
      return crateResource(job.blueprint());
   }

   static String crateResource(String blueprint) {
      if (!BlueprintPlanner.supported(blueprint)) {
         return null;
      }

      Map<String, Integer> cost = BlueprintPlanner.cost(blueprint);
      int wood = cost.getOrDefault("wood", 0);
      int stone = cost.getOrDefault("stone", 0);
      if (wood <= 0 && stone <= 0) {
         return null;
      }

      return stone >= wood ? "stone" : "wood";
   }

   private void consumeSiteCrateBlocks(long jobId, int placed) {
      if (placed <= 0) {
         return;
      }

      int used = this.siteCrateBlocks.merge(jobId, placed, Integer::sum);
      while (used >= 64) {
         used -= 64;
         int left = this.siteCrates.getOrDefault(jobId, 0);
         if (left > 0) {
            this.siteCrates.put(jobId, left - 1);
         }
      }

      this.siteCrateBlocks.put(jobId, used);
   }

   private void clearSiteCrateState(long jobId) {
      this.siteCrates.remove(jobId);
      this.siteCrateBlocks.remove(jobId);
      this.nextSiteFetchAt.remove(jobId);
      this.siteWaitSince.remove(jobId);
   }

   private boolean hasActiveBadWorkTarget(long jobId, long now) {
      Map<String, Long> bad = this.jobBadWorkTargets.get(jobId);
      if (bad == null || bad.isEmpty()) {
         return false;
      }

      bad.entrySet().removeIf(e -> e.getValue() <= now);
      return !bad.isEmpty();
   }

   public List<BuildJob> activeJobsFor(long polityId) {
      List<BuildJob> list = new ArrayList<>();
      long now = System.currentTimeMillis();

      for (BuildJob job : this.jobs.values()) {
         if (job.polityId() == polityId) {
            if (job.blueprint().equals("repair") && this.hasActiveBadWorkTarget(job.id(), now)) {
               continue;
            }

            list.add(job);
         }
      }

      return list;
   }

   public int pendingBedCount(long polityId) {
      int count = 0;

      for (BuildJob job : this.jobs.values()) {
         if (job.polityId() == polityId && isHomeBlueprint(job.blueprint()) && job.plan() != null) {
            int from = Math.max(0, Math.min(job.nextBlock(), job.plan().size()));
            count += VanillaVillageScanner.countBedHeadsInPlan(job.plan().subList(from, job.plan().size()));
         }
      }

      return count;
   }

   public static final Map<String, Integer> HOME_BEDS = Map.of(
      "cottage", 2, "house", 4, "longhouse", 6, "townhouse", 3, "manor", 4
   );

   public static boolean isHomeBlueprint(String bp) {
      return bp != null && HOME_BEDS.containsKey(bp);
   }

   public static boolean isResidentialBlueprint(String bp) {
      if (bp == null) {
         return false;
      }

      return switch (bp) {
         case "cottage", "house", "longhouse", "townhouse", "manor", "tavern-inn" -> true;
         default -> false;
      };
   }

   public static Comparator<BuildJob> jobPriorityOrder() {
      return Comparator.<BuildJob, Boolean>comparing(j -> !j.blueprint().equals("repair"))
         .thenComparing(j -> !isResidentialBlueprint(j.blueprint()))
         .thenComparingLong(BuildJob::createdAt)
         .thenComparingLong(BuildJob::id);
   }

   public static boolean housingShortfall(int residents, int settledBeds, int pendingBeds) {
      return ExpansionService.housingGateOpen(residents, settledBeds, pendingBeds);
   }

   public static boolean shouldStartClearedBlueprint(String blueprint, int residents, int settledBeds, int pendingBeds) {
      return isHomeBlueprint(blueprint) || !housingShortfall(residents, settledBeds, pendingBeds);
   }

   public int settledBedCount(long polityId) {
      // Two measures of the same homes (scanned bed blocks include completed plugin homes): take the larger, never the sum.
      int scannedBeds = this.vanilla != null ? this.vanilla.totalHomesCount(polityId) : 0;
      int completedBeds = 0;

      for (Entry<String, Integer> entry : HOME_BEDS.entrySet()) {
         completedBeds += this.countCompletedBlueprint(polityId, entry.getKey()) * entry.getValue();
      }

      return Math.max(scannedBeds, completedBeds);
   }

   private int countCompletedBlueprint(long polityId, String blueprint) {
      int count = 0;

      for (BuildFootprint fp : this.footprintsOf(polityId)) {
         if (fp.completed() && fp.blueprint().equals(blueprint)) {
            count++;
         }
      }

      return count;
   }

   private int residentCount(World world, Polity polity) {
      int residents = 0;

      for (Villager villager : world.getEntitiesByClass(Villager.class)) {
         if (!villager.isDead() && this.roles.polityOf(villager).orElse(-1L) == polity.id()) {
            residents++;
         }
      }

      return residents;
   }

   private Location repairStandTarget(World world, BuildJob job, BlockTask task, Location from) {
      Location best = null;
      double bestScore = Double.MAX_VALUE;

      for (int dy = 0; dy >= -4; dy--) {
         int y = task.y() + dy;
         if (y <= world.getMinHeight() || y >= world.getMaxHeight()) {
            continue;
         }

         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
               int horizontalSq = dx * dx + dz * dz;
               if (horizontalSq == 0 || horizontalSq > 9) {
                  continue;
               }

               int x = task.x() + dx;
               int z = task.z() + dz;
               if (!world.isChunkLoaded(x >> 4, z >> 4) || this.isBadWorkTarget(job.id(), x, y, z)) {
                  continue;
               }

               if (!VillagerBehaviorService.isSafeStandSpot(world, x, y, z)) {
                  continue;
               }

               double taskDistance = horizontalSq + dy * dy * 2;
               double travelDistance = from != null && world.equals(from.getWorld())
                  ? Math.pow(x + 0.5 - from.getX(), 2.0) + Math.pow(y - from.getY(), 2.0) + Math.pow(z + 0.5 - from.getZ(), 2.0)
                  : 0.0;
               double score = taskDistance * 1000.0 + travelDistance;
               if (score < bestScore) {
                  bestScore = score;
                  best = new Location(world, x + 0.5, y, z + 0.5);
               }
            }
         }
      }

      return best;
   }

   public Location builderWorkTarget(World world, BuildJob job, Location from) {
      if (job.plan().isEmpty()) {
         return new Location(world, job.siteX() + 0.5, naturalGroundY(world, job.siteX(), job.siteZ()), job.siteZ() + 0.5);
      }

      BlockTask task = job.plan().get(Math.min(job.nextBlock(), job.plan().size() - 1));
      if ("repair".equals(job.blueprint())) {
         Location repairStand = this.repairStandTarget(world, job, task, from);
         if (repairStand != null) {
            return repairStand;
         }

         Location repairSite = new Location(world, job.siteX() + 0.5, task.y(), job.siteZ() + 0.5);
         return from != null && world.equals(from.getWorld()) ? from.clone() : repairSite;
      }

      BlockFace facing = job.facing() != null && !job.facing().isBlank() ? BlockFace.valueOf(job.facing()) : BlockFace.SOUTH;
      int[] half = BlueprintPlanner.footprintHalfExtents(job.blueprint(), facing);
      int[] bounds = null;

      for (BuildFootprint fp : this.footprintsOf(job.polityId())) {
         if (fp.blueprint().equals(job.blueprint())
            && fp.worldId().equals(job.worldId())
            && fp.minX() <= job.siteX()
            && fp.maxX() >= job.siteX()
            && fp.minZ() <= job.siteZ()
            && fp.maxZ() >= job.siteZ()) {
            bounds = new int[]{fp.minX(), fp.minZ(), fp.maxX(), fp.maxZ()};
            break;
         }
      }

      if (bounds == null) {
         bounds = BlueprintPlanner.isAdaptiveBlueprint(job.blueprint())
            ? BlueprintPlanner.computePlanBounds(job.plan(), job.siteX(), job.siteZ(), half)
            : new int[]{job.siteX() - half[0], job.siteZ() - half[1], job.siteX() + half[0], job.siteZ() + half[1]};
      }

      int minX = bounds[0];
      int minZ = bounds[1];
      int maxX = bounds[2];
      int maxZ = bounds[3];
      boolean adaptive = BlueprintPlanner.isAdaptiveBlueprint(job.blueprint());
      int[][] candidates = adaptive
         ? new int[][]{
            {task.x() + 2, task.z()},
            {task.x() - 2, task.z()},
            {task.x(), task.z() + 2},
            {task.x(), task.z() - 2},
            {maxX + 2, clamp(task.z(), minZ, maxZ)},
            {minX - 2, clamp(task.z(), minZ, maxZ)},
            {clamp(task.x(), minX, maxX), maxZ + 2},
            {clamp(task.x(), minX, maxX), minZ - 2}
         }
         : new int[][]{
            {maxX + 2, clamp(task.z(), minZ, maxZ)},
            {minX - 2, clamp(task.z(), minZ, maxZ)},
            {clamp(task.x(), minX, maxX), maxZ + 2},
            {clamp(task.x(), minX, maxX), minZ - 2}
         };
      Location best = null;
      double bestScore = Double.MAX_VALUE;

      for (int[] candidate : candidates) {
         int x = candidate[0];
         int z = candidate[1];
         if (world.isChunkLoaded(x >> 4, z >> 4) && (!adaptive || x < minX || x > maxX || z < minZ || z > maxZ)) {
            double taskDistance = Math.pow(x - task.x(), 2.0) + Math.pow(z - task.z(), 2.0);
            double travelDistance = from != null && from.getWorld() != null && from.getWorld().equals(world)
               ? Math.pow(x - from.getX(), 2.0) + Math.pow(z - from.getZ(), 2.0)
               : 0.0;
            double score = taskDistance * 1000.0 + travelDistance;
            if (!(score >= bestScore)) {
               int y = naturalGroundY(world, x, z);
               if (!isBadWorkTarget(job.id(), x, y, z) && VillagerBehaviorService.isSafeStandSpot(world, x, y, z)) {
                  bestScore = score;
                  best = new Location(world, x + 0.5, y, z + 0.5);
               }
            }
         }
      }

      if (best != null) {
         return best;
      }

      int searchOriginX = adaptive ? task.x() : job.siteX();
      int searchOriginZ = adaptive ? task.z() : job.siteZ();

      for (int radius = 1; radius <= 8; radius++) {
         for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
               if (Math.abs(dx) == radius || Math.abs(dz) == radius) {
                  int x = searchOriginX + dx;
                  int z = searchOriginZ + dz;
                  if ((x < minX - 1 || x > maxX + 1 || z < minZ - 1 || z > maxZ + 1) && world.isChunkLoaded(x >> 4, z >> 4)) {
                     int y = naturalGroundY(world, x, z);
                     if (!isBadWorkTarget(job.id(), x, y, z) && VillagerBehaviorService.isSafeStandSpot(world, x, y, z)) {
                        double taskDistance = Math.pow(x - task.x(), 2.0) + Math.pow(z - task.z(), 2.0);
                        double travelDistance = from != null && world.equals(from.getWorld())
                           ? Math.pow(x - from.getX(), 2.0) + Math.pow(z - from.getZ(), 2.0)
                           : 0.0;
                        double score = taskDistance * 1000.0 + travelDistance;
                        if (!(score >= bestScore)) {
                           bestScore = score;
                           best = new Location(world, x + 0.5, y, z + 0.5);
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

      int siteY = naturalGroundY(world, job.siteX(), job.siteZ());
      Location siteGround = new Location(world, job.siteX() + 0.5, siteY, job.siteZ() + 0.5);
      return siteGround;
   }

   public boolean hasBlueprint(long polityId, String blueprint) {
      for (BuildFootprint fp : this.footprintsOf(polityId)) {
         if (fp.blueprint().equals(blueprint)) {
            return true;
         }
      }

      for (BuildJob job : this.jobs.values()) {
         if (job.polityId() == polityId && job.blueprint().equals(blueprint)) {
            return true;
         }
      }

      return false;
   }

   public boolean overlapsFootprint(UUID worldId, int minX, int minZ, int maxX, int maxZ, int padding) {
      for (BuildFootprint fp : this.footprintsInWorld(worldId)) {
         boolean isRoad = fp.blueprint().equals("road-segment") || fp.blueprint().equals("paved-road");
         int effPad = isRoad ? 0 : padding;
         if (fp.overlaps(minX, minZ, maxX, maxZ, effPad)) {
            return true;
         }
      }

      return false;
   }

   public static int naturalGroundY(World world, int x, int z) {
      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
         return 64;
      }

      int topY = world.getHighestBlockYAt(x, z);
      int minY = world.getMinHeight() + 1;

      for (int y = topY; y > minY; y--) {
         if (isNaturalTerrain(world.getBlockAt(x, y, z).getType())) {
            return y + 1;
         }
      }

      return minY + 1;
   }

   public static int naturalGroundY(ChunkSnapshot snap, int lx, int lz, int minHeight, int maxHeight) {
      int minY = minHeight + 1;
      int topY = Math.max(minY, Math.min(maxHeight - 1, snap.getHighestBlockYAt(lx, lz)));

      for (int y = topY; y > minY; y--) {
         if (isNaturalTerrain(snap.getBlockType(lx, y, lz))) {
            return y + 1;
         }
      }

      return minY + 1;
   }

   private static ChunkSnapshot snapshotAt(World world, Map<Long, ChunkSnapshot> cache, int x, int z) {
      int cx = x >> 4;
      int cz = z >> 4;
      if (!world.isChunkLoaded(cx, cz)) {
         return null;
      }

      long ck = (long)cx << 32 | cz & 4294967295L;
      ChunkSnapshot snap = cache.get(ck);
      if (snap == null) {
         snap = world.getChunkAt(cx, cz).getChunkSnapshot(true, false, false);
         cache.put(ck, snap);
      }

      return snap;
   }

   private static int clamp(int value, int min, int max) {
      return Math.max(min, Math.min(max, value));
   }

   public static boolean isNaturalTerrain(Material m) {
      return switch (m) {
         case GRASS_BLOCK, DIRT, COARSE_DIRT, PODZOL, ROOTED_DIRT, MYCELIUM, SAND, RED_SAND, GRAVEL, STONE, ANDESITE, DIORITE, GRANITE, DEEPSLATE, TUFF, CLAY, TERRACOTTA, SNOW_BLOCK, MUD, PACKED_MUD, SANDSTONE, RED_SANDSTONE -> true;
         default -> false;
      };
   }

   private boolean isFloodProneSite(
      World world, Map<Long, ChunkSnapshot> cache, int minX, int maxX, int minZ, int maxZ, int floorY, int pad, int minH, int maxH
   ) {
      for (int sx = minX - pad; sx <= maxX + pad; sx++) {
         int lx = sx & 15;

         for (int sz = minZ - pad; sz <= maxZ + pad; sz++) {
            ChunkSnapshot snap = snapshotAt(world, cache, sx, sz);
            if (snap == null) {
               return true;
            }

            int lz = sz & 15;
            int topY = Math.max(minH + 1, Math.min(maxH - 1, snap.getHighestBlockYAt(lx, lz)));
            Material top = snap.getBlockType(lx, topY, lz);
            if (top == Material.LAVA || top == Material.POWDER_SNOW) {
               return true;
            }

            if (top == Material.WATER && topY >= floorY - 1) {
               return true;
            }
         }
      }

      return false;
   }

   public boolean isSiteClear(World world, String blueprint, int centerX, int centerZ, boolean eastWest) {
      return this.isSiteClear(world, blueprint, centerX, centerZ, eastWest ? BlockFace.EAST : BlockFace.SOUTH);
   }

   public boolean isSiteClear(World world, String blueprint, int centerX, int centerZ, BlockFace facing) {
      List<BuildFootprint> worldFootprints = this.footprintsInWorld(world.getUID());
      int minH = world.getMinHeight();
      int maxH = world.getMaxHeight();
      if (blueprint.equals("road-segment") || blueprint.equals("paved-road")) {
         int[] half = BlueprintPlanner.footprintHalfExtents(blueprint, facing);
         int minX = centerX - half[0];
         int maxX = centerX + half[0];
         int minZ = centerZ - half[1];
         int maxZ = centerZ + half[1];

         for (BuildFootprint fp : worldFootprints) {
            if (!fp.blueprint().equals("road-segment")
               && !fp.blueprint().equals("paved-road")
               && !fp.blueprint().equals("town-entrance")
               && fp.overlaps(minX, minZ, maxX, maxZ, 0)) {
               return false;
            }
         }

         boolean anyRoadAnchor = false;
         boolean touchesRoadAnchor = false;

         for (BuildFootprint fp : worldFootprints) {
            String rbp = fp.blueprint();
            if (rbp.equals("road-segment")
               || rbp.equals("paved-road")
               || rbp.equals("town-entrance")
               || rbp.equals("gatehouse")
               || rbp.equals("town-gate-keep")
               || rbp.equals("timber-bridge")
               || rbp.equals("stone-bridge")
               || rbp.equals("sky-bridge")
               || rbp.equals("mountain-stair")
               || rbp.equals("aqueduct")) {
               anyRoadAnchor = true;
               if (fp.overlaps(minX - 2, minZ - 2, maxX + 2, maxZ + 2, 0)) {
                  touchesRoadAnchor = true;
               }
            }
         }

         if (anyRoadAnchor && !touchesRoadAnchor) {
            return false;
         }

         if (this.vanilla != null && this.vanilla.overlapsHomeOrDoorway(world.getUID(), minX, minZ, maxX, maxZ, 0)) {
            return false;
         }

         Map<Long, ChunkSnapshot> cache = new HashMap<>();
         ChunkSnapshot centerSnap = snapshotAt(world, cache, centerX, centerZ);
         if (centerSnap == null) {
            return false;
         }

         int gy = naturalGroundY(centerSnap, centerX & 15, centerZ & 15, minH, maxH);
         Material top = centerSnap.getBlockType(centerX & 15, gy, centerZ & 15);
         if (top != Material.WATER && top != Material.LAVA && top != Material.POWDER_SNOW && top != Material.ICE && top != Material.FROSTED_ICE) {
            if (this.vanilla != null && this.vanilla.hasVanillaStructureBlocksSnapshot(world, cache, minX, minZ, maxX, maxZ, 0)) {
               return false;
            }

            for (int dx = -1; dx <= 1; dx++) {
               for (int dz = -1; dz <= 1; dz++) {
                  if (dx != 0 || dz != 0) {
                     int nx = centerX + dx;
                     int nz = centerZ + dz;
                     boolean neighborRoad = false;

                     for (BuildFootprint fp : worldFootprints) {
                        if ((fp.blueprint().equals("road-segment") || fp.blueprint().equals("paved-road") || fp.blueprint().equals("town-entrance"))
                           && Math.abs(fp.centerX() - nx) <= 2
                           && Math.abs(fp.centerZ() - nz) <= 2) {
                           neighborRoad = true;
                           break;
                        }
                     }

                     if (neighborRoad) {
                        ChunkSnapshot nSnap = snapshotAt(world, cache, nx, nz);
                        if (nSnap != null) {
                           int ny = naturalGroundY(nSnap, nx & 15, nz & 15, minH, maxH);
                           if (Math.abs(ny - gy) > 2) {
                              return false;
                           }
                        }
                     }
                  }
               }
            }

            if (this.isFloodProneSite(world, cache, minX, maxX, minZ, maxZ, gy, 1, minH, maxH)) {
               return false;
            }

            return true;
         } else {
            return false;
         }
      } else if (blueprint.equals("palisade") || blueprint.equals("stone-wall")) {
         int[] half = BlueprintPlanner.footprintHalfExtents(blueprint, facing);
         int minX = centerX - half[0];
         int maxX = centerX + half[0];
         int minZ = centerZ - half[1];
         int maxZ = centerZ + half[1];
         if (world.isChunkLoaded(minX >> 4, minZ >> 4) && world.isChunkLoaded(maxX >> 4, maxZ >> 4)) {
            for (BuildFootprint fp : worldFootprints) {
               String bp = fp.blueprint();
               if (!bp.equals("road-segment")
                  && !bp.equals("paved-road")
                  && !bp.equals("palisade")
                  && !bp.equals("stone-wall")
                  && !bp.equals("gatehouse")
                  && !bp.equals("town-entrance")
                  && !bp.equals("town-gate-keep")
                  && !bp.equals("watchtower")
                  && !bp.equals("border-post")) {
                  if (fp.overlaps(minX, minZ, maxX, maxZ, 0)) {
                     return false;
                  }
               } else if ((bp.equals("palisade") || bp.equals("stone-wall")) && Math.abs(fp.centerX() - centerX) <= 2 && Math.abs(fp.centerZ() - centerZ) <= 2) {
                  return false;
               }
            }

            if (this.vanilla != null && this.vanilla.overlapsHomeOrDoorway(world.getUID(), minX, minZ, maxX, maxZ, 0)) {
               return false;
            }

            int gy = naturalGroundY(world, centerX, centerZ);
            Material top = world.getBlockAt(centerX, gy, centerZ).getType();
            return top != Material.LAVA && top != Material.POWDER_SNOW;
         } else {
            return false;
         }
      } else if (blueprint.equals("border-post")) {
         if (!world.isChunkLoaded(centerX >> 4, centerZ >> 4)) {
            return false;
         }

         if (this.overlapsFootprint(world.getUID(), centerX - 1, centerZ - 1, centerX + 1, centerZ + 1, 2)) {
            return false;
         }

         for (BuildFootprint fp : worldFootprints) {
            if (fp.blueprint().equals("border-post")) {
               int dx = fp.centerX() - centerX;
               int dz = fp.centerZ() - centerZ;
               if (dx * dx + dz * dz < 576) {
                  return false;
               }
            }
         }

         if (this.vanilla != null && this.vanilla.overlapsHomeOrDoorway(world.getUID(), centerX - 1, centerZ - 1, centerX + 1, centerZ + 1, 2)) {
            return false;
         } else {
            Map<Long, ChunkSnapshot> cache = new HashMap<>();
            ChunkSnapshot snap = snapshotAt(world, cache, centerX, centerZ);
            if (snap == null) {
               return false;
            } else {
               int topY = Math.max(minH + 1, Math.min(maxH - 1, snap.getHighestBlockYAt(centerX & 15, centerZ & 15)));
               Material top = snap.getBlockType(centerX & 15, topY, centerZ & 15);
               if (top != Material.WATER && top != Material.LAVA && top != Material.POWDER_SNOW) {
                  int gy = naturalGroundY(snap, centerX & 15, centerZ & 15, minH, maxH);
                  return topY - gy <= 2 && snap.getBlockType(centerX & 15, gy - 1, centerZ & 15).isSolid()
                     ? this.vanilla == null
                        || !this.vanilla.hasVanillaStructureBlocksSnapshot(world, cache, centerX - 1, centerZ - 1, centerX + 1, centerZ + 1, 1)
                     : false;
               } else {
                  return false;
               }
            }
         }
      } else if (blueprint.equals("street-lamp")) {
         if (this.overlapsFootprint(world.getUID(), centerX, centerZ, centerX, centerZ, 1)) {
            return false;
         }

         for (BuildFootprint fp : worldFootprints) {
            if (fp.blueprint().equals("street-lamp") && Math.abs(fp.centerX() - centerX) < 12 && Math.abs(fp.centerZ() - centerZ) < 12) {
               return false;
            }
         }

         if (this.vanilla != null && this.vanilla.overlapsHomeOrDoorway(world.getUID(), centerX, centerZ, centerX, centerZ, 1)) {
            return false;
         }

         int armX = centerX + facing.getModX();
         int armZ = centerZ + facing.getModZ();
         Map<Long, ChunkSnapshot> cache = new HashMap<>();
         ChunkSnapshot snap = snapshotAt(world, cache, centerX, centerZ);
         ChunkSnapshot armSnap = snapshotAt(world, cache, armX, armZ);
         if (snap != null && armSnap != null) {
            int topY = Math.max(minH + 1, Math.min(maxH - 1, snap.getHighestBlockYAt(centerX & 15, centerZ & 15)));
            Material top = snap.getBlockType(centerX & 15, topY, centerZ & 15);
            if (top == Material.WATER || top == Material.LAVA || top == Material.POWDER_SNOW) {
               return false;
            }

            if (!Tag.LOGS.isTagged(top) && !Tag.LEAVES.isTagged(top)) {
               int gy = naturalGroundY(snap, centerX & 15, centerZ & 15, minH, maxH);
               if (topY - gy > 2 || !snap.getBlockType(centerX & 15, gy - 1, centerZ & 15).isSolid()) {
                  return false;
               } else {
                  return !armSnap.getBlockType(armX & 15, gy + 2, armZ & 15).isSolid() && !armSnap.getBlockType(armX & 15, gy + 3, armZ & 15).isSolid()
                     ? this.vanilla == null || !this.vanilla.hasVanillaStructureBlocksSnapshot(world, cache, centerX, centerZ, centerX, centerZ, 0)
                     : false;
               }
            } else {
               return false;
            }
         } else {
            return false;
         }
      } else if (blueprint.equals("farm-plot")) {
         int[] half = BlueprintPlanner.footprintHalfExtents(blueprint, facing);
         int minX = centerX - half[0];
         int maxX = centerX + half[0];
         int minZ = centerZ - half[1];
         int maxZ = centerZ + half[1];
         if (this.overlapsFootprint(world.getUID(), minX, minZ, maxX, maxZ, 3)) {
            return false;
         }

         if (this.vanilla != null && this.vanilla.overlapsHomeOrDoorway(world.getUID(), minX, minZ, maxX, maxZ, 3)) {
            return false;
         }

         Map<Long, ChunkSnapshot> cache = new HashMap<>();
         int minG = Integer.MAX_VALUE;
         int maxG = Integer.MIN_VALUE;

         for (int sx = minX - 1; sx <= maxX + 1; sx++) {
            int lx = sx & 15;

            for (int sz = minZ - 1; sz <= maxZ + 1; sz++) {
               ChunkSnapshot snap = snapshotAt(world, cache, sx, sz);
               if (snap == null) {
                  return false;
               }

               int lz = sz & 15;
               int topY = Math.max(minH + 1, Math.min(maxH - 1, snap.getHighestBlockYAt(lx, lz)));
               Material top = snap.getBlockType(lx, topY, lz);
               if (top == Material.WATER || top == Material.LAVA || top == Material.POWDER_SNOW) {
                  return false;
               }

               int gy = naturalGroundY(snap, lx, lz, minH, maxH);
               if (!snap.getBlockType(lx, gy - 1, lz).isSolid()) {
                  return false;
               }

               int yStart = Math.max(minH, gy - 1);
               int yEnd = Math.min(maxH - 1, gy + 12);

               for (int cy = yStart; cy <= yEnd; cy++) {
                  Material cm = snap.getBlockType(lx, cy, lz);
                  if (Tag.LOGS.isTagged(cm)) {
                     return false;
                  }
               }

               if (sx >= minX && sx <= maxX && sz >= minZ && sz <= maxZ) {
                  minG = Math.min(minG, gy);
                  maxG = Math.max(maxG, gy);
                  if (maxG - minG > 2) {
                     return false;
                  }
               }
            }
         }

         if (this.isFloodProneSite(world, cache, minX, maxX, minZ, maxZ, minG, 2, minH, maxH)) {
            return false;
         }

         return this.vanilla == null || !this.vanilla.hasVanillaStructureBlocksSnapshot(world, cache, minX, minZ, maxX, maxZ, 2);
      } else {
         boolean shorelineStructure = blueprint.equals("fisher-hut") || blueprint.equals("dock-pier");
         boolean bridgeStructure = blueprint.equals("timber-bridge") || blueprint.equals("stone-bridge");
         boolean skyBridge = blueprint.equals("sky-bridge");
         boolean mountainStair = blueprint.equals("mountain-stair");
         boolean spanStructure = bridgeStructure || skyBridge || mountainStair || shorelineStructure || blueprint.equals("aqueduct");
         int[] half = BlueprintPlanner.footprintHalfExtents(blueprint, facing);
         int minX = centerX - half[0];
         int maxX = centerX + half[0];
         int minZ = centerZ - half[1];
         int maxZ = centerZ + half[1];
         boolean perimeter = blueprint.equals("palisade")
            || blueprint.equals("stone-wall")
            || blueprint.equals("gatehouse")
            || blueprint.equals("town-entrance")
            || blueprint.equals("town-gate-keep")
            || blueprint.equals("watchtower");
         int clearance = !perimeter && !spanStructure ? Math.max(3, this.plugin.getConfig().getInt("building.min-clearance-blocks", 4)) : 1;
         boolean gateBlueprint = blueprint.equals("gatehouse") || blueprint.equals("town-gate-keep");
         boolean wallAnchored = gateBlueprint || blueprint.equals("watchtower");
         BuildFootprint gateWall = null;
         if (!blueprint.equals("town-entrance") && !blueprint.equals("town-gate-keep")) {
            if (perimeter) {
               for (BuildFootprint fp : worldFootprints) {
                  String fbp = fp.blueprint();
                  if (!fbp.equals("road-segment") && !fbp.equals("paved-road")) {
                     boolean otherPerim = fbp.equals("palisade")
                        || fbp.equals("stone-wall")
                        || fbp.equals("gatehouse")
                        || fbp.equals("town-entrance")
                        || fbp.equals("town-gate-keep")
                        || fbp.equals("watchtower");
                     if (fp.overlaps(minX, minZ, maxX, maxZ, otherPerim ? 1 : 3)) {
                        if (wallAnchored && (fbp.equals("palisade") || fbp.equals("stone-wall")) && fp.containsXZ(centerX, centerZ, 0)) {
                           if (gateWall == null) {
                              gateWall = fp;
                           }
                           continue;
                        }

                        return false;
                     }
                  }
               }
            } else if (this.overlapsFootprint(world.getUID(), minX, minZ, maxX, maxZ, clearance)) {
               return false;
            }
         } else {
            for (BuildFootprint fp : worldFootprints) {
               String fbp = fp.blueprint();
               if (!fbp.equals("road-segment") && !fbp.equals("paved-road")) {
                  boolean otherPerim = fbp.equals("palisade") || fbp.equals("stone-wall") || fbp.equals("gatehouse") || fbp.equals("watchtower");
                  if (fp.overlaps(minX, minZ, maxX, maxZ, otherPerim ? 1 : 3)) {
                     if (wallAnchored && (fbp.equals("palisade") || fbp.equals("stone-wall")) && fp.containsXZ(centerX, centerZ, 0)) {
                        if (gateWall == null) {
                           gateWall = fp;
                        }
                        continue;
                     }

                     return false;
                  }
               }
            }
         }

         if (gateBlueprint) {
            boolean passageAlongX = facing == BlockFace.EAST || facing == BlockFace.WEST;
            BuildFootprint anchor = PerimeterWallSites.gateAnchorAt(worldFootprints, centerX, centerZ, passageAlongX);
            if (anchor == null || gateWall != null && gateWall.id() != anchor.id()) {
               return false;
            }

            gateWall = anchor;
         }

         if (this.vanilla != null) {
            int homePad = spanStructure ? 1 : (perimeter ? 3 : Math.max(4, clearance - 1));
            if (this.vanilla.overlapsHomeOrDoorway(world.getUID(), minX, minZ, maxX, maxZ, homePad)) {
               return false;
            }
         }

         int blockPad = !perimeter && !spanStructure ? Math.min(4, clearance) : 0;
         BuildFootprint gateWallBounds = gateWall;

         try {
            int cxMin = minX - blockPad >> 4;
            int cxMax = maxX + blockPad >> 4;
            int czMin = minZ - blockPad >> 4;
            int czMax = maxZ + blockPad >> 4;

            for (int cx = cxMin; cx <= cxMax; cx++) {
               for (int cz = czMin; cz <= czMax; cz++) {
                  for (StructureBlock sb : this.store.structuresInChunk(world.getUID(), cx, cz)) {
                     boolean onGateWall = gateWallBounds != null
                        && sb.x() >= gateWallBounds.minX() - 1
                        && sb.x() <= gateWallBounds.maxX() + 1
                        && sb.z() >= gateWallBounds.minZ() - 1
                        && sb.z() <= gateWallBounds.maxZ() + 1;
                     if (sb.kind() != StructureKind.ROAD
                        && !onGateWall
                        && sb.x() >= minX - blockPad
                        && sb.x() <= maxX + blockPad
                        && sb.z() >= minZ - blockPad
                        && sb.z() <= maxZ + blockPad) {
                        return false;
                     }
                  }
               }
            }
         } catch (SQLException ignored) {
            return false;
         }

         int baseMaxSlope = Math.min(4, Math.max(2, this.plugin.getConfig().getInt("building.max-slope-blocks", 3)));
         if (blueprint.equals("notice-kiosk") || blueprint.equals("well-fountain")) {
            baseMaxSlope = Math.min(2, baseMaxSlope);
         }

         int maxSlope = spanStructure ? Math.max(8, baseMaxSlope + 5) : (perimeter ? baseMaxSlope + 2 : baseMaxSlope);
         int minGround = Integer.MAX_VALUE;
         int maxGround = Integer.MIN_VALUE;
         Map<Long, ChunkSnapshot> cache = new HashMap<>();
         int[] sampleX = new int[]{minX, centerX, maxX};
         int[] sampleZ = new int[]{minZ, centerZ, maxZ};

         for (int sx : sampleX) {
            int lx = sx & 15;

            for (int sz : sampleZ) {
               ChunkSnapshot snap = snapshotAt(world, cache, sx, sz);
               if (snap == null) {
                  return false;
               }

               int lz = sz & 15;
               int topY = Math.max(minH + 1, Math.min(maxH - 1, snap.getHighestBlockYAt(lx, lz)));
               Material top = snap.getBlockType(lx, topY, lz);
               if (!spanStructure && (top == Material.WATER || top == Material.LAVA || top == Material.POWDER_SNOW)) {
                  return false;
               }

               if (spanStructure && top == Material.LAVA) {
                  return false;
               }

               int gy = naturalGroundY(snap, lx, lz, minH, maxH);
               if (!spanStructure && topY - gy > 2 && !isNaturalCover(top)) {
                  return false;
               }

               if (!spanStructure && !snap.getBlockType(lx, gy - 1, lz).isSolid()) {
                  return false;
               }

               minGround = Math.min(minGround, gy);
               maxGround = Math.max(maxGround, gy);
            }
         }

         if (maxGround - minGround > maxSlope) {
            return false;
         }

         if (!spanStructure && !perimeter && isResidentialBlueprint(blueprint)) {
            int fineMin = Integer.MAX_VALUE;
            int fineMax = Integer.MIN_VALUE;

            for (int sx = minX; sx <= maxX; sx++) {
               int lx = sx & 15;

               for (int sz = minZ; sz <= maxZ; sz++) {
                  ChunkSnapshot snap = snapshotAt(world, cache, sx, sz);
                  if (snap == null) {
                     return false;
                  }

                  int lz = sz & 15;
                  int topY = Math.max(minH + 1, Math.min(maxH - 1, snap.getHighestBlockYAt(lx, lz)));
                  Material top = snap.getBlockType(lx, topY, lz);
                  if (top == Material.WATER || top == Material.LAVA || top == Material.POWDER_SNOW) {
                     return false;
                  }

                  int gy = naturalGroundY(snap, lx, lz, minH, maxH);
                  if (!snap.getBlockType(lx, gy - 1, lz).isSolid()) {
                     return false;
                  }

                  fineMin = Math.min(fineMin, gy);
                  fineMax = Math.max(fineMax, gy);
                  if (fineMax - fineMin > maxSlope) {
                     return false;
                  }
               }
            }
         }

         if (!spanStructure && this.isFloodProneSite(world, cache, minX, maxX, minZ, maxZ, minGround, 2, minH, maxH)) {
            return false;
         }

         if (this.vanilla != null && !spanStructure && this.vanilla.hasVanillaStructureBlocksSnapshot(world, cache, minX, minZ, maxX, maxZ, 2)) {
            return false;
         }

         if (!spanStructure) {
            for (int sx = minX - 1; sx <= maxX + 1; sx++) {
               int lx = sx & 15;

               for (int sz = minZ - 1; sz <= maxZ + 1; sz++) {
                  ChunkSnapshot snap = snapshotAt(world, cache, sx, sz);
                  if (snap == null) {
                     return false;
                  }

                  int lz = sz & 15;
                  int gy = naturalGroundY(snap, lx, lz, minH, maxH);
                  int yStart = Math.max(minH, gy);
                  int yEnd = Math.min(maxH - 1, gy + 14);

                  for (int cy = yStart; cy <= yEnd; cy++) {
                     Material cm = snap.getBlockType(lx, cy, lz);
                     if (Tag.LOGS.isTagged(cm)) {
                        return false;
                     }
                  }
               }
            }
         }

         if (!shorelineStructure) {
            if (!bridgeStructure && !skyBridge) {
               if (blueprint.equals("aqueduct")) {
                  boolean ew = facing == BlockFace.EAST || facing == BlockFace.WEST;
                  if (!TownPlanner.hasRealValley(world, cache, centerX, centerZ, ew)) {
                     return false;
                  }
               } else if (mountainStair) {
                  boolean ew = facing == BlockFace.EAST || facing == BlockFace.WEST;
                  if (!TownPlanner.hasRealSlope(world, cache, centerX, centerZ, ew)) {
                     return false;
                  }
               }
            } else {
               boolean ew = facing == BlockFace.EAST || facing == BlockFace.WEST;
               if (!TownPlanner.hasValidBridgeCrossing(world, cache, centerX, centerZ, ew, skyBridge)) {
                  return false;
               }
            }
         } else {
            boolean hasWater = false;
            boolean hasDryLand = false;
            int sx = minX - 1;

            while (true) {
               if (sx <= maxX + 1) {
                  int lx = sx & 15;

                  for (int sz = minZ - 1; sz <= maxZ + 1; sz++) {
                     ChunkSnapshot snap = snapshotAt(world, cache, sx, sz);
                     if (snap == null) {
                        return false;
                     }

                     int lz = sz & 15;
                     int topY = Math.max(minH + 1, Math.min(maxH - 1, snap.getHighestBlockYAt(lx, lz)));
                     Material top = snap.getBlockType(lx, topY, lz);
                     if (top == Material.WATER) {
                        hasWater = true;
                     } else if (top != Material.LAVA && top != Material.POWDER_SNOW) {
                        int gy = naturalGroundY(snap, lx, lz, minH, maxH);
                        if (snap.getBlockType(lx, gy - 1, lz).isSolid()) {
                           hasDryLand = true;
                        }
                     }

                     if (hasWater && hasDryLand) {
                        break;
                     }
                  }

                  if (!hasWater || !hasDryLand) {
                     sx++;
                     continue;
                  }
               }

               if (!hasWater || !hasDryLand) {
                  return false;
               }

               if (blueprint.equals("dock-pier") && !TownPlanner.hasDeepShoreline(world, cache, centerX, centerZ, facing)) {
                  return false;
               }
               break;
            }
         }

         return true;
      }
   }

   public boolean isSiteClearableByBuilders(World world, String blueprint, int centerX, int centerZ, BlockFace facing) {
      if (blueprint != null
         && !blueprint.equals("road-segment")
         && !blueprint.equals("paved-road")
         && !blueprint.equals("palisade")
         && !blueprint.equals("stone-wall")
         && !blueprint.equals("border-post")
         && !blueprint.equals("street-lamp")
         && !blueprint.equals("fisher-hut")
         && !blueprint.equals("dock-pier")
         && !blueprint.equals("timber-bridge")
         && !blueprint.equals("stone-bridge")
         && !blueprint.equals("sky-bridge")
         && !blueprint.equals("mountain-stair")
         && !blueprint.equals("aqueduct")
         && !blueprint.equals("town-entrance")
         && !blueprint.equals("gatehouse")
         && !blueprint.equals("town-gate-keep")
         && !blueprint.equals("watchtower")) {
         int minH = world.getMinHeight();
         int maxH = world.getMaxHeight();
         int[] half = BlueprintPlanner.footprintHalfExtents(blueprint, facing);
         int minX = centerX - half[0];
         int maxX = centerX + half[0];
         int minZ = centerZ - half[1];
         int maxZ = centerZ + half[1];
         int clearance = Math.max(3, this.plugin.getConfig().getInt("building.min-clearance-blocks", 4));
         if (this.overlapsFootprint(world.getUID(), minX, minZ, maxX, maxZ, clearance)) {
            return false;
         }

         if (this.vanilla != null && this.vanilla.overlapsHomeOrDoorway(world.getUID(), minX, minZ, maxX, maxZ, Math.max(4, clearance))) {
            return false;
         }

         int blockPad = Math.min(4, clearance);

         try {
            for (int cx = minX - blockPad >> 4; cx <= maxX + blockPad >> 4; cx++) {
               for (int cz = minZ - blockPad >> 4; cz <= maxZ + blockPad >> 4; cz++) {
                  for (StructureBlock sb : this.store.structuresInChunk(world.getUID(), cx, cz)) {
                     if (sb.kind() != StructureKind.ROAD
                        && sb.x() >= minX - blockPad
                        && sb.x() <= maxX + blockPad
                        && sb.z() >= minZ - blockPad
                        && sb.z() <= maxZ + blockPad) {
                        return false;
                     }
                  }
               }
            }
         } catch (SQLException ignored) {
            return false;
         }

         Map<Long, ChunkSnapshot> cache = new HashMap<>();
         int minGround = Integer.MAX_VALUE;
         int maxGround = Integer.MIN_VALUE;
         int[] sampleX = new int[]{minX, centerX, maxX};
         int[] sampleZ = new int[]{minZ, centerZ, maxZ};

         for (int sx : sampleX) {
            int lx = sx & 15;
            int[] var25 = sampleZ;
            int var26 = var25.length;
            int var27 = 0;

            while (var27 < var26) {
               int sz = var25[var27];
               ChunkSnapshot snap = snapshotAt(world, cache, sx, sz);
               if (snap == null) {
                  return false;
               }

               int lz = sz & 15;
               int topY = Math.max(minH + 1, Math.min(maxH - 1, snap.getHighestBlockYAt(lx, lz)));
               Material top = snap.getBlockType(lx, topY, lz);
               if (top != Material.WATER && top != Material.LAVA && top != Material.POWDER_SNOW) {
                  int gy = naturalGroundY(snap, lx, lz, minH, maxH);
                  Material below = snap.getBlockType(lx, gy - 1, lz);
                  if (below != Material.WATER && below != Material.LAVA && below.isSolid()) {
                     minGround = Math.min(minGround, gy);
                     maxGround = Math.max(maxGround, gy);
                     var27++;
                     continue;
                  }

                  return false;
               }

               return false;
            }
         }

         if (this.isFloodProneSite(world, cache, minX, maxX, minZ, maxZ, minGround, 2, minH, maxH)) {
            return false;
         }

         return maxGround - minGround > 7
            ? false
            : this.vanilla == null || !this.vanilla.hasVanillaStructureBlocksSnapshot(world, cache, minX, minZ, maxX, maxZ, 2);
      } else {
         return false;
      }
   }

   public boolean hasActiveClearTask(long polityId) {
      return this.activeClearTasks.containsKey(polityId);
   }

   public ConstructionService.ClearPlotTask activeClearTask(long polityId) {
      return this.activeClearTasks.get(polityId);
   }

   public int[] consumeClearedBuildingRoadTarget(long polityId) {
      return this.newlyClearedRoadConnect.remove(polityId);
   }

   public boolean queueLandClearing(Polity polity, World world, String blueprint, BlockFace facing, int centerX, int centerZ) {
      if (polity != null && world != null && !this.activeClearTasks.containsKey(polity.id())) {
         if (this.politics == null || !this.politics.isRuined(polity.id()) && !this.politics.isRioting(polity.id())) {
            if (!"open-plot".equals(blueprint) && this.isSiteClear(world, blueprint, centerX, centerZ, facing)) {
               return false;
            }

            int[] half = "open-plot".equals(blueprint) ? new int[]{6, 6} : BlueprintPlanner.footprintHalfExtents(blueprint, facing);
            int targetY = "open-plot".equals(blueprint)
               ? plotTargetY(world, centerX - half[0], centerZ - half[1], centerX + half[0], centerZ + half[1])
               : resolveBuildBaseY(world, blueprint, centerX, centerZ, facing);
            ConstructionService.ClearPlotTask task = new ConstructionService.ClearPlotTask(
               polity.id(),
               world.getUID(),
               blueprint,
               facing,
               centerX,
               targetY,
               centerZ,
               centerX - half[0],
               centerZ - half[1],
               centerX + half[0],
               centerZ + half[1],
               System.currentTimeMillis()
            );
            this.activeClearTasks.put(polity.id(), task);
            this.persistClearTasks();
            this.store
               .logEvent(
                  polity.id(),
                  "LAND_CLEAR_START",
                  ("open-plot".equals(blueprint) ? "Open plot" : BlueprintPlanner.displayName(blueprint)) + " @" + centerX + "," + centerZ
               );
            if (this.signBoard != null) {
               this.signBoard.refreshPolity(polity);
            }

            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static int plotTargetY(World world, int minX, int minZ, int maxX, int maxZ) {
      java.util.List<Integer> heights = new java.util.ArrayList<>();
      for (int x = minX; x <= maxX; x += 2) {
         for (int z = minZ; z <= maxZ; z += 2) {
            if (world.isChunkLoaded(x >> 4, z >> 4)) {
               int gy = naturalGroundY(world, x, z);
               Material below = world.getBlockAt(x, gy - 1, z).getType();
               if (below != Material.WATER && below != Material.LAVA && below.isSolid()) {
                  heights.add(gy);
               }
            }
         }
      }
      if (heights.isEmpty()) {
         return naturalGroundY(world, (minX + maxX) / 2, (minZ + maxZ) / 2);
      }
      java.util.Collections.sort(heights);
      int median = heights.get(heights.size() / 2);
      int center = naturalGroundY(world, (minX + maxX) / 2, (minZ + maxZ) / 2);
      return Math.max(center - 4, Math.min(center + 4, median));
   }

   public boolean queueTownSpaceClearing(Polity polity, World world) {
      if (polity != null && world != null && !this.activeClearTasks.containsKey(polity.id())) {
         long now = System.currentTimeMillis();
         if (now < this.nextAutoClearProbeAt.getOrDefault(polity.id(), 0L)) {
            return false;
         }

         this.nextAutoClearProbeAt.put(polity.id(), now + 15000L);
         if (this.politics == null || !this.politics.isRuined(polity.id()) && !this.politics.isRioting(polity.id())) {
            int cx = (polity.centerChunkX() << 4) + 8;
            int cz = (polity.centerChunkZ() << 4) + 8;
            int centerY = naturalGroundY(world, cx, cz);
            int bestX = Integer.MIN_VALUE;
            int bestZ = Integer.MIN_VALUE;
            int bestScore = 0;

            for (int dx = -28; dx <= 28; dx += 4) {
               for (int dz = -28; dz <= 28; dz += 4) {
                  int distSq = dx * dx + dz * dz;
                  if (distSq < 64 || distSq > 784) {
                     continue;
                  }

                  int x = cx + dx;
                  int z = cz + dz;
                  Map<Long, Long> coolSpots = this.clearSpotCooldownUntil.get(polity.id());
                  if (coolSpots != null) {
                     boolean recentlyCleared = false;
                     for (Map.Entry<Long, Long> cool : coolSpots.entrySet()) {
                        if (now < cool.getValue()
                           && Math.abs(x - (int)(cool.getKey() >> 32)) <= 2
                           && Math.abs(z - (int)(long)cool.getKey()) <= 2) {
                           recentlyCleared = true;
                           break;
                        }
                     }

                     if (recentlyCleared) {
                        continue;
                     }
                  }

                  if (world.isChunkLoaded(x >> 4, z >> 4)
                     && this.registry.claims(polity.id(), world.getUID(), x >> 4, z >> 4)
                     && !this.overlapsFootprint(world.getUID(), x - 6, z - 6, x + 6, z + 6, 3)
                     && (this.vanilla == null || !this.vanilla.overlapsHomeOrDoorway(world.getUID(), x - 6, z - 6, x + 6, z + 6, 3))) {
                     int gy = naturalGroundY(world, x, z);
                     if (Math.abs(gy - centerY) <= 5) {
                        Material top = world.getBlockAt(x, gy - 1, z).getType();
                        if (top != Material.WATER && top != Material.LAVA) {
                           int treeCols = 0;
                           int uneven = 0;

                           for (int sx = x - 5; sx <= x + 5; sx += 2) {
                              for (int sz = z - 5; sz <= z + 5; sz += 2) {
                                 int sgy = naturalGroundY(world, sx, sz);
                                 if (Math.abs(sgy - gy) >= 2) {
                                    uneven++;
                                 }

                                 for (int sy = sgy; sy <= Math.min(world.getMaxHeight() - 1, sgy + 16); sy++) {
                                    if (Tag.LEAVES.isTagged(world.getBlockAt(sx, sy, sz).getType())) {
                                       treeCols++;
                                       break;
                                    }
                                 }
                              }
                           }

                           int score = treeCols * 3 + uneven * 2;
                           if ((treeCols >= 2 || uneven >= 4) && score > bestScore) {
                              bestScore = score;
                              bestX = x;
                              bestZ = z;
                           }
                        }
                     }
                  }
               }
            }

            return bestX == Integer.MIN_VALUE ? false : this.queueLandClearing(polity, world, "open-plot", BlockFace.SOUTH, bestX, bestZ);
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public Location clearTaskWorkTarget(World world, ConstructionService.ClearPlotTask task, Location from) {
      if (world != null && task != null) {
         Location bestTree = null;
         double bestTreeDistSq = Double.MAX_VALUE;

         for (int x = task.minX() - 2; x <= task.maxX() + 2; x++) {
            for (int z = task.minZ() - 2; z <= task.maxZ() + 2; z++) {
               if (this.canModifySiteColumn(world, x, z, -1L)) {
                  int topY = Math.min(world.getMaxHeight() - 1, Math.max(task.targetY() + 14, world.getHighestBlockYAt(x, z)));

                  for (int y = topY; y >= task.targetY(); y--) {
                     Block b = world.getBlockAt(x, y, z);
                     Material m = b.getType();
                     if (!m.isAir()
                        && m != Material.WATER
                        && m != Material.LAVA
                        && !this.isProtectedPolityBlock(b)
                        && (Tag.LOGS.isTagged(m) || Tag.LEAVES.isTagged(m) || Tag.SAPLINGS.isTagged(m))) {
                        double dSq = from == null ? 0.0 : b.getLocation().distanceSquared(from);
                        if (dSq < bestTreeDistSq) {
                           bestTreeDistSq = dSq;
                           bestTree = b.getLocation().add(0.5, 0.5, 0.5);
                        }
                        break;
                     }
                  }
               }
            }
         }

         if (bestTree != null) {
            return bestTree;
         }

         Location bestGrade = null;
         double bestGradeDistSq = Double.MAX_VALUE;

         for (int x = task.minX() - 1; x <= task.maxX() + 1; x++) {
            for (int z = task.minZ() - 1; z <= task.maxZ() + 1; z++) {
               if (this.canModifySiteColumn(world, x, z, -1L)) {
                  int gy = naturalGroundY(world, x, z);
                  boolean inside = x >= task.minX() && x <= task.maxX() && z >= task.minZ() && z <= task.maxZ();
                  int colTarget = inside ? task.targetY() : Math.max(task.targetY() - 1, Math.min(task.targetY() + 1, gy));
                  if (gy > colTarget || gy < colTarget - 1) {
                     Location loc = new Location(world, x + 0.5, Math.max(gy, colTarget), z + 0.5);
                     double dSq = from == null ? 0.0 : loc.distanceSquared(from);
                     if (dSq < bestGradeDistSq) {
                        bestGradeDistSq = dSq;
                        bestGrade = loc;
                     }
                  }
               }
            }
         }

         return bestGrade != null ? bestGrade : new Location(world, task.centerX() + 0.5, task.targetY(), task.centerZ() + 0.5);
      } else {
         return null;
      }
   }

   private static final Set<String> NATURAL_COVER_NAMES = Set.of(
      "SHORT_GRASS", "TALL_GRASS", "FERN", "LARGE_FERN", "DEAD_BUSH", "BUSH", "SWEET_BERRY_BUSH", "VINE", "GLOW_LICHEN",
      "HANGING_ROOTS", "MOSS_CARPET", "PALE_MOSS_CARPET", "BROWN_MUSHROOM", "RED_MUSHROOM", "SNOW", "SEAGRASS",
      "TALL_SEAGRASS", "KELP", "KELP_PLANT", "LILY_PAD", "SUGAR_CANE", "CACTUS", "BAMBOO", "BAMBOO_SAPLING",
      "BIG_DRIPLEAF", "SMALL_DRIPLEAF", "SPORE_BLOSSOM", "PINK_PETALS", "POPPY", "DANDELION", "BLUE_ORCHID", "ALLIUM",
      "AZURE_BLUET", "OXEYE_DAISY", "CORNFLOWER", "LILY_OF_THE_VALLEY", "WITHER_ROSE", "TORCHFLOWER", "CACTUS_FLOWER",
      "PITCHER_PLANT", "CLOSED_EYEBLOSSOM", "OPEN_EYEBLOSSOM", "SUNFLOWER", "LILAC", "ROSE_BUSH", "PEONY", "WILDFLOWERS",
      "WHEAT", "CARROTS", "POTATOES", "BEETROOTS", "NETHER_WART", "PUMPKIN_STEM", "MELON_STEM", "ATTACHED_PUMPKIN_STEM",
      "ATTACHED_MELON_STEM", "TORCHFLOWER_CROP", "PITCHER_CROP"
   );

   static boolean isNaturalCover(Material m) {
      if (m == null || m == Material.WATER || m == Material.LAVA || m == Material.POWDER_SNOW) {
         return false;
      }

      String name = m.name();
      if (name.equals("AIR") || name.equals("CAVE_AIR") || name.equals("VOID_AIR")) {
         return false;
      }

      return NATURAL_COVER_NAMES.contains(name)
         || name.endsWith("_SAPLING")
         || name.endsWith("_PROPAGULE")
         || name.endsWith("_TULIP")
         || name.contains("GRASS")
         || name.contains("FERN")
         || name.contains("VINE");
   }

   static boolean needsLevelFill(int groundY, int targetY) {
      return groundY <= levelFillTop(targetY);
   }

   static int levelFillTop(int targetY) {
      return targetY - 1;
   }

   static Material levelFillMaterial(int fillY, int fillTop, Material existingTop) {
      boolean sandy = existingTop == Material.SAND || existingTop == Material.RED_SAND;
      Material surface = sandy ? existingTop : Material.GRASS_BLOCK;
      Material subsoil = sandy ? Material.SAND : Material.DIRT;
      if (fillY >= fillTop) {
         return surface;
      } else if (fillY >= fillTop - 3) {
         return subsoil;
      } else {
         return Material.STONE;
      }
   }

   /**
    * Keeps living entities out of a terrain fill. A villager (or any other living entity) standing in
    * a column that is about to be raised is lifted onto the new surface instead of being buried.
    * A player in the column is never moved; the column is reported as blocked so the fill skips it.
    */
   static boolean boxOverlapsBlock(
      double eMinX, double eMinY, double eMinZ, double eMaxX, double eMaxY, double eMaxZ, int x, int y, int z
   ) {
      return eMaxX > x + 0.02 && eMinX < x + 0.98
         && eMaxY > y + 0.02 && eMinY < y + 0.98
         && eMaxZ > z + 0.02 && eMinZ < z + 0.98;
   }

   private static boolean boxOverlapsColumn(BoundingBox box, int x, int z) {
      return box.getMaxX() > x + 0.02 && box.getMinX() < x + 0.98
         && box.getMaxZ() > z + 0.02 && box.getMinZ() < z + 0.98;
   }

   private boolean isFillBlockOccupied(World world, int x, int y, int z) {
      BoundingBox target = new BoundingBox(x, y, z, x + 1, y + 1, z + 1);

      for (Entity e : world.getNearbyEntities(target)) {
         if (!(e instanceof LivingEntity)) {
            continue;
         }

         BoundingBox box = e.getBoundingBox();
         if (boxOverlapsBlock(box.getMinX(), box.getMinY(), box.getMinZ(), box.getMaxX(), box.getMaxY(), box.getMaxZ(), x, y, z)) {
            return true;
         }
      }

      return false;
   }

   boolean liftEntitiesForFill(World world, int x, int z, int surfaceY) {
      Location center = new Location(world, x + 0.5, surfaceY, z + 0.5);
      boolean playerInColumn = false;

      for (Entity e : world.getNearbyEntities(center, 1.5, 32.0, 1.5)) {
         if (!(e instanceof LivingEntity)) {
            continue;
         }

         BoundingBox box = e.getBoundingBox();
         if (!boxOverlapsColumn(box, x, z) || box.getMinY() >= surfaceY) {
            continue;
         }

         if (e instanceof Player) {
            playerInColumn = true;
            continue;
         }

         Location loc = e.getLocation();
         e.teleport(new Location(world, loc.getX(), surfaceY, loc.getZ(), loc.getYaw(), loc.getPitch()));
         ((LivingEntity)e).setVelocity(new Vector(0.0, 0.0, 0.0));
      }

      return playerInColumn;
   }

   private void raiseEntitiesInPlot(World world, ConstructionService.ClearPlotTask task) {
      for (int x = task.minX() - 1; x <= task.maxX() + 1; x++) {
         for (int z = task.minZ() - 1; z <= task.maxZ() + 1; z++) {
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
               continue;
            }

            Location center = new Location(world, x + 0.5, task.targetY(), z + 0.5);

            for (Entity e : world.getNearbyEntities(center, 1.5, 32.0, 1.5)) {
               if (!(e instanceof LivingEntity) || e instanceof Player) {
                  continue;
               }

               BoundingBox box = e.getBoundingBox();
               if (!boxOverlapsColumn(box, x, z) || box.getMinY() >= task.targetY()) {
                  continue;
               }

               Location loc = e.getLocation();
               e.teleport(new Location(world, loc.getX(), task.targetY(), loc.getZ(), loc.getYaw(), loc.getPitch()));
               ((LivingEntity)e).setVelocity(new Vector(0.0, 0.0, 0.0));
            }
         }
      }
   }

   private static int resolveBuildBaseY(World world, String blueprint, int x, int z, BlockFace facing) {
      int[] half = BlueprintPlanner.footprintHalfExtents(blueprint, facing);
      boolean ew = facing == BlockFace.EAST || facing == BlockFace.WEST;
      if (!blueprint.equals("fisher-hut") && !blueprint.equals("dock-pier")) {
         if (!blueprint.equals("timber-bridge") && !blueprint.equals("stone-bridge") && !blueprint.equals("sky-bridge")) {
            if (blueprint.equals("aqueduct")) {
               int minY = naturalGroundY(world, x, z);
               int topC = world.getHighestBlockYAt(x, z);
               int waterFloor = world.getBlockAt(x, topC, z).getType() == Material.WATER ? topC + 1 : minY;
               return Math.max(minY, waterFloor);
            }

            if (blueprint.equals("mountain-stair")) {
               int minY = naturalGroundY(world, x, z);

               for (int d = -12; d <= 12; d += 3) {
                  int px = ew ? x + d : x;
                  int pz = ew ? z : z + d;
                  if (world.isChunkLoaded(px >> 4, pz >> 4)) {
                     minY = Math.min(minY, naturalGroundY(world, px, pz));
                  }
               }

               return minY;
            } else if (blueprint.equals("gatehouse") || blueprint.equals("town-gate-keep") || blueprint.equals("town-entrance")) {
               return naturalGroundY(world, x, z);
            } else {
               int[] sampleX = new int[]{x - half[0], x, x + half[0]};
               int[] sampleZ = new int[]{z - half[1], z, z + half[1]};
               int sum = 0;
               int count = 0;

               for (int sx : sampleX) {
                  for (int sz : sampleZ) {
                     if (world.isChunkLoaded(sx >> 4, sz >> 4)) {
                        sum += naturalGroundY(world, sx, sz);
                        count++;
                     }
                  }
               }

               return count > 0 ? Math.round((float)sum / count) : naturalGroundY(world, x, z);
            }
         } else {
            int maxReach = blueprint.equals("sky-bridge") ? 16 : 14;
            int gA = naturalGroundY(world, ew ? x - half[0] : x, ew ? z : z - half[1]);
            int gB = naturalGroundY(world, ew ? x + half[0] : x, ew ? z : z + half[1]);

            for (int d = -3; d >= -maxReach; d--) {
               int px = ew ? x + d : x;
               int pz = ew ? z : z + d;
               if (!world.isChunkLoaded(px >> 4, pz >> 4)) {
                  break;
               }

               int ty = world.getHighestBlockYAt(px, pz);
               if (world.getBlockAt(px, ty, pz).getType() != Material.WATER) {
                  gA = naturalGroundY(world, px, pz);
                  break;
               }
            }

            for (int d = 3; d <= maxReach; d++) {
               int px = ew ? x + d : x;
               int pz = ew ? z : z + d;
               if (!world.isChunkLoaded(px >> 4, pz >> 4)) {
                  break;
               }

               int ty = world.getHighestBlockYAt(px, pz);
               if (world.getBlockAt(px, ty, pz).getType() != Material.WATER) {
                  gB = naturalGroundY(world, px, pz);
                  break;
               }
            }

            int topC = world.getHighestBlockYAt(x, z);
            int waterFloor = world.getBlockAt(x, topC, z).getType() == Material.WATER ? topC + 1 : Integer.MIN_VALUE;
            if (blueprint.equals("sky-bridge")) {
               return Math.max(waterFloor, Math.max(gA, gB) - 1);
            }

            int bankY = Math.min(gA, gB);
            return waterFloor != Integer.MIN_VALUE ? Math.max(waterFloor, bankY) : bankY;
         }
      } else {
         int maxWaterY = Integer.MIN_VALUE;

         for (int sx = x - half[0] - 1; sx <= x + half[0] + 1; sx++) {
            for (int sz = z - half[1] - 1; sz <= z + half[1] + 1; sz++) {
               if (world.isChunkLoaded(sx >> 4, sz >> 4)) {
                  int topY = world.getHighestBlockYAt(sx, sz);
                  if (world.getBlockAt(sx, topY, sz).getType() == Material.WATER) {
                     maxWaterY = Math.max(maxWaterY, topY + 1);
                  }
               }
            }
         }

         return maxWaterY != Integer.MIN_VALUE ? maxWaterY : naturalGroundY(world, x, z);
      }
   }

   public BuildJob begin(Polity polity, Location origin, String blueprint, boolean eastWest) throws SQLException {
      return this.begin(polity, origin, blueprint, eastWest ? BlockFace.EAST : BlockFace.SOUTH);
   }

   public BuildJob begin(Polity polity, Location origin, String blueprint, BlockFace facing) throws SQLException {
      if (!BlueprintPlanner.supported(blueprint)) {
         throw new IllegalArgumentException("Unknown blueprint: " + blueprint);
      }

      World world = origin.getWorld();
      if (world == null) {
         return null;
      }

      int x = origin.getBlockX();
      int z = origin.getBlockZ();
      boolean isRoad = blueprint.equals("road-segment") || blueprint.equals("paved-road");
      boolean borderPost = blueprint.equals("border-post");
      if (!this.isSiteClear(world, blueprint, x, z, facing)) {
         return null;
      }

      int baseY = resolveBuildBaseY(world, blueprint, x, z, facing);
      Location grounded = new Location(world, x, baseY, z);
      Map<String, Integer> cost = BlueprintPlanner.cost(blueprint);
      List<BlockTask> plan = BlueprintPlanner.plan(polity, grounded, blueprint, facing);
      if (plan.isEmpty()) {
         return null;
      }

      if (!this.settlements.spend(polity, cost)) {
         return null;
      }

      BuildJob job = null;
      BuildFootprint fp = null;

      try {
         job = this.store
            .createBuildJob(polity.id(), polity.worldId(), blueprint, BlueprintPlanner.kindOf(blueprint), x, baseY, z, plan, facing.name(), null);
         this.jobs.put(job.id(), job);
         int[] half = BlueprintPlanner.footprintHalfExtents(blueprint, facing);
         int[] bounds = BlueprintPlanner.isAdaptiveBlueprint(blueprint)
            ? BlueprintPlanner.computePlanBounds(plan, x, z, half)
            : new int[]{x - half[0], z - half[1], x + half[0], z + half[1]};
         fp = this.store.saveFootprint(polity.id(), world.getUID(), blueprint, bounds[0], bounds[1], bounds[2], bounds[3], baseY);
         this.footprints.add(fp);
         this.rebuildFootprintIndex();
         if (!borderPost && !isRoad && !blueprint.equals("street-lamp")) {
            this.prepareSite(world, blueprint, x, baseY, z, facing, fp.id(), bounds);
            int effHalfX = Math.max(half[0], Math.max(Math.abs(bounds[2] - x), Math.abs(x - bounds[0])));
            int effHalfZ = Math.max(half[1], Math.max(Math.abs(bounds[3] - z), Math.abs(z - bounds[1])));
            this.placeScaffoldingAndSign(polity, world, job, x, baseY, z, effHalfX, effHalfZ, facing);
         }

         this.store.logEvent(polity.id(), "BUILD_START", blueprint + "@" + x + "," + z);
         this.signBoard.refreshPolity(polity);
         return job;
      } catch (SQLException var21) {
         SQLException exception = var21;
         if (job != null) {
            this.jobs.remove(job.id());
            this.clearSiteCrateState(job.id());

            try {
               this.store.deleteBuildJob(job.id());
            } catch (SQLException cleanupFailure) {
               exception.addSuppressed(cleanupFailure);
            }
         }

         if (fp != null) {
            long failedFootprintId = fp.id();
            this.footprints.removeIf(existing -> existing.id() == failedFootprintId);
            this.rebuildFootprintIndex();

            try {
               this.store.deleteFootprint(failedFootprintId);
            } catch (SQLException cleanupFailure) {
               exception.addSuppressed(cleanupFailure);
            }
         }

         for (Entry<String, Integer> entry : cost.entrySet()) {
            try {
               this.settlements.deposit(polity, entry.getKey(), entry.getValue());
            } catch (SQLException refundFailure) {
               exception.addSuppressed(refundFailure);
            }
         }

         throw exception;
      }
   }

   public BuildJob beginWallEdge(
      Polity polity,
      World world,
      String wallBp,
      int x1,
      int z1,
      int x2,
      int z2,
      boolean buildStartCorner,
      boolean buildEndCorner,
      boolean includeGate,
      int baseY
   ) throws SQLException {
      if (world == null) {
         return null;
      }

      int minX = Math.min(x1, x2);
      int maxX = Math.max(x1, x2);
      int minZ = Math.min(z1, z2);
      int maxZ = Math.max(z1, z2);
      int midX = (minX + maxX) / 2;
      int midZ = (minZ + maxZ) / 2;
      int len = Math.max(maxX - minX, maxZ - minZ);
      if (len < 4) {
         return null;
      }

      for (BuildFootprint fp : this.footprintsOf(polity.id())) {
         if (fp.worldId().equals(world.getUID())
            && fp.blueprint().equals(wallBp)
            && fp.minX() == minX
            && fp.maxX() == maxX
            && fp.minZ() == minZ
            && fp.maxZ() == maxZ) {
            return null;
         }
      }

      List<BlockTask> plan = BlueprintPlanner.planWallEdge(polity, world, wallBp, x1, z1, x2, z2, buildStartCorner, buildEndCorner, includeGate, baseY);
      if (plan.isEmpty()) {
         return null;
      }

      Map<String, Integer> cost = "stone-wall".equals(wallBp)
         ? Map.of("stone", Math.min(48, Math.max(16, len)), "wood", Math.min(16, Math.max(4, len / 4)))
         : Map.of("wood", Math.min(36, Math.max(12, len)));
      if (!this.settlements.spend(polity, cost)) {
         return null;
      }

      BlockFace facing = z1 == z2 ? BlockFace.EAST : BlockFace.SOUTH;

      try {
         BuildJob job = this.store.createBuildJob(polity.id(), polity.worldId(), wallBp, StructureKind.WALL, midX, baseY, midZ, plan, facing.name(), null);
         this.jobs.put(job.id(), job);
         BuildFootprint fp = this.store.saveFootprint(polity.id(), world.getUID(), wallBp, minX, minZ, maxX, maxZ, baseY);
         this.footprints.add(fp);
         this.rebuildFootprintIndex();
         this.store.logEvent(polity.id(), "BUILD_START", wallBp + "_EDGE@" + midX + "," + midZ);
         this.signBoard.refreshPolity(polity);
         return job;
      } catch (SQLException var27) {
         SQLException exception = var27;

         for (Entry<String, Integer> entry : cost.entrySet()) {
            try {
               this.settlements.deposit(polity, entry.getKey(), entry.getValue());
            } catch (SQLException refundFailure) {
               exception.addSuppressed(refundFailure);
            }
         }

         throw exception;
      }
   }

   private static String planeKey(int x, int y, int z) {
      return x + ":" + y + ":" + z;
   }

   public BuildJob beginBlueprintUpgrade(Polity polity, World world, BuildFootprint fp, String newBlueprint, BlockFace facing) throws SQLException {
      if (polity == null || world == null || fp == null || newBlueprint == null || facing == null) {
         return null;
      }

      if (!BlueprintPlanner.supported(newBlueprint)) {
         throw new IllegalArgumentException("Unknown blueprint: " + newBlueprint);
      }

      if (!fp.completed() || fp.polityId() != polity.id() || !fp.worldId().equals(world.getUID())) {
         return null;
      }

      for (BuildJob existing : this.jobs.values()) {
         if (existing.polityId() == polity.id() && existing.upgradeFootprintId() != null && existing.upgradeFootprintId() == fp.id()) {
            return null;
         }
      }

      int x = fp.centerX();
      int z = fp.centerZ();
      int baseY = fp.baseY();
      Location origin = new Location(world, x, baseY, z);
      List<BlockTask> plan = new ArrayList<>(BlueprintPlanner.plan(polity, origin, newBlueprint, facing));
      if (plan.isEmpty()) {
         return null;
      }

      Set<String> covered = new java.util.HashSet<>();

      for (BlockTask task : plan) {
         if (task.material() != Material.AIR) {
            covered.add(planeKey(task.x(), task.y(), task.z()));
         }
      }

      StructureKind clearKind = BlueprintPlanner.kindOf(newBlueprint);
      int topY = Math.min(world.getMaxHeight() - 1, baseY + 24);
      List<BlockTask> clearout = new ArrayList<>();

      for (int bx = fp.minX(); bx <= fp.maxX(); bx++) {
         for (int bz = fp.minZ(); bz <= fp.maxZ(); bz++) {
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
               return null;
            }

            for (int by = baseY; by <= topY; by++) {
               Block block = world.getBlockAt(bx, by, bz);
               Material material = block.getType();
               if (material.isAir() || material == Material.WATER || material == Material.LAVA || this.isProtectedPolityBlock(block)) {
                  continue;
               }

               if (!covered.contains(planeKey(bx, by, bz))) {
                  clearout.add(new BlockTask(bx, by, bz, Material.AIR, clearKind));
               }
            }
         }
      }

      plan.addAll(clearout);
      if (!this.settlements.spend(polity, BlueprintPlanner.cost(newBlueprint))) {
         return null;
      }

      BuildJob job = null;

      try {
         job = this.store
            .createBuildJob(polity.id(), polity.worldId(), newBlueprint, BlueprintPlanner.kindOf(newBlueprint), x, baseY, z, plan, facing.name(), fp.id());
         this.jobs.put(job.id(), job);
         this.blueprintUpgradeTargets.put(job.id(), newBlueprint);
         this.store.logEvent(polity.id(), "HOUSE_UPGRADE_START", fp.blueprint() + "->" + newBlueprint);
         this.signBoard.refreshPolity(polity);
         return job;
      } catch (SQLException exception) {
         if (job != null) {
            this.jobs.remove(job.id());
            this.clearSiteCrateState(job.id());

            try {
               this.store.deleteBuildJob(job.id());
            } catch (SQLException cleanupFailure) {
               exception.addSuppressed(cleanupFailure);
            }
         }

         for (Entry<String, Integer> entry : BlueprintPlanner.cost(newBlueprint).entrySet()) {
            try {
               this.settlements.deposit(polity, entry.getKey(), entry.getValue());
            } catch (SQLException refundFailure) {
               exception.addSuppressed(refundFailure);
            }
         }

         throw exception;
      }
   }

   public BuildJob beginUpgrade(Polity polity, World world, BuildFootprint fp) throws SQLException {
      if (fp.completed() && fp.tier() < 3) {
         if (this.upgradeTargetFootprint.containsValue(fp.id())) {
            return null;
         }

         int nextTier = fp.tier() + 1;
         List<BlockTask> plan = new ArrayList<>();
         StructureKind upgradeKind = BlueprintPlanner.kindOf(fp.blueprint());
         int topY = Math.min(world.getMaxHeight() - 1, fp.baseY() + 24);

         for (int x = fp.minX(); x <= fp.maxX(); x++) {
            for (int z = fp.minZ(); z <= fp.maxZ(); z++) {
               if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                  return null;
               }

               for (int y = fp.baseY(); y <= topY; y++) {
                  Material cur = world.getBlockAt(x, y, z).getType();
                  Material upgraded = upgradedMaterial(cur, nextTier);
                  if (upgraded != null && upgraded != cur) {
                     String data = Tag.SLABS.isTagged(cur) && Tag.SLABS.isTagged(upgraded)
                        ? slabShape(world.getBlockAt(x, y, z))
                        : null;
                     plan.add(new BlockTask(x, y, z, upgraded, data, upgradeKind));
                  }
               }
            }
         }

         if (plan.isEmpty()) {
            this.markFootprintTierLocal(fp.id(), nextTier);
            this.store.updateFootprintTier(fp.id(), nextTier);
            return null;
         }

         Map<String, Integer> cost = BlueprintPlanner.upgradeCost(nextTier);
         if (!this.settlements.spend(polity, cost)) {
            return null;
         }

         String label = fp.blueprint() + "-t" + nextTier;
         BuildJob job = this.store
            .createBuildJob(
               polity.id(), polity.worldId(), label, BlueprintPlanner.kindOf(fp.blueprint()), fp.centerX(), fp.baseY(), fp.centerZ(), plan, "SOUTH", fp.id()
            );
         this.jobs.put(job.id(), job);
         this.upgradeTargetFootprint.put(job.id(), fp.id());
         int halfX = Math.max(1, (fp.maxX() - fp.minX()) / 2);
         int halfZ = Math.max(1, (fp.maxZ() - fp.minZ()) / 2);
         this.placeScaffoldingAndSign(polity, world, job, fp.centerX(), fp.baseY(), fp.centerZ(), halfX, halfZ, BlockFace.SOUTH);
         this.store.logEvent(polity.id(), "UPGRADE_START", fp.blueprint() + "->T" + nextTier);
         return job;
      } else {
         return null;
      }
   }

   private static String slabShape(Block block) {
      String data = block.getBlockData().getAsString();
      int open = data.indexOf('[');
      return open >= 0 && data.endsWith("]") ? data.substring(open + 1, data.length() - 1) : null;
   }

   private static Material upgradedMaterial(Material cur, int targetTier) {
      if (targetTier == 2) {
         if (cur == Material.OAK_PLANKS
            || cur == Material.SPRUCE_PLANKS
            || cur == Material.BIRCH_PLANKS
            || cur == Material.ACACIA_PLANKS
            || cur == Material.JUNGLE_PLANKS
            || cur == Material.MANGROVE_PLANKS
            || cur == Material.CHERRY_PLANKS) {
            return Material.STONE_BRICKS;
         } else if (cur == Material.COBBLESTONE || cur == Material.MOSSY_COBBLESTONE || cur == Material.COBBLED_DEEPSLATE) {
            return Material.POLISHED_ANDESITE;
         } else if (cur == Material.OAK_SLAB
            || cur == Material.SPRUCE_SLAB
            || cur == Material.BIRCH_SLAB
            || cur == Material.ACACIA_SLAB
            || cur == Material.JUNGLE_SLAB
            || cur == Material.MANGROVE_SLAB
            || cur == Material.CHERRY_SLAB) {
            return Material.STONE_BRICK_SLAB;
         } else {
            return cur == Material.TORCH ? Material.LANTERN : null;
         }
      } else if (cur == Material.STONE_BRICKS || cur == Material.BRICKS || cur == Material.MOSSY_STONE_BRICKS || cur == Material.MUD_BRICKS) {
         return Material.DEEPSLATE_BRICKS;
      } else if (cur == Material.STONE_BRICK_SLAB || cur == Material.DARK_OAK_SLAB || cur == Material.MUD_BRICK_SLAB) {
         return Material.DEEPSLATE_TILE_SLAB;
      } else {
         return cur != Material.POLISHED_ANDESITE && cur != Material.POLISHED_DIORITE && cur != Material.CALCITE ? null : Material.POLISHED_DEEPSLATE;
      }
   }

   private void finalizeBlueprintUpgrade(Polity polity, BuildJob job, String newBlueprint) {
      long oldFpId = job.upgradeFootprintId() == null ? -1L : job.upgradeFootprintId();
      BuildFootprint old = null;

      for (BuildFootprint f : this.footprints) {
         if (f.id() == oldFpId) {
            old = f;
            break;
         }
      }

      int x = job.siteX();
      int z = job.siteZ();
      int baseY = job.siteY();
      BlockFace facing = job.facing() != null && !job.facing().isBlank() ? BlockFace.valueOf(job.facing()) : BlockFace.SOUTH;
      int[] half = BlueprintPlanner.footprintHalfExtents(newBlueprint, facing);
      int[] bounds = BlueprintPlanner.computePlanBounds(job.plan(), x, z, half);

      try {
         if (old != null) {
            long oldId = old.id();
            this.store.deleteFootprint(oldId);
            this.footprints.removeIf(f -> f.id() == oldId);
         }

         BuildFootprint saved = this.store.saveFootprint(polity.id(), job.worldId(), newBlueprint, bounds[0], bounds[1], bounds[2], bounds[3], baseY);
         this.footprints
            .add(
               new BuildFootprint(
                  saved.id(),
                  saved.polityId(),
                  saved.worldId(),
                  newBlueprint,
                  saved.minX(),
                  saved.minZ(),
                  saved.maxX(),
                  saved.maxZ(),
                  saved.baseY(),
                  true,
                  saved.tier()
               )
            );
         this.store.markFootprintCompleted(polity.id(), job.worldId(), x, z);
         this.rebuildFootprintIndex();
         this.pruneSupersededStructureBlocks(job, old);
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Blueprint upgrade footprint update failed: " + exception.getMessage());
      }
   }

   private void pruneSupersededStructureBlocks(BuildJob job, BuildFootprint old) {
      if (old == null) {
         return;
      }

      Set<String> keep = new java.util.HashSet<>();

      for (BlockTask task : job.plan()) {
         if (task.material() != Material.AIR && task.material() != Material.SCAFFOLDING) {
            keep.add(task.x() + ":" + task.y() + ":" + task.z());
         }
      }

      int topY = old.baseY() + 24;

      try {
         for (int cx = old.minX() >> 4; cx <= old.maxX() >> 4; cx++) {
            for (int cz = old.minZ() >> 4; cz <= old.maxZ() >> 4; cz++) {
               for (StructureBlock block : this.store.structuresInChunk(job.worldId(), cx, cz)) {
                  if (isSupersededStructureBlock(old, keep, block.x(), block.y(), block.z(), topY)) {
                     this.store.deleteStructureBlock(job.worldId(), block.x(), block.y(), block.z());
                     String key = job.worldId() + ":" + block.x() + ":" + block.y() + ":" + block.z();
                     if (this.pendingRepairs.remove(key) != null) {
                        this.store.deleteRepair(job.worldId(), block.x(), block.y(), block.z());
                     }
                  }
               }
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Blueprint upgrade stale structure cleanup failed: " + exception.getMessage());
      }
   }

   static boolean isSupersededStructureBlock(BuildFootprint old, Set<String> keep, int x, int y, int z, int topY) {
      return old != null
         && x >= old.minX()
         && x <= old.maxX()
         && z >= old.minZ()
         && z <= old.maxZ()
         && y >= old.baseY()
         && y <= topY
         && !keep.contains(x + ":" + y + ":" + z);
   }

   private void markFootprintTierLocal(long fpId, int nextTier) {
      for (int i = 0; i < this.footprints.size(); i++) {
         BuildFootprint f = this.footprints.get(i);
         if (f.id() == fpId) {
            this.footprints.set(i, f.withTier(nextTier));
            this.rebuildFootprintIndex();
            return;
         }
      }
   }

   private void placeScaffoldingAndSign(Polity polity, World world, BuildJob job, int cx, int baseY, int cz, int halfX, int halfZ, BlockFace facing) {
      List<Location> poles = new ArrayList<>();
      int[][] corners = new int[][]{
         {cx - halfX - 1, cz - halfZ - 1}, {cx + halfX + 1, cz - halfZ - 1}, {cx - halfX - 1, cz + halfZ + 1}, {cx + halfX + 1, cz + halfZ + 1}
      };

      for (int[] c : corners) {
         if (world.isChunkLoaded(c[0] >> 4, c[1] >> 4)) {
            int gy = naturalGroundY(world, c[0], c[1]);

            for (int dy = 0; dy < 3; dy++) {
               Block b = world.getBlockAt(c[0], gy + dy, c[1]);
               if (b.isPassable() && !b.isLiquid()) {
                  b.setType(Material.SCAFFOLDING, false);
                  poles.add(b.getLocation());
               }
            }
         }
      }

      this.siteScaffolding.put(job.id(), poles);
      int sx = cx;
      int sz = cz + halfZ + 2;
      if (facing == BlockFace.NORTH) {
         sz = cz - halfZ - 2;
      } else if (facing == BlockFace.EAST) {
         sx = cx + halfX + 2;
         sz = cz;
      } else if (facing == BlockFace.WEST) {
         sx = cx - halfX - 2;
         sz = cz;
      }

      if (world.isChunkLoaded(sx >> 4, sz >> 4)) {
         int sy = naturalGroundY(world, sx, sz);
         Block signBlock = world.getBlockAt(sx, sy, sz);
         if (signBlock.isPassable() && !signBlock.isLiquid()) {
            signBlock.setType(Material.OAK_SIGN, false);
            Location signLoc = signBlock.getLocation();
            this.siteSigns.put(job.id(), signLoc);
            this.signBoard
               .register(new PolitySign(world.getUID(), sx, sy, sz, polity.id(), SignRole.BUILD_SITE, BlueprintPlanner.displayName(job.blueprint())));
            this.signBoard.updateBuildSiteSign(polity, signLoc, job, "Waiting builder");
         }
      }

      String encodedSign = encodeLocation(this.siteSigns.get(job.id()));
      String encodedScaff = encodeScaffolding(poles);
      BuildJob updated = job.withMeta(facing.name(), encodedSign, encodedScaff, this.upgradeTargetFootprint.get(job.id()));
      this.jobs.put(job.id(), updated);

      try {
         this.store.saveBuildMeta(updated);
      } catch (SQLException var19) {
      }
   }

   private boolean isOrphanRepair(BuildJob job) {
      if (job.plan().isEmpty()) {
         return true;
      }

      try {
         for (BlockTask task : job.plan()) {
            boolean tracked = false;

            for (StructureBlock sb : this.store.structuresInChunk(job.worldId(), task.x() >> 4, task.z() >> 4)) {
               if (sb.x() == task.x() && sb.y() == task.y() && sb.z() == task.z()) {
                  tracked = true;
                  break;
               }
            }

            if (!tracked) {
               return true;
            }
         }
      } catch (SQLException exception) {
         return false;
      }

      return false;
   }

   private void restoreBuildMeta(BuildJob job) {
      if (job.upgradeFootprintId() != null) {
         this.upgradeTargetFootprint.put(job.id(), job.upgradeFootprintId());
      }

      World world = this.plugin.getServer().getWorld(job.worldId());
      if (world != null) {
         if (job.siteSign() != null && !job.siteSign().isBlank()) {
            String[] parts = job.siteSign().split(":");
            if (parts.length == 4) {
               try {
                  World sw = this.plugin.getServer().getWorld(UUID.fromString(parts[0]));
                  if (sw != null) {
                     this.siteSigns.put(job.id(), new Location(sw, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3])));
                  }
               } catch (IllegalArgumentException var11) {
               }
            }
         }

         if (job.scaffolding() != null && !job.scaffolding().isBlank()) {
            List<Location> poles = new ArrayList<>();

            for (String entry : job.scaffolding().split(";")) {
               String[] c = entry.split(",");
               if (c.length == 3) {
                  try {
                     poles.add(new Location(world, Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2])));
                  } catch (NumberFormatException var10) {
                  }
               }
            }

            if (!poles.isEmpty()) {
               this.siteScaffolding.put(job.id(), poles);
            }
         }
      }
   }

   private static String encodeLocation(Location loc) {
      return loc != null && loc.getWorld() != null ? loc.getWorld().getUID() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ() : null;
   }

   private static String encodeScaffolding(List<Location> poles) {
      if (poles != null && !poles.isEmpty()) {
         StringBuilder sb = new StringBuilder();

         for (Location loc : poles) {
            if (!sb.isEmpty()) {
               sb.append(';');
            }

            sb.append(loc.getBlockX()).append(',').append(loc.getBlockY()).append(',').append(loc.getBlockZ());
         }

         return sb.toString();
      } else {
         return null;
      }
   }

   private void cleanupScaffolding(BuildJob job) {
      List<Location> poles = this.siteScaffolding.remove(job.id());
      if (poles != null) {
         for (Location loc : poles) {
            World w = loc.getWorld();
            if (w != null && w.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
               Block b = loc.getBlock();
               if (b.getType() == Material.SCAFFOLDING) {
                  b.setType(Material.AIR, false);
               }
            }
         }
      }
   }

   public int activeJobs(long polityId) {
      long now = System.currentTimeMillis();
      int live = 0;
      int stalled = 0;

      for (BuildJob job : this.jobs.values()) {
         if (job.polityId() != polityId) {
            continue;
         }

         if (this.isJobStalled(job, now)) {
            stalled++;
         } else {
            live++;
         }
      }

      return live + Math.max(0, stalled - MAX_STALLED_BACKLOG);
   }

   public int totalJobCount(long polityId) {
      int count = 0;

      for (BuildJob job : this.jobs.values()) {
         if (job.polityId() == polityId) {
            count++;
         }
      }

      return count;
   }

   private static final int MAX_STALLED_BACKLOG = 12;

   public boolean isJobStalled(BuildJob job, long now) {
      long last = this.jobProgressAt.computeIfAbsent(job.id(), id -> now);
      long stallMs = Math.max(1L, this.plugin.getConfig().getLong("expansion.job-stall-minutes", 5L)) * 60000L;
      return now - last > stallMs;
   }

   public boolean isJobStalled(BuildJob job) {
      return this.isJobStalled(job, System.currentTimeMillis());
   }

   public boolean releaseStalledJob(long jobId) {
      if (!this.jobs.containsKey(jobId)) {
         return false;
      }

      this.jobBadWorkTargets.remove(jobId);
      long stallMs = Math.max(1L, this.plugin.getConfig().getLong("expansion.job-stall-minutes", 5L)) * 60000L;
      this.jobProgressAt.put(jobId, System.currentTimeMillis() - stallMs - 1000L);
      return true;
   }

   static boolean shouldExpireRepairJob(String blueprint, int nextBlock, int planSize, long createdAt, long lastProgressAt, long now, long timeoutMs) {
      if (!"repair".equals(blueprint) || nextBlock >= planSize) {
         return false;
      }

      return now - Math.max(createdAt, lastProgressAt) >= timeoutMs;
   }

   public int expireStaleRepairJobs() {
      long now = System.currentTimeMillis();
      long timeoutMs = Math.max(60L, this.plugin.getConfig().getLong("building.repair-job-timeout-seconds", 600L)) * 1000L;
      int expired = 0;

      for (BuildJob job : new ArrayList<>(this.jobs.values())) {
         if (!"repair".equals(job.blueprint()) || job.nextBlock() >= job.plan().size()) {
            this.repairProgressAt.remove(job.id());
            this.repairSeenBlock.remove(job.id());
            continue;
         }

         Integer seen = this.repairSeenBlock.get(job.id());
         if (seen == null || seen != job.nextBlock()) {
            this.repairSeenBlock.put(job.id(), job.nextBlock());
            this.repairProgressAt.put(job.id(), seen == null ? job.createdAt() : now);
         }

         long lastProgressAt = this.repairProgressAt.getOrDefault(job.id(), job.createdAt());
         if (!shouldExpireRepairJob(job.blueprint(), job.nextBlock(), job.plan().size(), job.createdAt(), lastProgressAt, now, timeoutMs)) {
            continue;
         }

         this.jobs.remove(job.id());
         this.jobProgressAt.remove(job.id());
         this.jobBadWorkTargets.remove(job.id());
         this.repairProgressAt.remove(job.id());
         this.repairSeenBlock.remove(job.id());
         this.clearSiteCrateState(job.id());

         try {
            this.store.deleteBuildJob(job.id());
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Expire repair job failed: " + exception.getMessage());
         }

         this.store.logEvent(job.polityId(), "REPAIR_EXPIRED", job.siteX() + "," + job.siteY() + "," + job.siteZ() + " no progress");
         expired++;
      }

      return expired;
   }

   private void clearBadWorkTargetsNear(int x, int z, double radius) {
      if (this.jobBadWorkTargets.isEmpty()) {
         return;
      }

      double radiusSq = radius * radius;
      for (Map.Entry<Long, Map<String, Long>> jobEntry : this.jobBadWorkTargets.entrySet()) {
         Map<String, Long> bad = jobEntry.getValue();
         if (bad.isEmpty()) {
            continue;
         }

         bad.entrySet().removeIf(entry -> {
            String[] parts = entry.getKey().split(":");
            if (parts.length != 3) {
               return true;
            }

            try {
               double dx = Integer.parseInt(parts[0]) - x;
               double dz = Integer.parseInt(parts[2]) - z;
               return dx * dx + dz * dz <= radiusSq;
            } catch (NumberFormatException exception) {
               return true;
            }
         });
      }
   }

   public int pendingRepairCount(long polityId) {
      return (int)this.pendingRepairs.values().stream().filter(r -> r.polityId() == polityId).count();
   }

   public boolean installStandard(Polity polity, Location landmark) throws SQLException {
      World world = landmark.getWorld();
      if (world != null && world.isChunkLoaded(landmark.getBlockX() >> 4, landmark.getBlockZ() >> 4)) {
         int[][] offsets = new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {3, 0}, {-3, 0}, {0, 3}, {0, -3}};

         for (int[] offset : offsets) {
            int x = landmark.getBlockX() + offset[0];
            int y = landmark.getBlockY();
            int z = landmark.getBlockZ() + offset[1];
            if (world.isChunkLoaded(x >> 4, z >> 4)) {
               Block stand = world.getBlockAt(x, y, z);
               if (stand.isPassable() && world.getBlockAt(x, y - 1, z).getType().isSolid() && this.heraldry.applyBannerBlock(stand, polity)) {
                  this.store
                     .registerStructureBlock(
                        new StructureBlock(polity.id(), world.getUID(), x, y, z, polity.heraldry().bannerMaterial(), null, StructureKind.BANNER, 0L, 1, false)
                     );
                  this.emptyStructureChunkCache.remove(this.chunkKey(world.getUID(), x >> 4, z >> 4));
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public void queueRepair(Location damagedLocation, long cooldownMillis) {
      if (damagedLocation != null && damagedLocation.getWorld() != null) {
         try {
            StructureBlock structure = this.store
               .structureBlock(damagedLocation.getWorld().getUID(), damagedLocation.getBlockX(), damagedLocation.getBlockY(), damagedLocation.getBlockZ());
            if (structure == null) {
               return;
            }

            long now = System.currentTimeMillis();
            RepairEntry entry = new RepairEntry(
               structure.worldId(),
               structure.x(),
               structure.y(),
               structure.z(),
               structure.polityId(),
               structure.material(),
               structure.blockData(),
               structure.kind(),
               now,
               now + cooldownMillis,
               structure.kind().repairPriority()
            );
            this.store.saveRepair(entry);
            this.pendingRepairs.put(entry.key(), entry);
         } catch (SQLException exception) {
            this.plugin.getLogger().severe("Could not queue repair: " + exception.getMessage());
         }
      }
   }

   public void queueDamagedBlock(Block block, long cooldownMillis, boolean isExplosion) {
      if (block != null && block.getWorld() != null) {
         Material origType = block.getType();
         if (!origType.isAir()
            && origType != Material.WATER
            && origType != Material.LAVA
            && origType != Material.FIRE
            && origType != Material.SOUL_FIRE
            && origType != Material.SCAFFOLDING
            && origType != Material.BEDROCK
            && origType != Material.TNT
            && origType != Material.LECTERN
            && origType != Material.ENCHANTING_TABLE) {
            if (Tag.DOORS.isTagged(origType) && block.getBlockData() instanceof Bisected doorHalf && doorHalf.getHalf() == Half.TOP) {
               Block lower = block.getRelative(0, -1, 0);
               if (Tag.DOORS.isTagged(lower.getType()) && lower.getBlockData() instanceof Bisected lowerBisected && lowerBisected.getHalf() == Half.BOTTOM) {
                  this.queueDamagedBlock(lower, cooldownMillis, isExplosion);
               }

               return;
            }

            Location loc = block.getLocation();

            try {
               StructureBlock structure = this.store.structureBlock(loc.getWorld().getUID(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
               if (structure != null) {
                  long now = System.currentTimeMillis();
                  RepairEntry entry = new RepairEntry(
                     structure.worldId(),
                     structure.x(),
                     structure.y(),
                     structure.z(),
                     structure.polityId(),
                     structure.material(),
                     structure.blockData(),
                     structure.kind(),
                     now,
                     now + cooldownMillis,
                     structure.kind().repairPriority()
                  );
                  this.store.saveRepair(entry);
                  this.pendingRepairs.put(entry.key(), entry);
                  this.cleanupAdjacentWater(block);
                  return;
               }

               Polity polity = this.registry.at(loc).orElse(null);
               if (polity == null) {
                  return;
               }

               boolean insideHome = this.vanilla != null && this.vanilla.homeNear(loc, 1).isPresent();
               boolean isVillageMaterial = VanillaVillageScanner.isVanillaBuildingMaterial(origType)
                  || origType == Material.DIRT_PATH
                  || origType == Material.FARMLAND;
               boolean isTerrainPatch = isExplosion
                  && (
                     origType == Material.DIRT
                        || origType == Material.GRASS_BLOCK
                        || origType == Material.COARSE_DIRT
                        || origType == Material.SAND
                        || origType == Material.GRAVEL
                        || origType == Material.STONE
                        || origType == Material.DEEPSLATE
                  );
               if (!insideHome && !isVillageMaterial && !isTerrainPatch) {
                  return;
               }

               if (Tag.BEDS.isTagged(origType)) {
                  return;
               }

               long now = System.currentTimeMillis();
               int priority = insideHome ? 10 : (isExplosion ? 8 : 6);
               String blockDataStr = block.getBlockData().getAsString();
               RepairEntry entry = new RepairEntry(
                  loc.getWorld().getUID(),
                  loc.getBlockX(),
                  loc.getBlockY(),
                  loc.getBlockZ(),
                  polity.id(),
                  origType,
                  blockDataStr,
                  insideHome ? StructureKind.BUILDING : (isExplosion ? StructureKind.ROAD : StructureKind.BUILDING),
                  now,
                  now + cooldownMillis,
                  priority
               );
               this.store.saveRepair(entry);
               this.pendingRepairs.put(entry.key(), entry);
               this.cleanupAdjacentWater(block);
            } catch (SQLException exception) {
               this.plugin.getLogger().severe("Could not queue damaged block repair: " + exception.getMessage());
            }
         }
      }
   }

   private void cleanupAdjacentWater(Block block) {
      World w = block.getWorld();
      Location bl = block.getLocation();
      int bx = bl.getBlockX();
      int by = bl.getBlockY();
      int bz = bl.getBlockZ();

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            for (int dy = -2; dy <= 2; dy++) {
               int x = bx + dx;
               int y = by + dy;
               int z = bz + dz;
               if (w.isChunkLoaded(x >> 4, z >> 4)) {
                  Block nb = w.getBlockAt(x, y, z);
                  if (nb.getType() == Material.WATER && nb.getBlockData() instanceof Levelled lvl && lvl.getLevel() > 0) {
                     nb.setType(Material.AIR, false);
                  }
               }
            }
         }
      }
   }

   public void transferChunkRepairs(UUID worldId, int chunkX, int chunkZ, long fromId, long toId) {
      int minX = chunkX << 4;
      int minZ = chunkZ << 4;

      for (Entry<String, RepairEntry> e : new HashMap<>(this.pendingRepairs).entrySet()) {
         RepairEntry r = e.getValue();
         if (r.worldId().equals(worldId) && r.polityId() == fromId && r.x() >= minX && r.x() <= minX + 15 && r.z() >= minZ && r.z() <= minZ + 15) {
            this.pendingRepairs
               .put(
                  e.getKey(),
                  new RepairEntry(r.worldId(), r.x(), r.y(), r.z(), toId, r.material(), r.blockData(), r.kind(), r.damagedAt(), r.cooldownUntil(), r.priority())
               );
         }
      }

      for (int i = 0; i < this.footprints.size(); i++) {
         BuildFootprint fp = this.footprints.get(i);
         if (fp.worldId().equals(worldId)
            && fp.polityId() == fromId
            && fp.centerX() >= minX
            && fp.centerX() <= minX + 15
            && fp.centerZ() >= minZ
            && fp.centerZ() <= minZ + 15) {
            this.footprints
               .set(
                  i,
                  new BuildFootprint(
                     fp.id(), toId, fp.worldId(), fp.blueprint(), fp.minX(), fp.minZ(), fp.maxX(), fp.maxZ(), fp.baseY(), fp.completed(), fp.tier()
                  )
               );
         }
      }

      this.rebuildFootprintIndex();

      for (BuildJob job : new ArrayList<>(this.jobs.values())) {
         if (job.polityId() == fromId
            && job.worldId().equals(worldId)
            && job.siteX() >= minX
            && job.siteX() <= minX + 15
            && job.siteZ() >= minZ
            && job.siteZ() <= minZ + 15) {
            this.jobs
               .put(
                  job.id(),
                  new BuildJob(
                     job.id(),
                     toId,
                     job.worldId(),
                     job.blueprint(),
                     job.kind(),
                     job.siteX(),
                     job.siteY(),
                     job.siteZ(),
                     job.plan(),
                     job.nextBlock(),
                     job.createdAt(),
                     job.facing(),
                     job.siteSign(),
                     job.scaffolding(),
                     job.upgradeFootprintId()
                  )
               );
         }
      }
   }

   public boolean isStructureBlock(Location location) {
      if (location != null && location.getWorld() != null) {
         try {
            return this.store.structureBlock(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ()) != null;
         } catch (SQLException exception) {
            return false;
         }
      } else {
         return false;
      }
   }

   public boolean isInsideAnyFootprint(Location location, int pad) {
      if (location != null && location.getWorld() != null) {
         UUID wid = location.getWorld().getUID();
         int x = location.getBlockX();
         int z = location.getBlockZ();

         for (BuildFootprint fp : this.footprintsInWorld(wid)) {
            if (fp.containsXZ(x, z, pad)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public boolean isPendingRepair(Location location) {
      if (location != null && location.getWorld() != null) {
         String k = location.getWorld().getUID() + ":" + location.getBlockX() + ":" + location.getBlockY() + ":" + location.getBlockZ();
         return this.pendingRepairs.containsKey(k);
      } else {
         return false;
      }
   }

   public boolean resolvePendingRepair(Location location, Material placedMat) {
      if (location != null && location.getWorld() != null) {
         String k = location.getWorld().getUID() + ":" + location.getBlockX() + ":" + location.getBlockY() + ":" + location.getBlockZ();
         RepairEntry entry = this.pendingRepairs.get(k);
         if (entry == null) {
            return false;
         }

         if (placedMat != entry.material()) {
            return false;
         }

         this.pendingRepairs.remove(k);

         try {
            this.store.deleteRepair(entry.worldId(), entry.x(), entry.y(), entry.z());
            this.store.markStructureBreached(entry.worldId(), entry.x(), entry.y(), entry.z(), false);
         } catch (SQLException var6) {
         }

         return true;
      } else {
         return false;
      }
   }

   private static final long EMPTY_CHUNK_CACHE_MS = 300_000L;

   private String chunkKey(UUID worldId, int chunkX, int chunkZ) {
      return worldId + ":" + chunkX + ":" + chunkZ;
   }

   private void releaseStructureChunkCache(UUID worldId, List<BlockTask> plan) {
      if (plan.isEmpty()) {
         return;
      }

      int minX = Integer.MAX_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int maxZ = Integer.MIN_VALUE;

      for (BlockTask task : plan) {
         minX = Math.min(minX, task.x());
         minZ = Math.min(minZ, task.z());
         maxX = Math.max(maxX, task.x());
         maxZ = Math.max(maxZ, task.z());
      }

      for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
         for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
            this.emptyStructureChunkCache.remove(this.chunkKey(worldId, cx, cz));
         }
      }
   }

   public void inspectChunk(Chunk chunk) {
      long defaultCooldown = Math.max(5L, this.plugin.getConfig().getLong("economy.repair-cooldown-seconds", 20L)) * 1000L;
      UUID worldId = chunk.getWorld().getUID();
      String chunkKey = this.chunkKey(worldId, chunk.getX(), chunk.getZ());
      long nowMs = System.currentTimeMillis();
      Long emptyUntil = this.emptyStructureChunkCache.get(chunkKey);
      if (emptyUntil != null && emptyUntil > nowMs) {
         return;
      }

      try {
         List<StructureBlock> structures = this.store.structuresInChunk(worldId, chunk.getX(), chunk.getZ());
         if (structures.isEmpty()) {
            this.emptyStructureChunkCache.put(chunkKey, nowMs + EMPTY_CHUNK_CACHE_MS);
            return;
         }

         for (StructureBlock structure : structures) {
            Block block = chunk.getWorld().getBlockAt(structure.x(), structure.y(), structure.z());
            if (block.getType() != structure.material()) {
               String k = structure.worldId() + ":" + structure.x() + ":" + structure.y() + ":" + structure.z();
               if (!this.pendingRepairs.containsKey(k)) {
                  long now = System.currentTimeMillis();
                  RepairEntry entry = new RepairEntry(
                     structure.worldId(),
                     structure.x(),
                     structure.y(),
                     structure.z(),
                     structure.polityId(),
                     structure.material(),
                     structure.blockData(),
                     structure.kind(),
                     now,
                     now + defaultCooldown,
                     structure.kind().repairPriority()
                  );
                  this.store.saveRepair(entry);
                  this.pendingRepairs.put(k, entry);
               }
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Chunk integrity check failed: " + exception.getMessage());
      }
   }

   public void tick() {
      this.tick++;
      this.siteColumnChecks.clear();
      if (this.tick % 200L == 0L && !this.jobs.isEmpty()) {
         this.expireStaleRepairJobs();
      }

      if (this.tick % 10L == 0L && !this.pendingRepairs.isEmpty()) {
         this.scheduleEligibleRepairs();
      }

      int blockBudget = Math.max(1, this.plugin.getConfig().getInt("expansion.build-blocks-per-tick", 3));
      Map<UUID, List<Villager>> worldVillagers = new HashMap<>();

      if (!this.jobs.isEmpty()) {
         double workRadius = Math.max(5.0, this.plugin.getConfig().getDouble("building.builder-work-radius", 9.0));
         double workRadiusSq = workRadius * workRadius;
         List<BuildJob> ordered = new ArrayList<>(this.jobs.values());
         ordered.sort(jobPriorityOrder());

         for (BuildJob job : ordered) {
            if (blockBudget <= 0) {
               break;
            }

            World world = this.plugin.getServer().getWorld(job.worldId());
            Polity polity = this.registry.byId(job.polityId()).orElse(null);
            if (world != null && polity != null && job.nextBlock() < job.plan().size()) {
               if (!job.blueprint().equals("repair") && job.kind() != StructureKind.WALL && !this.ensureSiteMaterials(polity, job)) {
                  Location waitingSign = this.siteSigns.get(job.id());
                  if (waitingSign != null && this.tick % 10L == 0L) {
                     this.signBoard.updateBuildSiteSign(polity, waitingSign, job, "Awaiting Materials");
                  }
                  continue;
               }

               long tod = world.getTime() % 24000L;
               if (tod < 13000L || tod >= 23000L || job.blueprint().equals("repair")) {
                  List<Villager> villagers = worldVillagers.computeIfAbsent(world.getUID(), k -> new ArrayList<>(world.getEntitiesByClass(Villager.class)));
                  Villager builder = this.findBuilder(villagers, job);
                  Location worksite = new Location(world, job.siteX() + 0.5, job.siteY(), job.siteZ() + 0.5);
                  Location signLoc = this.siteSigns.get(job.id());
                  if (builder == null) {
                     if (signLoc != null && this.tick % 10L == 0L) {
                        this.signBoard.updateBuildSiteSign(polity, signLoc, job, "No builder");
                     }
                  } else {
                     Location activeLoc = this.builderWorkTarget(world, job, builder.getLocation());
                     boolean isRepair = job.blueprint().equals("repair");
                     boolean isSpan = BlueprintPlanner.isAdaptiveBlueprint(job.blueprint());
                     boolean isWallEdge = job.kind() == StructureKind.WALL;
                     double effectiveRadiusSq = isRepair
                        ? Math.max(workRadiusSq, 144.0)
                        : (!isSpan && !isWallEdge ? workRadiusSq : Math.max(workRadiusSq, 324.0));
                     Location builderLoc = builder.getLocation();
                     double dx = builderLoc.getX() - activeLoc.getX();
                     double dz = builderLoc.getZ() - activeLoc.getZ();
                     double sdx = builderLoc.getX() - worksite.getX();
                     double sdz = builderLoc.getZ() - worksite.getZ();
                     boolean nearSiteCenter = (isSpan || isWallEdge) && sdx * sdx + sdz * sdz <= 676.0;
                     if (!(dx * dx + dz * dz > effectiveRadiusSq) || nearSiteCenter) {
                        boolean isUpgrade = this.upgradeTargetFootprint.containsKey(job.id()) || this.blueprintUpgradeTargets.containsKey(job.id());
                        boolean fastRuler = this.leadership != null && this.leadership.get(polity).hasTrait(RulerTrait.FAST_BUILDER);
                        int jobBudget = blockBudget + (fastRuler ? 1 : 0) + (!isWallEdge && !isSpan ? 0 : 3);
                        if (this.chainOfCommand != null && !isRepair) {
                           UUID mbId = this.chainOfCommand.masterBuilderId(polity.id());
                           if (mbId != null && mbId.equals(builder.getUniqueId())) {
                              jobBudget += 2;
                           }
                        }

                        if (this.economy != null && !isRepair) {
                           IndustryService industry = this.economy.industry();
                           if (industry != null) {
                              jobBudget = Math.max(1, (int)Math.round(jobBudget * industry.toolSpeedFactor(polity)));
                           }
                        }

                        if (this.politics != null && !isRepair) {
                           jobBudget = Math.max(1, (int)Math.round(jobBudget * this.politics.buildSpeedMultiplier(polity.id())));
                        }

                        if (this.politics != null && this.politics.isRoleOnStrike(polity.id(), RoleType.BUILDER) && this.tick % 4L != 0L) {
                           if (signLoc != null && this.tick % 10L == 0L) {
                              this.signBoard.updateBuildSiteSign(polity, signLoc, job, "STRIKE!");
                           }
                           continue;
                        }

                        if (this.economy != null && polity.treasury() >= 10L && this.tick % 20L == 0L && !isRepair) {
                           this.economy.addTreasury(polity, -2L);
                           this.store.logEvent(polity.id(), "TREASURY_BUY", "Builder overtime -2");
                           jobBudget += 4;
                        }

                        int advanced = 0;
                        Location lastPlaced = null;
                        boolean dirtyProgress = false;

                        while (advanced < jobBudget && job.nextBlock() < job.plan().size()) {
                           BlockTask task = job.plan().get(job.nextBlock());
                           if (!world.isChunkLoaded(task.x() >> 4, task.z() >> 4)) {
                              break;
                           }

                           Block block = world.getBlockAt(task.x(), task.y(), task.z());
                           if (task.material() != Material.AIR && !task.material().isBlock()) {
                              // legacy plan holding a non-block item material (e.g. the old CLOCK clock faces) - skip it
                           } else if (block.getType() != task.material()) {
                              if (task.material() == Material.AIR) {
                                 if (!isRepair
                                    && !this.isProtectedPolityBlock(block)
                                    && (isUpgrade || block.getType() == Material.SCAFFOLDING || isNaturalObstruction(block.getType()))) {
                                    block.setType(Material.AIR, false);
                                    lastPlaced = block.getLocation().add(0.5, 0.5, 0.5);
                                 }
                              } else if (isUpgrade || isRepair || block.isPassable() || !this.isProtectedPolityBlock(block)) {
                                 this.place(block, task, polity);
                                 lastPlaced = block.getLocation().add(0.5, 0.5, 0.5);
                              }
                           }

                           BuildJob progressed = job.withProgress(job.nextBlock() + 1);

                           try {
                              if (task.containerRole() != null) {
                                 this.storage.register(new PolityContainer(job.worldId(), task.x(), task.y(), task.z(), job.polityId(), task.containerRole()));
                              }

                              if (task.signRole() != null) {
                                 this.signBoard
                                    .register(
                                       new PolitySign(
                                          job.worldId(),
                                          task.x(),
                                          task.y(),
                                          task.z(),
                                          job.polityId(),
                                          task.signRole(),
                                          BlueprintPlanner.displayName(job.blueprint())
                                       )
                                    );
                              }

                              if (job.blueprint().equals("repair")) {
                                 this.store.markStructureBreached(job.worldId(), task.x(), task.y(), task.z(), false);
                              }
                           } catch (SQLException exception) {
                              this.plugin.getLogger().severe("Build metadata save failed in " + polity.name() + ": " + exception.getMessage());
                              break;
                           }

                           job = progressed;
                           this.jobs.put(job.id(), job);
                           this.jobProgressAt.put(job.id(), System.currentTimeMillis());
                           dirtyProgress = true;
                           advanced++;
                        }

                        if (!isRepair && advanced > 0) {
                           this.consumeSiteCrateBlocks(job.id(), advanced);
                        }

                        if (dirtyProgress) {
                           try {
                              this.store.saveBuildProgress(job);
                           } catch (SQLException exception) {
                              this.plugin.getLogger().severe("Build progress save failed in " + polity.name() + ": " + exception.getMessage());
                           }

                           if (job.nextBlock() >= job.plan().size()) {
                              this.releaseStructureChunkCache(job.worldId(), job.plan());
                           }
                        }

                        if (lastPlaced != null) {
                           face(builder, lastPlaced);
                           builder.swingMainHand();
                           Material dustMat = lastPlaced.getBlock().getType();
                           if (dustMat.isBlock() && !dustMat.isAir()) {
                              world.spawnParticle(Particle.BLOCK, lastPlaced, 8, 0.25, 0.25, 0.25, dustMat.createBlockData());
                           } else {
                              world.spawnParticle(Particle.CRIT, lastPlaced, 4, 0.2, 0.2, 0.2, 0.05);
                           }

                           Sound buildSound = !dustMat.name().contains("WOOD")
                                 && !dustMat.name().contains("PLANKS")
                                 && !dustMat.name().contains("LOG")
                                 && !dustMat.name().contains("FENCE")
                              ? Sound.BLOCK_STONE_PLACE
                              : Sound.BLOCK_WOOD_PLACE;
                           world.playSound(lastPlaced, buildSound, 0.7F, 0.95F + (float)(Math.random() * 0.15));
                        }

                        if (signLoc != null) {
                           int pendingRepairs = this.pendingRepairCount(polity.id());
                           this.signBoard.updateBuildSiteSign(polity, signLoc, job, pendingRepairs > 0 ? "Repairs: " + pendingRepairs : "Working...");
                        }

                        blockBudget -= advanced;
                        if (job.nextBlock() >= job.plan().size()) {
                           this.jobs.remove(job.id());
                           this.jobProgressAt.remove(job.id());
                           this.clearSiteCrateState(job.id());
                           this.cleanupScaffolding(job);
                           Location finishedSign = this.siteSigns.remove(job.id());
                           if (finishedSign != null) {
                              if (this.plugin.getConfig().getBoolean("building.remove-site-sign-on-complete", true)) {
                                 World sw = finishedSign.getWorld();
                                 if (sw != null && sw.isChunkLoaded(finishedSign.getBlockX() >> 4, finishedSign.getBlockZ() >> 4)) {
                                    Block sb = finishedSign.getBlock();
                                    if (Tag.ALL_SIGNS.isTagged(sb.getType())) {
                                       sb.setType(Material.AIR, false);
                                    }
                                 }

                                 this.signBoard.unregister(finishedSign);
                              } else {
                                 this.signBoard.promoteSiteSignToPlaque(polity, finishedSign, job.blueprint());
                              }
                           }

                           Long upgradedFp = this.upgradeTargetFootprint.remove(job.id());
                           String blueprintUpgrade = this.blueprintUpgradeTargets.remove(job.id());
                           if (upgradedFp != null) {
                              int nextTier = job.blueprint().endsWith("-t3") ? 3 : 2;
                              this.markFootprintTierLocal(upgradedFp, nextTier);

                              try {
                                 this.store.updateFootprintTier(upgradedFp, nextTier);
                              } catch (SQLException var44) {
                              }

                              this.store.logEvent(polity.id(), "UPGRADE_DONE", job.blueprint());
                           } else if (blueprintUpgrade != null) {
                              this.finalizeBlueprintUpgrade(polity, job, blueprintUpgrade);
                              this.store.logEvent(polity.id(), "HOUSE_UPGRADE", job.blueprint());
                           } else if (!job.blueprint().equals("repair")) {
                              try {
                                 this.store.markFootprintCompleted(polity.id(), job.worldId(), job.siteX(), job.siteZ());

                                 for (int i = 0; i < this.footprints.size(); i++) {
                                    BuildFootprint f = this.footprints.get(i);
                                    if (f.polityId() == polity.id() && f.worldId().equals(job.worldId()) && f.containsXZ(job.siteX(), job.siteZ(), 0)) {
                                       this.footprints
                                          .set(
                                             i,
                                             new BuildFootprint(
                                                f.id(),
                                                f.polityId(),
                                                f.worldId(),
                                                f.blueprint(),
                                                f.minX(),
                                                f.minZ(),
                                                f.maxX(),
                                                f.maxZ(),
                                                f.baseY(),
                                                true,
                                                f.tier()
                                             )
                                          );
                                    }
                                 }

                                 this.rebuildFootprintIndex();
                              } catch (SQLException var46) {
                              }

                              this.store.logEvent(polity.id(), "BUILD_DONE", job.blueprint());
                              if (this.vanilla != null && VanillaVillageScanner.countBedHeadsInPlan(job.plan()) > 0) {
                                 this.vanilla.registerCompletedBeds(polity, world, job.plan());
                              }

                              IndustryService industry = this.economy == null ? null : this.economy.industry();
                              if (industry != null && industry.consumeTool(polity)) {
                                 this.store.logEvent(polity.id(), "TOOL_USED", job.blueprint());
                              }
                           } else {
                              int repaired = this.repairsCompleted.merge(polity.id(), 1, Integer::sum);
                              this.store
                                 .logEvent(
                                    polity.id(),
                                    "REPAIR_DONE",
                                    job.kind().name() + " @" + job.siteX() + "," + job.siteY() + "," + job.siteZ() + " total=" + repaired
                                 );
                           }

                           world.playSound(worksite, Sound.BLOCK_ANVIL_USE, 0.8F, 1.15F);
                           world.spawnParticle(Particle.HAPPY_VILLAGER, worksite.clone().add(0.0, 2.0, 0.0), 10, 1.5, 1.0, 1.5, 0.0);
                           if (this.politics != null && !job.blueprint().equals("repair")) {
                              this.politics.onBuildingCompleted(polity, world, job.blueprint());
                           }

                           this.signBoard.refreshPolity(polity);
                        }
                     } else if (signLoc != null && this.tick % 10L == 0L) {
                        this.signBoard.updateBuildSiteSign(polity, signLoc, job, "En route...");
                     }
                  }
               }
            }
         }

      }

      if (!this.activeClearTasks.isEmpty()) {
         this.tickClearTasks(worldVillagers, blockBudget);
      }
   }

   private void tickClearTasks(Map<UUID, List<Villager>> worldVillagers, int baseBudget) {
      if (!this.activeClearTasks.isEmpty()) {
         long now = System.currentTimeMillis();

         for (ConstructionService.ClearPlotTask task : new ArrayList<>(this.activeClearTasks.values())) {
            World world = this.plugin.getServer().getWorld(task.worldId());
            Polity polity = this.registry.byId(task.polityId()).orElse(null);
            if (world == null || polity == null) {
               this.activeClearTasks.remove(task.polityId());
               this.clearTaskProgressAt.remove(task.polityId());
               this.persistClearTasks();
               continue;
            }

            if (!world.isChunkLoaded(task.centerX() >> 4, task.centerZ() >> 4)) {
               continue;
            }

            long lastProgress = this.clearTaskProgressAt.getOrDefault(task.polityId(), task.createdAt());
            if (now - lastProgress > 180000L) {
               this.finishClearTask(task, world, polity);
               continue;
            }

            long tod = world.getTime() % 24000L;
            if (tod >= 13000L && tod < 23000L) {
               continue;
            }

            if (this.politics != null
               && (
                  this.politics.isRuined(polity.id())
                     || this.politics.isRioting(polity.id())
                     || this.politics.isRoleOnStrike(polity.id(), RoleType.BUILDER) && this.tick % 4L != 0L
               )) {
               continue;
            }

            List<Villager> villagers = worldVillagers.computeIfAbsent(world.getUID(), k -> new ArrayList<>(world.getEntitiesByClass(Villager.class)));
            Location centerLoc = new Location(world, task.centerX() + 0.5, task.targetY(), task.centerZ() + 0.5);
            Villager builder = this.findNearestBuilderAt(villagers, polity.id(), centerLoc);
            if (builder == null) {
               continue;
            }

            Location target = this.clearTaskWorkTarget(world, task, builder.getLocation());
            if (target == null || builder.getLocation().distanceSquared(target) > 256.0) {
               continue;
            }

            int budget = baseBudget + 2;
            if (this.chainOfCommand != null) {
               UUID mbId = this.chainOfCommand.masterBuilderId(polity.id());
               if (mbId != null && mbId.equals(builder.getUniqueId())) {
                  budget += 2;
               }
            }

            if (this.politics != null) {
               budget = Math.max(1, (int)Math.round(budget * this.politics.buildSpeedMultiplier(polity.id())));
            }

            int cleared = 0;
            int logsCut = 0;
            int stoneCut = 0;
            Location lastEffectLoc = null;

            for (int x = task.minX() - 2; x <= task.maxX() + 2 && cleared < budget; x++) {
               for (int z = task.minZ() - 2; z <= task.maxZ() + 2 && cleared < budget; z++) {
                  if (this.canModifySiteColumn(world, x, z, -1L)) {
                     int topY = Math.min(world.getMaxHeight() - 1, Math.max(task.targetY() + 14, world.getHighestBlockYAt(x, z)));

                     for (int y = topY; y >= task.targetY() && cleared < budget; y--) {
                        Block b = world.getBlockAt(x, y, z);
                        Material m = b.getType();
                        if (!m.isAir()
                           && m != Material.WATER
                           && m != Material.LAVA
                           && !this.isProtectedPolityBlock(b)
                           && (
                              Tag.LOGS.isTagged(m)
                                 || Tag.LEAVES.isTagged(m)
                                 || Tag.SAPLINGS.isTagged(m)
                                 || isNaturalCover(m)
                                 || m.name().contains("BUSH")
                                 || m.name().contains("SNOW")
                           )) {
                           if (Tag.LOGS.isTagged(m)) {
                              logsCut++;
                           }

                           b.setType(Material.AIR, false);
                           cleared++;
                           lastEffectLoc = b.getLocation().add(0.5, 0.5, 0.5);
                        }
                     }
                  }
               }
            }

            for (int x = task.minX() - 1; x <= task.maxX() + 1 && cleared < budget; x++) {
               for (int z = task.minZ() - 1; z <= task.maxZ() + 1 && cleared < budget; z++) {
                  if (this.canModifySiteColumn(world, x, z, -1L)) {
                     int gy = naturalGroundY(world, x, z);
                     Block topBlk = world.getBlockAt(x, gy - 1, z);
                     if (topBlk.getType() != Material.WATER && topBlk.getType() != Material.LAVA) {
                        boolean inside = x >= task.minX() && x <= task.maxX() && z >= task.minZ() && z <= task.maxZ();
                        int colTarget = inside ? task.targetY() : Math.max(task.targetY() - 1, Math.min(task.targetY() + 1, gy));
                        if (gy > colTarget) {
                           for (int y = Math.min(world.getMaxHeight() - 1, gy + 1); y >= colTarget && cleared < budget; y--) {
                              Block b = world.getBlockAt(x, y, z);
                              Material m = b.getType();
                              if (!m.isAir()
                                 && m != Material.WATER
                                 && m != Material.LAVA
                                 && !this.isProtectedPolityBlock(b)
                                 && (isNaturalObstruction(m) || isNaturalCover(m))) {
                                 if (m == Material.STONE
                                    || m == Material.ANDESITE
                                    || m == Material.DIORITE
                                    || m == Material.GRANITE
                                    || m == Material.DEEPSLATE
                                    || m == Material.SANDSTONE) {
                                    stoneCut++;
                                 }

                                 b.setType(Material.AIR, false);
                                 cleared++;
                                 lastEffectLoc = b.getLocation().add(0.5, 0.5, 0.5);
                              }
                           }

                           if (world.getBlockAt(x, colTarget, z).getType().isAir()) {
                              Block crown = world.getBlockAt(x, colTarget - 1, z);
                              Material cm = crown.getType();
                              if (cm != Material.GRASS_BLOCK
                                 && cm != Material.SAND
                                 && cm != Material.RED_SAND
                                 && cm != Material.GRAVEL
                                 && cm != Material.CLAY
                                 && cm != Material.MUD
                                 && crown.isSolid()
                                 && isNaturalTerrain(cm)) {
                                 crown.setType(Material.GRASS_BLOCK, false);
                              }
                           }
                        } else if (needsLevelFill(gy, colTarget)) {
                           int fillTop = levelFillTop(colTarget);
                           if (this.liftEntitiesForFill(world, x, z, colTarget)) {
                              continue;
                           }

                           for (int fillY = Math.max(world.getMinHeight() + 1, gy); fillY <= fillTop && cleared < budget; fillY++) {
                              Block fb = world.getBlockAt(x, fillY, z);
                              Material fm = fb.getType();
                              if (fm.isAir() || !fm.isSolid()) {
                                 if (this.isFillBlockOccupied(world, x, fillY, z)) {
                                    continue;
                                 }

                                 fb.setType(levelFillMaterial(fillY, fillTop, topBlk.getType()), false);
                                 cleared++;
                                 lastEffectLoc = fb.getLocation().add(0.5, 0.5, 0.5);
                              }
                           }
                        }
                     }
                  }
               }
            }

            if (logsCut >= 2) {
               try {
                  this.settlements.deposit(polity, "wood", logsCut / 2);
                  this.store.logEvent(polity.id(), "HARVEST", "wood@" + task.centerX() + "," + task.targetY() + "," + task.centerZ() + " cut=" + logsCut);
               } catch (SQLException var33) {
               }
            }

            if (stoneCut >= 2) {
               try {
                  this.settlements.deposit(polity, "stone", Math.max(1, stoneCut / 3));
                  this.store.logEvent(polity.id(), "HARVEST", "stone@" + task.centerX() + "," + task.targetY() + "," + task.centerZ() + " cut=" + stoneCut);
               } catch (SQLException var32) {
               }
            }

            if (cleared > 0) {
               this.clearTaskProgressAt.put(polity.id(), now);
            }

            if (lastEffectLoc != null) {
               face(builder, lastEffectLoc);
               builder.swingMainHand();
               world.spawnParticle(
                  Particle.BLOCK, lastEffectLoc, 6, 0.25, 0.25, 0.25, (logsCut > 0 ? Material.OAK_LOG : Material.DIRT).createBlockData()
               );
               world.playSound(lastEffectLoc, logsCut > 0 ? Sound.BLOCK_WOOD_BREAK : Sound.BLOCK_GRASS_BREAK, 0.55F, 1.0F);
            }

            if (cleared == 0 && !this.hasClearWork(world, task)) {
               this.raiseEntitiesInPlot(world, task);
               this.finishClearTask(task, world, polity);
            }
         }
      }
   }

   private boolean hasClearWork(World world, ConstructionService.ClearPlotTask task) {
      for (int x = task.minX() - 2; x <= task.maxX() + 2; x++) {
         for (int z = task.minZ() - 2; z <= task.maxZ() + 2; z++) {
            if (this.canModifySiteColumn(world, x, z, -1L)) {
               int topY = Math.min(world.getMaxHeight() - 1, Math.max(task.targetY() + 14, world.getHighestBlockYAt(x, z)));

               for (int y = topY; y >= task.targetY(); y--) {
                  Block b = world.getBlockAt(x, y, z);
                  Material m = b.getType();
                  if (!m.isAir()
                     && m != Material.WATER
                     && m != Material.LAVA
                     && !this.isProtectedPolityBlock(b)
                     && (
                        Tag.LOGS.isTagged(m)
                           || Tag.LEAVES.isTagged(m)
                           || Tag.SAPLINGS.isTagged(m)
                           || isNaturalCover(m)
                           || m.name().contains("BUSH")
                           || m.name().contains("SNOW")
                     )) {
                     return true;
                  }
               }
            }
         }
      }

      for (int x = task.minX() - 1; x <= task.maxX() + 1; x++) {
         for (int z = task.minZ() - 1; z <= task.maxZ() + 1; z++) {
            if (this.canModifySiteColumn(world, x, z, -1L)) {
               int gy = naturalGroundY(world, x, z);
               Block topBlk = world.getBlockAt(x, gy - 1, z);
               if (topBlk.getType() != Material.WATER && topBlk.getType() != Material.LAVA) {
                  boolean inside = x >= task.minX() && x <= task.maxX() && z >= task.minZ() && z <= task.maxZ();
                  int colTarget = inside ? task.targetY() : Math.max(task.targetY() - 1, Math.min(task.targetY() + 1, gy));
                  if (gy > colTarget) {
                     for (int y = Math.min(world.getMaxHeight() - 1, gy + 1); y >= colTarget; y--) {
                        Block b = world.getBlockAt(x, y, z);
                        Material m = b.getType();
                        if (!m.isAir()
                           && m != Material.WATER
                           && m != Material.LAVA
                           && !this.isProtectedPolityBlock(b)
                           && (isNaturalObstruction(m) || isNaturalCover(m))) {
                           return true;
                        }
                     }
                  } else if (needsLevelFill(gy, colTarget)) {
                     for (int fillY = gy; fillY <= levelFillTop(colTarget); fillY++) {
                        Block fb = world.getBlockAt(x, fillY, z);
                        if (fb.getType().isAir() || !fb.getType().isSolid()) {
                           return true;
                        }
                     }
                  }
               }
            }
         }
      }

      return false;
   }

   private void finishClearTask(ConstructionService.ClearPlotTask task, World world, Polity polity) {
      this.activeClearTasks.remove(polity.id());
      this.clearTaskProgressAt.remove(polity.id());
      this.clearSpotCooldownUntil
         .computeIfAbsent(polity.id(), k -> new ConcurrentHashMap<>())
         .put(((long)task.centerX() << 32) | task.centerZ() & 4294967295L, System.currentTimeMillis() + 300000L);
      this.persistClearTasks();
      this.store
         .logEvent(
            polity.id(),
            "LAND_CLEAR_DONE",
            ("open-plot".equals(task.blueprint()) ? "Open plot" : BlueprintPlanner.displayName(task.blueprint()))
               + " cleared @"
               + task.centerX()
               + ","
               + task.centerZ()
         );
      if (!"open-plot".equals(task.blueprint())
         && shouldStartClearedBlueprint(
            task.blueprint(),
            this.residentCount(world, polity),
            this.settledBedCount(polity.id()),
            this.pendingBedCount(polity.id())
         )
         && this.isSiteClear(world, task.blueprint(), task.centerX(), task.centerZ(), task.facing())) {
         try {
            Location origin = new Location(world, task.centerX(), task.targetY(), task.centerZ());
            if (this.begin(polity, origin, task.blueprint(), task.facing()) != null) {
               this.newlyClearedRoadConnect.put(polity.id(), new int[]{task.centerX(), task.centerZ(), task.facing().ordinal()});
            }
         } catch (IllegalArgumentException | SQLException var31) {
         }
      }

      if (this.signBoard != null) {
         this.signBoard.refreshPolity(polity);
      }
   }

   private Villager findNearestBuilderAt(List<Villager> villagers, long polityId, Location target) {
      if (target == null) {
         return null;
      }

      Villager best = null;
      double bestDist = 2304.0;

      for (Villager v : villagers) {
         if (!v.isDead() && !v.isSleeping() && v.isAdult() && this.roles.hasRole(v, "builder", polityId)) {
            double dSq = v.getLocation().distanceSquared(target);
            if (dSq < bestDist) {
               bestDist = dSq;
               best = v;
            }
         }
      }

      return best;
   }

   private void scheduleEligibleRepairs() {
      long now = System.currentTimeMillis();
      List<RepairEntry> entries = new ArrayList<>(this.pendingRepairs.values());
      entries.sort(Comparator.comparingInt(RepairEntry::priority).reversed().thenComparingLong(RepairEntry::damagedAt));

      for (RepairEntry entry : entries) {
         if (now >= entry.cooldownUntil()) {
            World world = this.plugin.getServer().getWorld(entry.worldId());
            Polity polity = this.registry.byId(entry.polityId()).orElse(null);
            if (world != null
               && polity != null
               && world.isChunkLoaded(entry.x() >> 4, entry.z() >> 4)
               && this.activeJobs(polity.id()) < Math.max(4, this.plugin.getConfig().getInt("expansion.max-concurrent-jobs", 3) + 4)) {
               Block block = world.getBlockAt(entry.x(), entry.y(), entry.z());
               if (block.getType() == entry.material()) {
                  this.completeRepairEntry(entry);
               } else {
                  String resource = repairResource(entry.material());

                  try {
                     if (this.settlements.spend(polity, Map.of(resource, 1))) {
                        BuildJob repair = this.store
                           .createBuildJob(
                              polity.id(),
                              polity.worldId(),
                              "repair",
                              entry.kind(),
                              entry.x(),
                              entry.y(),
                              entry.z(),
                              List.of(new BlockTask(entry.x(), entry.y(), entry.z(), entry.material(), entry.blockData(), entry.kind(), null))
                           );
                        this.jobs.put(repair.id(), repair);
                        this.store.logEvent(polity.id(), "REPAIR_START", entry.kind().name() + " @" + entry.x() + "," + entry.y() + "," + entry.z());
                        this.completeRepairEntry(entry);
                     }
                  } catch (SQLException exception) {
                     this.plugin.getLogger().severe("Repair schedule failed: " + exception.getMessage());
                  }
               }
            }
         }
      }
   }

   private void completeRepairEntry(RepairEntry entry) {
      this.pendingRepairs.remove(entry.key());

      try {
         this.store.deleteRepair(entry.worldId(), entry.x(), entry.y(), entry.z());
      } catch (SQLException var3) {
      }
   }

   static String repairResource(Material material) {
      return repairResourceName(material.name());
   }

   static String repairResourceName(String name) {
      if (name.contains("COBBLESTONE") || name.contains("STONE") || name.contains("SANDSTONE") || name.contains("DEEPSLATE")) {
         return "stone";
      } else {
         return name.contains("IRON") ? "iron" : "wood";
      }
   }

   private Villager findBuilder(List<Villager> villagers, BuildJob job) {
      Villager bestBuilder = null;
      double bestBuilderDist = 4096.0;
      Villager fallback = null;
      double fallbackDist = 784.0;
      double sx = job.siteX() + 0.5;
      double sy = job.siteY();
      double sz = job.siteZ() + 0.5;

      for (Villager v : villagers) {
         if (!v.isDead() && !v.isSleeping() && v.isAdult() && this.roles.polityOf(v).isPresent() && this.roles.polityOf(v).getAsLong() == job.polityId()) {
            Location loc = v.getLocation();
            double dx = loc.getX() - sx;
            double dy = loc.getY() - sy;
            double dz = loc.getZ() - sz;
            double dSq = dx * dx + dy * dy + dz * dz;
            if (this.roles.hasRole(v, "builder", job.polityId())) {
               if (dSq < bestBuilderDist) {
                  bestBuilderDist = dSq;
                  bestBuilder = v;
               }
            } else if (dSq < fallbackDist) {
               fallbackDist = dSq;
               fallback = v;
            }
         }
      }

      return bestBuilder != null ? bestBuilder : fallback;
   }

   private static void face(Villager villager, Location target) {
      Vector dir = target.toVector().subtract(villager.getEyeLocation().toVector());
      float yaw = (float)Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
      float pitch = (float)Math.toDegrees(-Math.atan2(dir.getY(), Math.hypot(dir.getX(), dir.getZ())));
      villager.setRotation(yaw, pitch);
   }

   private void place(Block block, BlockTask task, Polity polity) {
      if (task.material() != Material.AIR && !task.material().isBlock()) {
         return;
      }

      this.clearBadWorkTargetsNear(block.getX(), block.getZ(), 12.0);
      if (task.kind() == StructureKind.ROAD) {
         Block above = block.getRelative(0, 1, 0);
         if (!above.getType().isAir() && above.isPassable() && !above.isLiquid()) {
            above.setType(Material.AIR, false);
         }
      }

      Material mat = task.material();
      boolean connectable = mat == Material.IRON_BARS
         || Tag.FENCES.isTagged(mat)
         || Tag.FENCE_GATES.isTagged(mat)
         || Tag.WALLS.isTagged(mat)
         || Tag.STAIRS.isTagged(mat);
      block.setType(mat, connectable);
      if (task.kind() == StructureKind.ROAD && RoadStandard.isDirtRoad(mat) && this.roadModernization != null) {
         this.roadModernization.register(polity.id(), block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
      }
      if (task.blockData() != null && !task.blockData().isBlank()) {
         try {
            if (block.getBlockData() instanceof Bed bed && task.blockData().contains("part=")) {
               for (String token : task.blockData().split(",")) {
                  String trimmed = token.trim();
                  if (trimmed.startsWith("part=")) {
                     bed.setPart(Part.valueOf(trimmed.substring("part=".length()).trim().toUpperCase()));
                  } else if (trimmed.startsWith("facing=")) {
                     bed.setFacing(BlockFace.valueOf(trimmed.substring("facing=".length()).trim().toUpperCase()));
                  }
               }

               block.setBlockData(bed, false);
            } else if (block.getBlockData() instanceof Door door && task.blockData().contains("half=")) {
               for (String token : task.blockData().split(",")) {
                  String trimmed = token.trim();
                  if (trimmed.startsWith("half=")) {
                     door.setHalf(trimmed.endsWith("upper") ? Half.TOP : Half.BOTTOM);
                  } else if (trimmed.startsWith("facing=")) {
                     door.setFacing(BlockFace.valueOf(trimmed.substring("facing=".length()).trim().toUpperCase()));
                  } else if (trimmed.startsWith("open=")) {
                     door.setOpen(Boolean.parseBoolean(trimmed.substring("open=".length()).trim()));
                  }
               }

               block.setBlockData(door, false);
               if (door.getHalf() == Half.BOTTOM) {
                  Block upper = block.getRelative(0, 1, 0);
                  if (upper.getType() != mat && upper.isPassable()) {
                     upper.setType(mat, false);
                     if (upper.getBlockData() instanceof Door upperDoor) {
                        upperDoor.setHalf(Half.TOP);
                        upperDoor.setFacing(door.getFacing());
                        upperDoor.setOpen(door.isOpen());
                        upperDoor.setHinge(door.getHinge());
                        upper.setBlockData(upperDoor, false);
                     }
                  }
               }
            } else if (block.getBlockData() instanceof WallSign ws && task.blockData().startsWith("facing=")) {
               String f = task.blockData().replace("facing=", "").trim().toUpperCase();
               ws.setFacing(BlockFace.valueOf(f));
               block.setBlockData(ws, false);
            } else if (block.getBlockData() instanceof Lantern l && task.blockData().contains("hanging=true")) {
               l.setHanging(true);
               block.setBlockData(l, false);
            } else {
               block.setBlockData(this.plugin.getServer().createBlockData(mat, "[" + task.blockData() + "]"), connectable);
            }
         } catch (IllegalArgumentException ignored) {
            try {
               block.setBlockData(this.plugin.getServer().createBlockData(task.blockData()), connectable);
            } catch (IllegalArgumentException var15) {
            }
         }
      }

      if (connectable) {
         refreshConnectableNeighbors(block);
      }

      if (mat.name().endsWith("_LOG") && block.getBlockData() instanceof Orientable orientable) {
         orientable.setAxis(Axis.Y);
         block.setBlockData(orientable, false);
      }

      if (mat.name().endsWith("_BANNER")) {
         this.heraldry.applyBannerBlock(block, polity);
      }
   }

   private static void refreshConnectableNeighbors(Block center) {
      BlockFace[] faces = new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
      World w = center.getWorld();

      for (BlockFace face : faces) {
         Block nb = center.getRelative(face);
         if (w.isChunkLoaded(nb.getX() >> 4, nb.getZ() >> 4)) {
            Material nm = nb.getType();
            if (nm == Material.IRON_BARS || Tag.FENCES.isTagged(nm) || Tag.WALLS.isTagged(nm)) {
               nb.getState().update(true, true);
            }
         }
      }

      center.getState().update(true, true);
   }

   private boolean canModifySiteColumn(World world, int x, int z, long currentFootprintId) {
      if (currentFootprintId != -1L) {
         return this.computeCanModifySiteColumn(world, x, z, currentFootprintId);
      }

      Map<Long, Boolean> worldCache = this.siteColumnChecks.computeIfAbsent(world.getUID(), ignored -> new HashMap<>());
      long key = (long)x << 32 ^ z & 4294967295L;
      Boolean cached = worldCache.get(key);
      if (cached != null) {
         return cached;
      }

      boolean result = this.computeCanModifySiteColumn(world, x, z, currentFootprintId);
      worldCache.put(key, result);
      return result;
   }

   private boolean computeCanModifySiteColumn(World world, int x, int z, long currentFootprintId) {
      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
         return false;
      }

      for (BuildFootprint fp : this.footprintsInWorld(world.getUID())) {
         if (fp.id() != currentFootprintId) {
            if (!fp.blueprint().equals("road-segment") && !fp.blueprint().equals("paved-road")) {
               if (fp.containsXZ(x, z, 1)) {
                  return false;
               }
            } else if (fp.containsXZ(x, z, 0)) {
               return false;
            }
         }
      }

      if (this.vanilla == null
         || !this.vanilla.overlapsHomeOrDoorway(world.getUID(), x, z, x, z, 1) && !this.vanilla.hasVanillaStructureBlocksColumn(world, x, z)) {
         try {
            for (StructureBlock sb : this.store.structuresInChunk(world.getUID(), x >> 4, z >> 4)) {
               if (sb.x() == x && sb.z() == z) {
                  return false;
               }
            }

            return true;
         } catch (SQLException ignored) {
            return false;
         }
      } else {
         return false;
      }
   }

   private void prepareSite(World world, String blueprint, int centerX, int baseY, int centerZ, BlockFace facing, long currentFootprintId, int[] dynamicBounds) {
      if (!blueprint.equals("road-segment")
         && !blueprint.equals("paved-road")
         && !blueprint.equals("border-post")
         && !blueprint.equals("palisade")
         && !blueprint.equals("stone-wall")) {
         int[] half = BlueprintPlanner.footprintHalfExtents(blueprint, facing);
         int minX = dynamicBounds != null ? dynamicBounds[0] : centerX - half[0];
         int minZ = dynamicBounds != null ? dynamicBounds[1] : centerZ - half[1];
         int maxX = dynamicBounds != null ? dynamicBounds[2] : centerX + half[0];
         int maxZ = dynamicBounds != null ? dynamicBounds[3] : centerZ + half[1];
         int topClearY = Math.min(world.getMaxHeight() - 1, baseY + 14);
         boolean isBridgeOrSpan = blueprint.equals("timber-bridge")
            || blueprint.equals("stone-bridge")
            || blueprint.equals("sky-bridge")
            || blueprint.equals("viewing-platform")
            || blueprint.equals("dock-pier")
            || blueprint.equals("fisher-hut")
            || blueprint.equals("aqueduct");
         boolean clearUnderDeck = blueprint.equals("timber-bridge")
            || blueprint.equals("stone-bridge")
            || blueprint.equals("sky-bridge")
            || blueprint.equals("viewing-platform")
            || blueprint.equals("aqueduct");
         boolean isStair = blueprint.equals("mountain-stair");
         boolean isAqueduct = blueprint.equals("aqueduct");
         int padMinX = minX - 2;
         int padMaxX = maxX + 2;
         int padMinZ = minZ - 2;
         int padMaxZ = maxZ + 2;
         int spanHalfX = Math.max(half[0], (maxX - minX) / 2);
         int spanHalfZ = Math.max(half[1], (maxZ - minZ) / 2);

         for (int x = padMinX; x <= padMaxX; x++) {
            for (int z = padMinZ; z <= padMaxZ; z++) {
               if (this.canModifySiteColumn(world, x, z, currentFootprintId)) {
                  boolean insideFootprint = x >= minX && x <= maxX && z >= minZ && z <= maxZ;
                  boolean insideApron = x >= minX - 1 && x <= maxX + 1 && z >= minZ - 1 && z <= maxZ + 1;
                  if (!isStair && !isAqueduct) {
                     int cutFloorY = insideApron ? baseY : baseY + 1;

                     for (int y = cutFloorY; y <= topClearY; y++) {
                        Block b = world.getBlockAt(x, y, z);
                        Material m = b.getType();
                        if (!m.isAir()
                           && m != Material.WATER
                           && m != Material.LAVA
                           && !this.isProtectedPolityBlock(b)
                           && (this.vanilla == null || !this.vanilla.homeNear(b.getLocation(), 2).isPresent())
                           && (isNaturalObstruction(m) || isNaturalCover(m) || m == Material.SCAFFOLDING)) {
                           b.setType(Material.AIR, false);
                        }
                     }
                  }

                  if (clearUnderDeck && insideFootprint) {
                     boolean midSpan = blueprint.equals("viewing-platform")
                        || (
                           facing != BlockFace.EAST && facing != BlockFace.WEST
                              ? Math.abs(z - centerZ) <= Math.max(1, spanHalfZ - 2)
                              : Math.abs(x - centerX) <= Math.max(1, spanHalfX - 2)
                        );
                     if (midSpan) {
                        int underStart = Math.max(world.getMinHeight() + 2, baseY - 3);
                        int underEnd = isAqueduct ? baseY + 3 : baseY;

                        for (int y = underStart; y < underEnd; y++) {
                           Block b = world.getBlockAt(x, y, z);
                           Material m = b.getType();
                           if (!m.isAir()
                              && m != Material.WATER
                              && m != Material.LAVA
                              && !this.isProtectedPolityBlock(b)
                              && (this.vanilla == null || !this.vanilla.homeNear(b.getLocation(), 2).isPresent())
                              && (isNaturalObstruction(m) || isNaturalCover(m))) {
                              b.setType(Material.AIR, false);
                           }
                        }
                     }
                  }

                  if (!isBridgeOrSpan && !isStair && !blueprint.equals("farm-plot") && insideApron && !insideFootprint) {
                     int gy = naturalGroundY(world, x, z);
                     if (gy < baseY) {
                        Block topCheck = world.getBlockAt(x, gy, z);
                        if (topCheck.getType() != Material.WATER && topCheck.getType() != Material.LAVA) {
                           if (this.liftEntitiesForFill(world, x, z, baseY)) {
                              continue;
                           }

                           for (int fillY = Math.max(world.getMinHeight() + 1, gy - 1); fillY <= baseY - 1; fillY++) {
                              Block fb = world.getBlockAt(x, fillY, z);
                              Material fm = fb.getType();
                              if (fm.isAir() || !fm.isSolid()) {
                                 if (this.isFillBlockOccupied(world, x, fillY, z)) {
                                    continue;
                                 }

                                 fb.setType(fillY == baseY - 1 ? Material.COBBLESTONE : Material.DIRT, false);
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

   private boolean isProtectedPolityBlock(Block block) {
      Material mat = block.getType();
      return mat == Material.CHEST
         || mat == Material.BARREL
         || mat == Material.TRAPPED_CHEST
         || Tag.BEDS.isTagged(mat)
         || Tag.ALL_SIGNS.isTagged(mat)
         || mat == Material.BELL
         || mat == Material.LECTERN;
   }

   private static boolean isNaturalObstruction(Material m) {
      if (m.isAir() || m == Material.WATER || m == Material.LAVA) {
         return false;
      } else if (isNaturalTerrain(m)) {
         return true;
      } else if (Tag.LEAVES.isTagged(m) || Tag.LOGS.isTagged(m)) {
         return true;
      } else if (!Tag.FLOWERS.isTagged(m) && !Tag.SAPLINGS.isTagged(m) && !Tag.CROPS.isTagged(m)) {
         String name = m.name();
         return name.contains("GRASS")
            || name.contains("FERN")
            || name.contains("VINE")
            || name.contains("BUSH")
            || name.contains("MUSHROOM")
            || name.contains("SNOW")
            || m == Material.MOSS_BLOCK
            || m == Material.MOSS_CARPET
            || m == Material.CLAY
            || m == Material.ICE
            || m == Material.PACKED_ICE;
      } else {
         return true;
      }
   }

   public record ClearPlotTask(
      long polityId,
      UUID worldId,
      String blueprint,
      BlockFace facing,
      int centerX,
      int targetY,
      int centerZ,
      int minX,
      int minZ,
      int maxX,
      int maxZ,
      long createdAt
   ) {
   }
}
