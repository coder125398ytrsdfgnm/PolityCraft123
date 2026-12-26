package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Faction;
import dev.politycraft.model.FactionState;
import dev.politycraft.model.Government;
import dev.politycraft.model.Heraldry;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.SettlementState;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.ChunkSnapshot;
import org.bukkit.World;
import org.bukkit.block.Bell;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;

public final class VillageSimulation {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final SettlementLedger settlements;
   private final StorageService storage;
   private final RelationsLedger relations;
   private final LeadershipLedger leadership;
   private final RoleService roles;
   private final RoleAllocator roleAllocator;
   private final ConstructionService construction;
   private final ExpansionService expansion;
   private final PoliticsService politics;
   private final TradeRouteService tradeRoutes;
   private final WarfareService warfare;
   private final CrimeResponse crimeResponse;
   private final ChunkTicketManager tickets;
   private final SignBoardService signBoard;
   private EconomyService economy;
   private MigrationService migration;
   private VanillaVillageScanner vanillaScanner;
   private VillageSaveService villageSaves;
   private ChainOfCommandService chainOfCommand;
   private final Map<Long, Integer> homeScanCounters = new ConcurrentHashMap<>();
   private final Map<Long, Integer> popCycleCounters = new ConcurrentHashMap<>();
   private final Map<Long, Integer> lastRecordedPop = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastFloodRepairAt = new ConcurrentHashMap<>();
   private final Map<Long, Integer> highestMilestoneLogged = new ConcurrentHashMap<>();
   private final Set<Long> famineLatched = ConcurrentHashMap.newKeySet();
   private final Set<Long> heavyTaxLogged = ConcurrentHashMap.newKeySet();
   private final Set<Long> prosperityLogged = ConcurrentHashMap.newKeySet();
   private int cycleCount;

   public VillageSimulation(
      JavaPlugin plugin,
      PolityStore store,
      PolityRegistry registry,
      SettlementLedger settlements,
      StorageService storage,
      RelationsLedger relations,
      LeadershipLedger leadership,
      RoleService roles,
      RoleAllocator roleAllocator,
      ConstructionService construction,
      ExpansionService expansion,
      PoliticsService politics,
      TradeRouteService tradeRoutes,
      WarfareService warfare,
      CrimeResponse crimeResponse,
      ChunkTicketManager tickets,
      SignBoardService signBoard
   ) {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.settlements = settlements;
      this.storage = storage;
      this.relations = relations;
      this.leadership = leadership;
      this.roles = roles;
      this.roleAllocator = roleAllocator;
      this.construction = construction;
      this.expansion = expansion;
      this.politics = politics;
      this.tradeRoutes = tradeRoutes;
      this.warfare = warfare;
      this.crimeResponse = crimeResponse;
      this.tickets = tickets;
      this.signBoard = signBoard;
   }

   private MarketService market;
   private IndustryService industry;

   public void setMarket(MarketService market) {
      this.market = market;
   }

   public void setIndustry(IndustryService industry) {
      this.industry = industry;
   }

   public void setEconomyAndMigration(EconomyService economy, MigrationService migration) {
      this.economy = economy;
      this.migration = migration;
   }

   public void setVanillaScanner(VanillaVillageScanner vanillaScanner) {
      this.vanillaScanner = vanillaScanner;
   }

   public void setVillageSaves(VillageSaveService villageSaves) {
      this.villageSaves = villageSaves;
   }

   public void setChainOfCommand(ChainOfCommandService chainOfCommand) {
      this.chainOfCommand = chainOfCommand;
   }

   public void runEconomyTick() {
      for (Polity polity : this.registry.all()) {
         if (!this.politics.isRuined(polity.id())) {
            World world = this.plugin.getServer().getWorld(polity.worldId());
            if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
               this.storage.syncPolity(polity);
               this.signBoard.refreshPolity(polity);
            }
         }
      }
   }

   public void runCycle() {
      if (this.cycleCount++ % 3 == 0) {
         this.discoverLoadedBellSites();
      }

      this.relations.evaluateTreaties(this.registry.all(), System.currentTimeMillis());

      Map<UUID, Map<Long, List<Villager>>> villagersByWorld = new HashMap<>();
      Map<UUID, Map<Long, List<IronGolem>>> golemsByWorld = new HashMap<>();

      for (Polity polity : this.registry.all()) {
         World world = this.plugin.getServer().getWorld(polity.worldId());
         if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ()) && this.politics.isRuined(polity.id())) {
            this.politics.tickComeback(polity, world);
         } else if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
            long nowMs = System.currentTimeMillis();
            if (nowMs - this.lastFloodRepairAt.getOrDefault(polity.id(), 0L) >= 60000L) {
               this.lastFloodRepairAt.put(polity.id(), nowMs);
               int reclaimed = this.construction.repairSettlementFlooding(polity, world);
               if (reclaimed > 0) {
                  this.store.logEvent(polity.id(), "FLOOD_RECLAIMED", reclaimed + " water blocks");
               }

               int hydrated = this.construction.hydrateDryFarms(polity, world);
               if (hydrated > 0) {
                  this.store.logEvent(polity.id(), "FARM_HYDRATED", hydrated + " dry farmland watered");
               }
            }

            Map<Long, List<Villager>> vMap = villagersByWorld.computeIfAbsent(world.getUID(), k -> {
               Map<Long, List<Villager>> m = new HashMap<>();

               for (Villager v : world.getEntitiesByClass(Villager.class)) {
                  if (!v.isDead()) {
                     Optional<Polity> inside = this.registry.at(v.getLocation());
                     if (inside.isPresent()) {
                        m.computeIfAbsent(inside.get().id(), id -> new ArrayList<>()).add(v);
                     } else {
                        this.roles.polityOf(v).ifPresent(pid -> this.registry.byId(pid).ifPresent(p -> {
                           if (p.worldId().equals(world.getUID()) && this.registry.near(v.getLocation(), 12).filter(p::equals).isPresent()) {
                              m.computeIfAbsent(pid, id -> new ArrayList<>()).add(v);
                           }
                        }));
                     }
                  }
               }

               return m;
            });
            Map<Long, List<IronGolem>> gMap = golemsByWorld.computeIfAbsent(world.getUID(), k -> {
               Map<Long, List<IronGolem>> m = new HashMap<>();

               for (IronGolem g : world.getEntitiesByClass(IronGolem.class)) {
                  if (!g.isDead()) {
                     this.roles.polityOf(g).ifPresent(pid -> m.computeIfAbsent(pid, id -> new ArrayList<>()).add(g));
                  }
               }

               return m;
            });
            this.runPolityCycle(polity, world, vMap.getOrDefault(polity.id(), List.of()), gMap.getOrDefault(polity.id(), List.of()));
         }
      }

      if (this.villageSaves != null && this.cycleCount % 5 == 0) {
         this.villageSaves.saveAll();
      }

      if (this.cycleCount % 15 == 0) {
         Set<Long> livePolityIds = new HashSet<>();

         for (Polity polity : this.registry.all()) {
            livePolityIds.add(polity.id());
         }

         this.homeScanCounters.keySet().retainAll(livePolityIds);
         this.popCycleCounters.keySet().retainAll(livePolityIds);
         this.lastRecordedPop.keySet().retainAll(livePolityIds);
         this.lastFloodRepairAt.keySet().retainAll(livePolityIds);
         this.highestMilestoneLogged.keySet().retainAll(livePolityIds);
         this.famineLatched.retainAll(livePolityIds);
         this.heavyTaxLogged.retainAll(livePolityIds);
         this.prosperityLogged.retainAll(livePolityIds);
      }
   }

   public void discoverLoadedBellSites() {
      if (!this.plugin.getConfig().getBoolean("territory.founding-enabled", true)) {
         return;
      }

      int gap = Math.max(1, this.plugin.getConfig().getInt("territory.min-founding-gap-chunks", 3));
      int ruinedGap = Math.max(4, gap + 1);

      for (World world : this.plugin.getServer().getWorlds()) {
         UUID wid = world.getUID();

         for (Chunk chunk : world.getLoadedChunks()) {
            int cx = chunk.getX();
            int cz = chunk.getZ();
            if (!this.registry.isClaimed(wid, cx, cz) && !this.registry.touchesWorld(wid, cx, cz, gap) && !this.isNearRuinedPolity(wid, cx, cz, ruinedGap)) {
               for (BlockState state : chunk.getTileEntities()) {
                  if (state instanceof Bell bell) {
                     this.foundPolity(world, bell.getLocation());
                     break;
                  }
               }
            }
         }
      }
   }

   private boolean claimAreaAvailable(UUID worldId, int centerCx, int centerCz, int radius, int gap) {
      int reach = radius + gap;

      for (int dx = -reach; dx <= reach; dx++) {
         for (int dz = -reach; dz <= reach; dz++) {
            if (this.registry.isClaimed(worldId, centerCx + dx, centerCz + dz)) {
               return false;
            }
         }
      }

      return true;
   }

   private boolean isNearRuinedPolity(UUID worldId, int cx, int cz, int radiusChunks) {
      for (Polity p : this.registry.all()) {
         if (p.worldId().equals(worldId)
            && this.politics.isRuined(p.id())
            && Math.abs(p.centerChunkX() - cx) <= radiusChunks
            && Math.abs(p.centerChunkZ() - cz) <= radiusChunks) {
            return true;
         }
      }

      return false;
   }

   private void foundPolity(World world, Location bell) {
      int initialRadius = Math.max(1, Math.min(3, this.plugin.getConfig().getInt("territory.initial-radius-chunks", 2)));
      int foundingGap = Math.max(1, this.plugin.getConfig().getInt("territory.min-founding-gap-chunks", 3));
      int[] civicCenter = this.civicCenterChunk(world, bell);
      int cx = civicCenter[0];
      int cz = civicCenter[1];
      if (!this.claimAreaAvailable(world.getUID(), cx, cz, initialRadius, foundingGap)) {
         cx = bell.getBlockX() >> 4;
         cz = bell.getBlockZ() >> 4;
         if (!this.claimAreaAvailable(world.getUID(), cx, cz, initialRadius, foundingGap)) {
            return;
         }
      }

      long termMillis = Math.max(120L, this.plugin.getConfig().getLong("politics.term-seconds", 7200L)) * 1000L;
      String stamped = this.villageSaves != null ? this.villageSaves.readBellName(bell) : null;
      String name = stamped != null && this.registry.named(stamped).isEmpty() ? stamped : this.pickName(world, cx, cz);
      long seed = (long)world.getName().hashCode() << 32 ^ (long)cx << 16 ^ cz;
      Heraldry heraldry = Heraldry.generateUnique(seed, this.registry.existingHeraldrySignatures(world.getUID()));

      try {
         Polity polity = this.store.create(name, world.getUID(), cx, cz, initialRadius, UUID.randomUUID(), heraldry, termMillis);
         this.registry.add(polity);

         for (int dx = -initialRadius; dx <= initialRadius; dx++) {
            for (int dz = -initialRadius; dz <= initialRadius; dz++) {
               if (!this.registry.isClaimed(world.getUID(), cx + dx, cz + dz)) {
                  this.registry.loadClaim(world.getUID(), cx + dx, cz + dz, polity.id(), dx == 0 && dz == 0);
               }
            }
         }

         int bellCx = bell.getBlockX() >> 4;
         int bellCz = bell.getBlockZ() >> 4;
         if (!this.registry.isClaimed(world.getUID(), bellCx, bellCz)) {
            this.registry.loadClaim(world.getUID(), bellCx, bellCz, polity.id(), false);

            try {
               this.store.saveChunkClaim(world.getUID(), bellCx, bellCz, polity.id(), false, System.currentTimeMillis(), null);
            } catch (SQLException exception) {
               this.plugin.getLogger().warning("Could not save bell claim: " + exception.getMessage());
            }
         }

         long now = System.currentTimeMillis();
         this.settlements.replace(SettlementState.initial(polity.id(), now, termMillis));
         UUID seedLeaderId = UUID.randomUUID();
         this.leadership
            .change(
               polity,
               seedLeaderId,
               NameCatalog.pickLeaderName("Leader", seedLeaderId),
               Faction.CIVIC_COUNCIL,
               now,
               now + termMillis,
               RulerTrait.rollTraits(seed, Faction.CIVIC_COUNCIL)
            );
         List<Villager> residents = this.residentsOf(world, polity);
         Map<RoleType, Integer> initialRoles = this.roleAllocator.rebalance(polity, world, residents, false, true);
         if (!residents.isEmpty()) {
            this.politics.forceElection(polity, world, residents, initialRoles, false, "INITIAL_TERM");
         }

         world.getNearbyEntities(bell, 48.0, 20.0, 48.0)
            .stream()
            .filter(IronGolem.class::isInstance)
            .map(IronGolem.class::cast)
            .filter(golem -> this.roles.polityOf(golem).isEmpty())
            .forEach(golem -> this.roles.assign(golem, RoleType.GUARD, polity.id()));
         if (this.vanillaScanner != null) {
            this.vanillaScanner.scanAndAssign(polity, world, residents, this.leadership.get(polity).leaderId(), true);
         }

         this.construction.installStandard(polity, bell);
         this.paintFoundingPlaza(world, bell);

         for (Polity other : this.registry.all()) {
            if (other.id() != polity.id() && other.worldId().equals(polity.worldId())) {
               this.relations.ensureNeutral(polity.id(), other.id());
            }
         }

         this.tickets.rebalance();
         this.store.logEvent(polity.id(), "FOUNDED", name + "@" + cx + "," + cz);
         world.playSound(bell, Sound.BLOCK_BELL_USE, 1.2F, 1.0F);
         this.politics.notifyFounded(polity, world, bell);
         this.expansion.evaluate(polity, world, residents.size(), this.politics.getFactions(polity.id()));
         this.recordPopulationStats(polity, world, residents, 0, true);
         if (this.villageSaves != null) {
            this.villageSaves.stampBellLocation(bell, polity.name());
            this.villageSaves.saveAll();
         }

         this.signBoard.refreshPolity(polity);
      } catch (SQLException exception) {
         this.plugin.getLogger().severe("Could not found polity at " + cx + "," + cz + ": " + exception.getMessage());
      }
   }

   /**
    * Founding centre = the densest cluster of village beds around the bell, so the town grows
    * around where people actually live instead of wherever the bell happens to sit (e.g. in a ravine).
    */
   private int[] civicCenterChunk(World world, Location bell) {
      int bellCx = bell.getBlockX() >> 4;
      int bellCz = bell.getBlockZ() >> 4;
      double sumX = 0.0;
      double sumZ = 0.0;
      int count = 0;
      int radius = 3;
      int worldMin = world.getMinHeight() + 1;
      int worldMax = world.getMaxHeight() - 2;

      for (int cx = bellCx - radius; cx <= bellCx + radius; cx++) {
         for (int cz = bellCz - radius; cz <= bellCz + radius; cz++) {
            if (world.isChunkLoaded(cx, cz)) {
               ChunkSnapshot snap = world.getChunkAt(cx, cz).getChunkSnapshot(true, false, false);

               for (int lx = 0; lx < 16; lx++) {
                  for (int lz = 0; lz < 16; lz++) {
                     int top = Math.min(worldMax, snap.getHighestBlockYAt(lx, lz) + 1);
                     int bottom = Math.max(worldMin, top - 18);

                     for (int y = bottom; y <= top; y++) {
                        Material type = snap.getBlockType(lx, y, lz);

                        if (type.name().endsWith("_BED")) {
                           sumX += cx * 16 + lx;
                           sumZ += cz * 16 + lz;
                           count++;
                        }
                     }
                  }
               }
            }
         }
      }

      if (count < 4) {
         return new int[]{bellCx, bellCz};
      }

      int tcx = (int)Math.floor(sumX / count / 16.0);
      int tcz = (int)Math.floor(sumZ / count / 16.0);
      return Math.abs(tcx - bellCx) <= 4 && Math.abs(tcz - bellCz) <= 4 ? new int[]{tcx, tcz} : new int[]{bellCx, bellCz};
   }

   private void paintFoundingPlaza(World world, Location bell) {
      int bx = bell.getBlockX();
      int bz = bell.getBlockZ();

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            if (Math.abs(dx) == 2 && Math.abs(dz) == 2) {
               continue;
            }

            int x = bx + dx;
            int z = bz + dz;
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
               continue;
            }

            int gy = ConstructionService.naturalGroundY(world, x, z);
            if (gy > bell.getBlockY() + 5) {
               continue;
            }

            if (world.getBlockAt(x, gy, z).getType() == Material.WATER) {
               continue;
            }

            Block ground = world.getBlockAt(x, gy - 1, z);
            Material g = ground.getType();
            boolean naturalGround = g == Material.GRASS_BLOCK
               || g == Material.DIRT
               || g == Material.COARSE_DIRT
               || g == Material.PODZOL
               || g == Material.ROOTED_DIRT
               || g == Material.MYCELIUM
               || g == Material.SAND
               || g == Material.RED_SAND
               || g == Material.STONE
               || g == Material.GRAVEL
               || g == Material.SNOW_BLOCK;
            if (naturalGround) {
               int plazaTop = bell.getBlockY() - 1;
               if (gy - 1 > plazaTop || plazaTop - (gy - 1) > 5) {
                  continue;
               }

               boolean clear = true;

               for (int fy = gy; fy < plazaTop; fy++) {
                  Material fm = world.getBlockAt(x, fy, z).getType();

                  if (!fm.isAir() && fm != Material.SHORT_GRASS && fm != Material.TALL_GRASS && fm != Material.FERN && fm != Material.LARGE_FERN && fm != Material.DANDELION && fm != Material.POPPY && fm != Material.SNOW) {
                     clear = false;
                     break;
                  }
               }

               if (!clear) {
                  continue;
               }

               for (int fy = gy - 1; fy < plazaTop; fy++) {
                  world.getBlockAt(x, fy, z).setType(Material.DIRT, false);
               }

               ground = world.getBlockAt(x, plazaTop, z);
               ground.setType(Material.DIRT_PATH, false);

               for (int dy = 1; dy <= 2; dy++) {
                  Block above = world.getBlockAt(x, ground.getY() + dy, z);
                  Material am = above.getType();
                  if (am == Material.SHORT_GRASS
                     || am == Material.TALL_GRASS
                     || am == Material.FERN
                     || am == Material.LARGE_FERN
                     || am == Material.DANDELION
                     || am == Material.POPPY
                     || am == Material.SNOW) {
                     above.setType(Material.AIR, false);
                  }
               }
            }
         }
      }
   }

   private void runPolityCycle(Polity polity, World world, List<Villager> residents, List<IronGolem> polityGolems) {
      if (!this.politics.isRuined(polity.id())) {
         boolean atWar = this.warfare.isAtWarAny(polity.id());
         FactionState factionState = this.politics.getFactions(polity.id());
         Map<RoleType, Integer> roleCounts = this.roleAllocator.rebalance(polity, world, residents, atWar, factionState.tradeOpen());
         SettlementState current = this.settlements.get(polity);
         int divisor = Math.max(2, this.plugin.getConfig().getInt("economy.food-per-resident-divisor", 5));
         int adultCount = 0;

         for (Villager rv : residents) {
            if (rv.isAdult()) {
               adultCount++;
            }
         }

         int childCount = residents.size() - adultCount;
         int eaters = Math.max(0, adultCount + childCount / 2);
         int rawFoodNeed = residents.isEmpty() ? 0 : Math.max(1, eaters / divisor);
         int windmillTier = this.construction.buildingTier(polity.id(), "windmill");
         int granaryMillTier = this.construction.buildingTier(polity.id(), "granary-mill");
         int bakeryTier = this.construction.buildingTier(polity.id(), "bakery");
         int preservationReduction = (windmillTier > 0 || granaryMillTier > 0) && bakeryTier > 0 ? (windmillTier > 0 && granaryMillTier > 0 ? 2 : 1) : 0;
         PoliticsService.RulerDecree activeDecree = this.politics.activeDecree(polity.id());
         int rationCut = activeDecree == PoliticsService.RulerDecree.GRAIN_RATION && rawFoodNeed > 1 ? 1 : 0;
         int foodNeed = residents.isEmpty() ? 0 : Math.max(1, rawFoodNeed - preservationReduction - rationCut);
         int millCovered = 0;
         if (!residents.isEmpty() && this.economy != null) {
            MillService mill = this.economy.mill();
            if (mill != null) {
               millCovered = consumeMillUnits(mill, polity, foodNeed);
            }
         }

         int settlementFoodNeed = Math.max(0, foodNeed - millCovered);
         int food = current.food();
         int stability = current.stability();
         int unrest = current.unrest();
         int approval = current.approval();
         boolean newTownGrace = System.currentTimeMillis() - polity.createdAt() < 300000L;
         boolean foodShortfall = false;
         boolean foodChecked = false;
         if (residents.isEmpty()) {
            stability--;
            unrest++;
         } else if (!newTownGrace && food >= settlementFoodNeed) {
            food -= settlementFoodNeed;
            stability += current.government() == Government.MERCHANT_GUILD ? 3 : 2;
            unrest -= 4;
            foodChecked = true;
            if (!atWar && stability < 72 && unrest <= 30) {
               stability++;
               unrest--;
            }
         } else if (!newTownGrace) {
            food = 0;
            stability -= 2;
            unrest += 3;
            foodShortfall = true;
            foodChecked = true;
         }

         if (roleCounts.getOrDefault(RoleType.MAGISTRATE, 0) > 0) {
            stability++;
            unrest -= 2;
         }

         int tavernTier = this.construction.buildingTier(polity.id(), "tavern-inn");
         int chapelTier = this.construction.buildingTier(polity.id(), "chapel");
         int courtTier = this.construction.buildingTier(polity.id(), "courthouse");
         int officeTier = this.construction.buildingTier(polity.id(), "magistrate-office");
         int wellTier = this.construction.buildingTier(polity.id(), "well-fountain");
         int archiveTier = Math.max(this.construction.buildingTier(polity.id(), "library"), this.construction.buildingTier(polity.id(), "archive-hall"));
         int apiaryTier = this.construction.buildingTier(polity.id(), "apiary-garden");
         int platformTier = this.construction.buildingTier(polity.id(), "viewing-platform");
         int clockTowerTier = this.construction.buildingTier(polity.id(), "clock-tower");
         if (tavernTier > 0) {
            stability += tavernTier;
            unrest -= tavernTier * 2;
         }

         if (chapelTier > 0) {
            stability += chapelTier;
            unrest -= chapelTier * 2;
         }

         if (courtTier > 0 || officeTier > 0) {
            stability += Math.max(courtTier, officeTier);
            unrest -= Math.max(courtTier, officeTier);
         }

         if (archiveTier > 0 && unrest > 8) {
            unrest--;
         }

         if (wellTier > 0) {
            stability++;
         }

         if (apiaryTier > 0 && stability < 88) {
            stability++;
         }

         if (platformTier > 0 && stability < 88) {
            stability++;
         }

         if (clockTowerTier > 0 && stability < 88) {
            stability++;
         }

         if (current.taxRate() >= 18) {
            unrest += 2;
            stability--;
         }

         if (current.government() == Government.THEOCRACY) {
            stability++;
            unrest--;
            if (chapelTier > 0 || this.construction.hasBlueprint(polity.id(), "cathedral")) {
               stability++;
               unrest -= 2;
            }
         } else if (current.government() == Government.REPUBLIC && current.approval() >= 50) {
            stability++;
         } else if (current.government() == Government.FEUDAL_BARONY && this.construction.buildingTier(polity.id(), "watchtower") > 0) {
            stability++;
         }

         if (this.construction.hasBlueprint(polity.id(), "cathedral")) {
            stability += current.government() != Government.MONARCHY && current.government() != Government.THEOCRACY ? 2 : 3;
            unrest -= 3;
         }

         if (this.construction.hasBlueprint(polity.id(), "grand-library")) {
            stability++;
            unrest--;
            if (current.taxRate() <= 12 && approval < 88) {
               approval++;
            }
         }

         if (this.construction.hasBlueprint(polity.id(), "war-hq") && (atWar || unrest >= 40)) {
            stability++;
            unrest--;
         }

         if (this.construction.hasBlueprint(polity.id(), "builders-hq") && !this.construction.activeJobsFor(polity.id()).isEmpty()) {
            stability++;
         }

         int prestige = this.politics.leaderPrestigeBonus(polity.id());
         if (prestige > 0 && !this.politics.isRioting(polity.id()) && !this.politics.isProtesting(polity.id())) {
            if (stability < 90) {
               stability += Math.min(2, prestige);
            }

            if (approval < 80) {
               approval++;
            }
         }

         switch (activeDecree) {
            case GRAIN_RATION:
               if (approval > 15 && !newTownGrace) {
                  approval--;
               }
               break;
            case WAR_TAX:
               unrest++;
               if (approval > 10) {
                  approval--;
               }
               break;
            case FREE_TRADE_CHARTER:
               if (approval < 92 && this.tradeRoutes.routesFor(polity.id()).size() > 0) {
                  approval++;
               }
               break;
            case MARTIAL_LAW:
               stability++;
               unrest--;
               if (approval > 12) {
                  approval--;
               }
               break;
            case EMERGENCY_DRAFT:
               unrest++;
         }

         if (atWar) {
            stability -= 3;
            unrest += 4;
         }

         if (this.chainOfCommand != null && this.politics.isRioting(polity.id())) {
            this.chainOfCommand.onRiotPulse(polity.id());
         }

         if (this.vanillaScanner != null && this.homeScanCounters.merge(polity.id(), 1, Integer::sum) % 4 == 1) {
            this.vanillaScanner.scanAndAssign(polity, world, residents, this.leadership.get(polity).leaderId(), false);
         }

         SettlementState updated = new SettlementState(
            polity.id(),
            current.wood(),
            food,
            current.stone(),
            current.iron(),
            clamp(stability),
            clamp(unrest),
            current.taxRate(),
            current.government(),
            current.rulingFaction(),
            current.lastPoliticalEvent(),
            current.lastElectionAt(),
            current.nextElectionAt(),
            clamp(approval),
            current.demoteWarningAt()
         );

         try {
            this.settlements.replace(updated);
         } catch (SQLException exception) {
            this.plugin.getLogger().severe("Civic state save failed for " + polity.name() + ": " + exception.getMessage());
            return;
         }

         if (foodChecked) {
            String crisis = crisisEvent(this.famineLatched.contains(polity.id()), foodShortfall);
            if ("FAMINE".equals(crisis)) {
               this.famineLatched.add(polity.id());
               this.store.logEvent(polity.id(), "FAMINE", "food " + current.food() + "/" + settlementFoodNeed);
            } else if ("FAMINE_ENDED".equals(crisis)) {
               this.famineLatched.remove(polity.id());
               this.store.logEvent(polity.id(), "FAMINE_ENDED", "food " + current.food() + "/" + settlementFoodNeed);
            }
         }

         if (heavyTaxEvent(current.taxRate()) && this.heavyTaxLogged.add(polity.id())) {
            this.store.logEvent(polity.id(), "HEAVY_TAX", "tax " + current.taxRate() + "%");
         }

         if (prosperityPeakEvent(updated.stability(), updated.approval()) && this.prosperityLogged.add(polity.id())) {
            this.store.logEvent(polity.id(), "PROSPERITY_PEAK", "order " + updated.stability() + " approval " + updated.approval());
         }

         int tradeVolume = this.tradeRoutes.routesFor(polity.id()).stream().mapToInt(r -> r.completedVolume()).sum();
         int recentCrime = this.crimeResponse.drainCrimePressure(polity.id());
         int golemCount = 0;

         for (IronGolem g : polityGolems) {
            if (!g.isDead() && this.roles.hasRole(g, RoleType.GUARD, polity.id())) {
               golemCount++;
            }
         }

         if (this.economy != null) {
            long polityId = polity.id();
            int militiaCount = roleCounts.getOrDefault(RoleType.MILITIA, 0);
            int marketTier = this.construction.buildingTier(polityId, "market-stall");
            int[] econDelta = this.economy
               .tickCivicEconomy(polity, residents.size(), militiaCount, golemCount, marketTier, tavernTier, tradeVolume, this.politics.isRioting(polityId));
            if (econDelta[0] != 0 || econDelta[1] != 0) {
               SettlementState st = this.settlements.get(polity);

               try {
                  this.settlements.replace(st.withStability(clamp(st.stability() + econDelta[0]), clamp(st.unrest() + econDelta[1])));
               } catch (SQLException var45) {
               }
            }
         }

         Polity refreshed = this.registry.byId(polity.id()).orElse(polity);
         if (this.market != null) {
            this.market.tick(refreshed, world, residents, System.currentTimeMillis());
         }

         if (this.industry != null) {
            this.industry.tick(refreshed, world, atWar, System.currentTimeMillis());
         }

         if (this.chainOfCommand != null) {
            this.chainOfCommand.refresh(refreshed, residents);
         }

         this.politics.tick(refreshed, world, residents, roleCounts, tradeVolume, atWar, recentCrime);
         if (this.migration != null) {
            this.migration.tick(refreshed, world, residents, residents.size(), this.politics.isRioting(refreshed.id()), this.politics.isRuined(refreshed.id()));
         }

         factionState = this.politics.getFactions(refreshed.id());
         this.expansion.evaluate(refreshed, world, residents.size(), factionState);
         this.tradeRoutes.evaluate(refreshed, world, factionState.tradeOpen());
         this.tradeRoutes.tickDiplomacy(refreshed, world, factionState.warPosture());
         if (!atWar) {
            this.warfare.considerAutonomousWar(refreshed, factionState.warPosture());
         }

         this.recordPopulationStats(refreshed, world, residents, golemCount, false);
         this.signBoard.refreshPolity(refreshed);
      }
   }

   private static int consumeMillUnits(MillService mill, Polity polity, int unitsNeeded) {
      return mill.takeRationUnits(polity, unitsNeeded);
   }

   private void recordPopulationStats(Polity polity, World world, List<Villager> residents, int golems, boolean founding) {
      int cycle = this.popCycleCounters.merge(polity.id(), 1, Integer::sum);
      int totalPop = residents.size();
      Integer prev = this.lastRecordedPop.get(polity.id());
      boolean changed = prev == null || prev != totalPop;
      if (founding || changed || cycle % 3 == 0) {
         int homesCount = this.vanillaScanner != null ? this.vanillaScanner.homesOf(polity.id()).size() : 0;
         int homelessCount = 0;
         int horseGuards = 0;

         for (Villager v : residents) {
            if (this.vanillaScanner != null && this.vanillaScanner.isHomeless(v.getUniqueId())) {
               homelessCount++;
            }

            if (this.roles.hasRole(v, RoleType.HORSE_GUARD, polity.id())) {
               horseGuards++;
            }
         }

         try {
            this.store.recordPopulationSnapshot(polity.id(), System.currentTimeMillis(), totalPop, homesCount, homelessCount, golems, horseGuards);
         } catch (SQLException var19) {
         }

         if (prev != null && totalPop <= prev - 3) {
            this.store.logEvent(polity.id(), "POP_MILESTONE", "Hard times: population fell from " + prev + " to " + totalPop);
         } else {
            int[] thresholds = new int[]{6, 10, 15, 20, 30, 45};
            int logged = this.highestMilestoneLogged.computeIfAbsent(polity.id(), id -> this.store.highestPopMilestone(id, thresholds));

            for (int t : thresholds) {
               if (totalPop >= t && t > logged) {
                  this.highestMilestoneLogged.put(polity.id(), t);
                  if (!founding) {
                     this.store.logEvent(polity.id(), "POP_MILESTONE", "Population reached " + totalPop + " citizens (" + horseGuards + " Horse Guards)");
                     if (t >= 15 && !this.politics.isProtesting(polity.id()) && !this.politics.isRioting(polity.id())) {
                        this.politics.triggerCelebration(polity, world, totalPop + " Citizen Milestone!", 32L);
                     }
                  }

                  logged = t;
               }
            }
         }

         this.lastRecordedPop.put(polity.id(), totalPop);
      }
   }

   public List<Villager> residentsOf(World world, Polity polity) {
      List<Villager> list = new ArrayList<>();

      for (Villager villager : world.getEntitiesByClass(Villager.class)) {
         if (!villager.isDead()
            && (
               this.registry.at(villager.getLocation()).filter(polity::equals).isPresent()
                  || this.roles.polityOf(villager).isPresent()
                     && this.roles.polityOf(villager).getAsLong() == polity.id()
                     && this.registry.near(villager.getLocation(), 12).filter(polity::equals).isPresent()
            )) {
            list.add(villager);
         }
      }

      return list;
   }

   private String pickName(World world, int cx, int cz) {
      Set<String> taken = new HashSet<>();

      for (Polity p : this.registry.all()) {
         taken.add(p.name().toLowerCase(Locale.ROOT));
      }

      int seed = world.getName().hashCode() + cx * 31 + cz * 17;
      return NameCatalog.pickVillageName(seed, taken);
   }

   public static String crisisEvent(boolean famineLatched, boolean foodShortfall) {
      if (foodShortfall && !famineLatched) {
         return "FAMINE";
      }
      return !foodShortfall && famineLatched ? "FAMINE_ENDED" : null;
   }

   public static boolean heavyTaxEvent(int taxRate) {
      return taxRate >= 18;
   }

   public static boolean prosperityPeakEvent(int stability, int approval) {
      return stability >= 90 && approval >= 80;
   }

   private static int clamp(int value) {
      return Math.max(0, Math.min(100, value));
   }
}
