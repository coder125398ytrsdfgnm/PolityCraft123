package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.ChunkPos;
import dev.politycraft.model.FactionState;
import dev.politycraft.model.Government;
import dev.politycraft.model.HomeRecord;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoadStandard;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.SettlementState;
import dev.politycraft.model.SettlementTier;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.Map.Entry;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;

public final class ExpansionService {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final SettlementLedger settlements;
   private final ConstructionService construction;
   private final ChunkTicketManager tickets;
   private LeadershipLedger leadership;
   private PoliticsService politics;
   private VanillaVillageScanner vanilla;
   private RoadModernizationService roadModernization;
   private EconomyService economy;
   private StorageService storage;
   private SignBoardService signBoard;
   private HeraldryService heraldry;
   private final Map<Long, Long> nextBridgeProbeAt = new HashMap<>();
   private final Map<Long, Long> nextLampProbeAt = new HashMap<>();
   private final Map<Long, Integer> nextSearchRing = new HashMap<>();
   private final Map<Long, LinkedHashMap<Long, int[]>> pendingPathConnects = new HashMap<>();
   private final Map<Long, Integer> nextDemandCursor = new HashMap<>();
   private final Map<Long, int[]> lockedWallBounds = new HashMap<>();
   private static final String WALL_BOUNDS_NAMESPACE = "wall_bounds";
   private final Set<Long> pendingMemorials = new HashSet<>();
   private static final String[] RESIDENTIAL_TYPES = new String[]{"cottage", "house", "longhouse", "townhouse", "manor", "tavern-inn"};
   private static final Set<String> ECONOMY_HUB_BLUEPRINTS = Set.of(
      "granary", "warehouse", "market-stall", "lumberyard", "mine-shaft", "bakery", "windmill", "granary-mill",
      "smithy", "blacksmith-yard", "trade-hall", "guild-hall", "mason-yard", "fisher-hut", "dock-pier",
      "treasury-hall", "apiary-garden", "herbal-conservatory", "apothecary", "builders-hq"
   );
   private static final Set<String> CIVIC_SEAT_BLUEPRINTS = Set.of(
      "town-square", "grand-plaza", "notice-kiosk", "well-fountain", "courthouse", "senate-chamber", "palace-keep",
      "leader-house", "leader-villa", "leader-estate", "chapel", "cathedral", "town-hall", "council-hall",
      "magistrate-office", "clock-tower", "memorial-obelisk", "treasury-hall", "archive-hall"
   );
   private static final Set<String> DEFENSE_OR_LAW_BLUEPRINTS = Set.of(
      "guard-post", "barracks", "watchtower", "war-hq", "jail-house", "courthouse", "town-gate-keep", "gatehouse",
      "town-entrance", "magistrate-office", "training-yard", "stable-post"
   );
   private static final Set<String> GRAND_CIVIC_BLUEPRINTS = Set.of(
      "library", "grand-library", "archive-hall", "chapel", "cathedral", "guild-hall", "trade-hall", "builders-hq",
      "war-hq", "treasury-hall", "grand-plaza", "senate-chamber", "palace-keep", "courthouse", "barracks",
      "jail-house", "leader-house", "leader-villa", "leader-estate", "apothecary", "bathhouse",
      "herbal-conservatory", "town-hall", "council-hall", "clock-tower", "memorial-obelisk"
   );

   public ExpansionService(
      JavaPlugin plugin, PolityStore store, PolityRegistry registry, SettlementLedger settlements, ConstructionService construction, ChunkTicketManager tickets
   ) {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.settlements = settlements;
      this.construction = construction;
      this.tickets = tickets;
   }

   public void setLeadership(LeadershipLedger leadership) {
      this.leadership = leadership;
   }

   public void setPolitics(PoliticsService politics) {
      this.politics = politics;
   }

   public void setRoadModernization(RoadModernizationService roadModernization) {
      this.roadModernization = roadModernization;
   }

   public void setVanillaScanner(VanillaVillageScanner vanilla) {
      this.vanilla = vanilla;
   }

   public void setEconomy(EconomyService economy) {
      this.economy = economy;
   }

   public void setReclaimCollaborators(StorageService storage, SignBoardService signBoard, HeraldryService heraldry) {
      this.storage = storage;
      this.signBoard = signBoard;
      this.heraldry = heraldry;
   }

   public void evaluate(Polity polity, World world, int residents, FactionState factions) {
      if (this.politics == null || !this.politics.isRuined(polity.id()) && !this.politics.isRioting(polity.id())) {
         SettlementState state = this.settlements.get(polity);
         int chunkCount = this.registry.chunkCount(polity.id());
         int sPop = this.plugin.getConfig().getInt("expansion.settlement-to-hamlet-pop", 5);
         int hPop = this.plugin.getConfig().getInt("expansion.hamlet-to-village-pop", 9);
         int vPop = this.plugin.getConfig().getInt("expansion.village-to-town-pop", 14);
         int tPop = this.plugin.getConfig().getInt("expansion.town-to-city-pop", 22);
         int cPop = this.plugin.getConfig().getInt("expansion.city-to-kingdom-pop", 32);
         SettlementTier.TierMetrics metrics = this.buildTierMetrics(polity, state, residents, chunkCount);
         long now = System.currentTimeMillis();
         long graceMs = Math.max(60L, this.plugin.getConfig().getLong("expansion.demotion-grace-seconds", 180L)) * 1000L;
         SettlementTier.TierTransition transition = SettlementTier.decideTierTransition(
            polity.tier(), metrics, sPop, hPop, vPop, tPop, cPop, state.demoteWarningAt(), now, graceMs
         );
         switch (transition.decision()) {
            case PROMOTE -> {
               this.promote(polity, world, transition.target());
               if (state.demoteWarningAt() > 0L) {
                  try {
                     this.settlements.replace(state.withDemoteWarningAt(0L));
                  } catch (SQLException var36) {
                  }
               }

               polity = this.registry.byId(polity.id()).orElse(polity);
            }
            case WARN_DEMOTION -> {
               try {
                  this.settlements.replace(state.withDemoteWarningAt(now));
                  this.store.logEvent(polity.id(), "DEMOTION_RISK", polity.tier().name() + "->" + transition.target().name());
               } catch (SQLException var35) {
               }
            }
            case DEMOTE -> {
               this.demote(polity, transition.target(), state);
               polity = this.registry.byId(polity.id()).orElse(polity);
            }
            case CLEAR_WARNING -> {
               try {
                  this.settlements.replace(state.withDemoteWarningAt(0L));
               } catch (SQLException var34) {
               }
            }
            case HOLD -> {
            }
         }

         int housingDeficitNow = this.housingDeficit(polity.id(), residents);
         boolean housingFirstNow = this.housingFirst(polity.id(), residents);
         int maxRadius = Math.min(this.plugin.getConfig().getInt("territory.max-radius-chunks", 7), polity.tier().maxRadiusChunks());
         int targetChunks = Math.min((maxRadius * 2 + 1) * (maxRadius * 2 + 1), 9 + (polity.tier().level() - 1) * 12 + Math.max(0, residents - 3) * 2);
         if (!housingFirstNow && this.registry.chunkCount(polity.id()) < targetChunks && state.wood() >= 14 && state.stone() >= 8) {
            this.expandBorderChunk(polity, world, maxRadius);
         }

         this.reclaimRuinedChunk(polity, world, maxRadius);

         int[] clearedConnect = this.construction.consumeClearedBuildingRoadTarget(polity.id());
         if (clearedConnect != null && world != null) {
            BlockFace[] faces = BlockFace.values();
            BlockFace cf = clearedConnect[2] >= 0 && clearedConnect[2] < faces.length ? faces[clearedConnect[2]] : BlockFace.SOUTH;
            this.connectBuildingToNearestVillagePath(world, polity, clearedConnect[0], clearedConnect[1], cf);
         }

         if (world != null) {
            this.drainPendingPathConnects(polity, world);
         }

         int maxJobs = Math.max(1, this.plugin.getConfig().getInt("expansion.max-concurrent-jobs", 3));
         Leadership lead = this.leadership == null ? null : this.leadership.get(polity);
         if (lead != null && (lead.hasTrait(RulerTrait.FAST_BUILDER) || lead.hasTrait(RulerTrait.ARCHITECT))) {
            maxJobs++;
         }

         int tierLevel = polity.tier().level();
         boolean jobSlot = this.construction.activeJobs(polity.id()) < maxJobs;
         if (jobSlot && !housingFirstNow) {
            if (this.plugin.getConfig().getBoolean("building.upgrade-enabled", true) && this.tryHousingUpgrade(polity, world, state)) {
               return;
            }

            if (this.plugin.getConfig().getBoolean("building.upgrade-enabled", true)
               && polity.tier().level() >= 3
               && state.wood() >= 48
               && state.stone() >= 40) {
               int maxBuildingTier = polity.tier().level() >= 4 ? 3 : 2;
               if (this.tryUpgradeExisting(polity, world, state, maxBuildingTier)) {
                  return;
               }
            }
         }

         int builtCount = this.construction.footprintCount(polity.id());
         boolean hasStoneSource = this.construction.hasBlueprint(polity.id(), "mine-shaft");
         List<String> candidates = withoutStoneDemand(
            this.buildDemandCandidates(polity, world, state, factions, lead, builtCount, residents), hasStoneSource
         );
         boolean placedAny = false;
         String firstBlocked = null;
         int attempts = 0;
         int candidateCount = candidates.size();
         int cursor = this.nextDemandCursor.getOrDefault(polity.id(), 0);
         int startIndex = candidateCount == 0 || housingFirstNow ? 0 : Math.floorMod(cursor, candidateCount);

         if (jobSlot) {
            for (int i = 0; i < candidateCount; i++) {
               String blueprint = candidates.get((startIndex + i) % candidateCount);
               if (this.construction.activeJobs(polity.id()) >= maxJobs) {
                  break;
               }

               if (!canAfford(state, blueprint)) {
                  if (firstBlocked == null) {
                     firstBlocked = blueprint;
                  }
               } else {
                  attempts++;
                  if (this.tryPlaceBlueprint(polity, world, blueprint, builtCount)) {
                     if (!housingFirstNow) {
                        this.nextDemandCursor.put(polity.id(), cursor + i + 1);
                     }

                     placedAny = true;
                     break;
                  }

                  if (firstBlocked == null) {
                     firstBlocked = blueprint;
                  }

                  if (attempts >= 10) {
                     break;
                  }
               }
            }
         }

         if (jobSlot && !placedAny && !housingFirstNow && this.pendingMemorials.remove(polity.id())
            && !this.construction.hasBlueprint(polity.id(), "memorial-obelisk")
            && this.tryPlaceBlueprint(polity, world, "memorial-obelisk", builtCount)) {
            placedAny = true;
         }

         if (jobSlot && !placedAny && hasStoneSource && showcaseAllowed(builtCount, tierLevel, residents, Math.max(housingDeficitNow, housingFirstNow ? 1 : 0))) {
            String[] showcase = new String[]{
               "clock-tower", "bathhouse", "apiary-garden", "herbal-conservatory", "archive-hall",
               "memorial-obelisk", "tavern-inn", "chapel", "library", "guild-hall", "windmill", "bakery"
            };

            for (String bp : showcase) {
               if (!this.construction.hasBlueprint(polity.id(), bp) && this.tryPlaceBlueprint(polity, world, bp, builtCount)) {
                  placedAny = true;
                  break;
               }
            }
         }

         if (!placedAny
            && firstBlocked != null
            && jobSlot
            && !housingFirstNow
            && this.registry.chunkCount(polity.id()) < (maxRadius * 2 + 1) * (maxRadius * 2 + 1)
            && state.wood() >= 8
            && state.stone() >= 4) {
            this.expandBorderChunk(polity, world, maxRadius);
         }
      }
   }

   private boolean hasEarlyCore(Polity polity) {
      int homes = this.totalHomesAvailable(polity.id());
      int farms = this.totalFarmsAvailable(polity.id());
      return homes >= 1
         && farms >= 1
         && (
            this.hasCompletedBlueprint(polity.id(), "granary")
               || this.hasCompletedBlueprint(polity.id(), "guard-post")
               || this.hasCompletedBlueprint(polity.id(), "town-square")
               || this.hasCompletedBlueprint(polity.id(), "notice-kiosk")
               || this.hasCompletedBlueprint(polity.id(), "chapel")
         );
   }

   private int totalHomesAvailable(long polityId) {
      int completedBuilt = 0;
      int activeBuilt = 0;

      for (String bp : RESIDENTIAL_TYPES) {
         int comp = this.countCompletedBlueprint(polityId, bp);
         completedBuilt += comp;
         activeBuilt += this.countBlueprint(polityId, bp) - comp;
      }

      int scanned = this.vanilla != null ? this.vanilla.totalHomesCount(polityId) : 0;
      return Math.max(completedBuilt, scanned) + activeBuilt;
   }

   public int housingDeficit(long polityId, int residents) {
      return housingDeficit(residents, this.placedBedCount(polityId), this.construction.pendingBedCount(polityId));
   }

   public static int housingDeficit(int residents, int settledBeds, int pendingBeds) {
      return residents - (settledBeds + pendingBeds);
   }

   public static boolean housingGateOpen(int residents, int settledBeds, int pendingBeds) {
      return housingDeficit(residents, settledBeds, pendingBeds) > 0;
   }

   public static boolean housingFirst(int residents, int settledBeds, int pendingBeds) {
      return housingGateOpen(residents, settledBeds, pendingBeds);
   }

   public boolean housingFirst(long polityId, int residents) {
      return this.housingDeficit(polityId, residents) > 0;
   }

   public int worldResidentCount(Polity polity, World world) {
      int count = 0;

      for (Villager v : world.getEntitiesByClass(Villager.class)) {
         if (v.isAdult() && this.registry.claims(polity.id(), world.getUID(), v.getLocation().getBlockX() >> 4, v.getLocation().getBlockZ() >> 4)) {
            count++;
         }
      }

      return count;
   }

   public static boolean showcaseAllowed(int builtCount, int tier, int residents, int deficit) {
      return deficit <= 0 && builtCount >= 4 && builtCount % 4 == 0 && tier >= 2 && residents >= 8;
   }

   public static List<String> housingStockInputs(
      boolean canAffordAnyHome, boolean hasLumberyard, boolean woodBelow22, boolean hasMineShaft, boolean stoneBelow12
   ) {
      if (canAffordAnyHome) {
         return List.of();
      }

      List<String> stock = new ArrayList<>();
      if (!hasLumberyard && woodBelow22) {
         stock.add("lumberyard");
      }

      if (!hasMineShaft && stoneBelow12) {
         stock.add("mine-shaft");
      }

      return stock;
   }

   public int placedBedCount(long polityId) {
      return this.construction.settledBedCount(polityId);
   }

   public static List<String> housingPriorityCandidates(int residents, int settledBeds, int pendingBeds, int tier, int builtHomes) {
      int deficit = housingDeficit(residents, settledBeds, pendingBeds);
      return deficit <= 0 ? List.of() : chooseHousingBlueprints(deficit, tier, builtHomes);
   }

   public static List<String> chooseHousingBlueprints(int shortage, int tier, int builtTotalHomes) {
      List<String> picks = new ArrayList<>();
      if (shortage >= 5 && tier >= 2) {
         picks.add("longhouse");
         if (tier >= 3) {
            picks.add("manor");
         }

         picks.add("house");
         picks.add("cottage");
      } else if (shortage >= 3) {
         if (tier >= 3 && builtTotalHomes % 3 == 1) {
            picks.add("townhouse");
         }

         if (tier >= 4 && builtTotalHomes % 4 == 2) {
            picks.add("manor");
         }

         picks.add(builtTotalHomes % 2 == 0 ? "house" : "longhouse");
         picks.add("cottage");
      } else {
         int pick = Math.floorMod(builtTotalHomes, tier >= 3 ? 4 : (tier >= 2 ? 3 : 2));
         switch (pick) {
            case 1:
               picks.add("house");
               break;
            case 2:
               picks.add("longhouse");
               break;
            case 3:
               picks.add("townhouse");
               break;
            default:
               picks.add("cottage");
         }

         if (!picks.contains("house")) {
            picks.add("house");
         }

         if (!picks.contains("cottage")) {
            picks.add("cottage");
         }
      }

      return picks;
   }

   private int countCompletedBlueprint(long polityId, String bp) {
      int count = 0;

      for (BuildFootprint fp : this.construction.footprintsOf(polityId)) {
         if (fp.completed() && fp.blueprint().equals(bp)) {
            count++;
         }
      }

      return count;
   }

   private int totalFarmsAvailable(long polityId) {
      int built = this.countBlueprint(polityId, "farm-plot");
      int scanned = this.vanilla != null ? this.vanilla.farmPlotCount(polityId) : 0;
      return built + scanned;
   }

   private boolean hasCompletedBlueprint(long polityId, String blueprint) {
      for (BuildFootprint footprint : this.construction.footprintsOf(polityId)) {
         if (footprint.completed() && footprint.blueprint().equals(blueprint)) {
            return true;
         }
      }

      return false;
   }

   private int countBridges(long polityId) {
      return this.countBlueprint(polityId, "timber-bridge") + this.countBlueprint(polityId, "stone-bridge") + this.countBlueprint(polityId, "sky-bridge");
   }

   private static boolean canAfford(SettlementState state, String blueprint) {
      Map<String, Integer> cost = BlueprintPlanner.cost(blueprint);

      for (Entry<String, Integer> entry : cost.entrySet()) {
         if (state.resource(entry.getKey()) < entry.getValue()) {
            return false;
         }
      }

      return true;
   }

   public static boolean requiresStone(String blueprint) {
      if (!BlueprintPlanner.supported(blueprint)) {
         return false;
      }

      return BlueprintPlanner.cost(blueprint).getOrDefault("stone", 0) > 0;
   }

   public static List<String> withoutStoneDemand(List<String> candidates, boolean hasStoneSource) {
      if (hasStoneSource) {
         return candidates;
      }

      List<String> kept = new ArrayList<>();
      if (candidates.contains("mine-shaft")) {
         kept.add("mine-shaft");
      }

      for (String blueprint : candidates) {
         if (!"mine-shaft".equals(blueprint) && !requiresStone(blueprint) && !kept.contains(blueprint)) {
            kept.add(blueprint);
         }
      }

      return kept;
   }

   public static boolean wantsMasonYard(boolean hasMineShaft, boolean hasMasonYard, int stone, int wood) {
      return hasMineShaft && !hasMasonYard && stone >= 22 && wood >= 16;
   }

   private boolean tryUpgradeExisting(Polity polity, World world, SettlementState state, int maxBuildingTier) {
      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         if (fp.completed()
            && fp.tier() < maxBuildingTier
            && !isNonUpgradable(fp.blueprint())) {
            Map<String, Integer> cost = BlueprintPlanner.upgradeCost(fp.tier() + 1);
            boolean afford = true;

            for (Entry<String, Integer> e : cost.entrySet()) {
               if (state.resource(e.getKey()) < e.getValue()) {
                  afford = false;
                  break;
               }
            }

            if (afford) {
               try {
                  if (this.construction.beginUpgrade(polity, world, fp) != null) {
                     return true;
                  }
               } catch (SQLException var11) {
               }
            }
         }
      }

      return false;
   }

   private boolean tryHousingUpgrade(Polity polity, World world, SettlementState state) {
      if (world == null) {
         return false;
      }

      int tier = polity.tier().level();
      int centerX = (polity.centerChunkX() << 4) + 8;
      int centerZ = (polity.centerChunkZ() << 4) + 8;
      List<BuildFootprint> footprints = this.construction.footprintsOf(polity.id());
      List<HomeRecord> homes = this.vanilla != null ? this.vanilla.homesOf(polity.id()) : List.of();

      for (BuildFootprint fp : footprints) {
         if (!fp.completed() || !fp.worldId().equals(world.getUID())) {
            continue;
         }

         String next = nextHousingBlueprint(fp.blueprint(), tier);
         if (next == null || !canAfford(state, next)) {
            continue;
         }

         BlockFace facing = this.facingTowardStreet(polity, fp.centerX(), fp.centerZ(), centerX, centerZ);
         if (this.housingUpgradeBlocked(polity, world, fp, next, facing, footprints, homes)) {
            continue;
         }

         try {
            if (this.construction.beginBlueprintUpgrade(polity, world, fp, next, facing) != null) {
               return true;
            }
         } catch (IllegalArgumentException | SQLException ignored) {
         }
      }

      return false;
   }

   private static String nextHousingBlueprint(String blueprint, int tier) {
      return switch (blueprint) {
         case "cottage" -> "house";
         case "house" -> tier >= 4 ? "manor" : (tier >= 2 ? "longhouse" : null);
         case "longhouse", "townhouse" -> tier >= 4 ? "manor" : null;
         default -> null;
      };
   }

   private boolean housingUpgradeBlocked(
      Polity polity,
      World world,
      BuildFootprint fp,
      String newBlueprint,
      BlockFace facing,
      List<BuildFootprint> footprints,
      List<HomeRecord> homes
   ) {
      int[] half = BlueprintPlanner.footprintHalfExtents(newBlueprint, facing);
      int minX = fp.centerX() - half[0];
      int maxX = fp.centerX() + half[0];
      int minZ = fp.centerZ() - half[1];
      int maxZ = fp.centerZ() + half[1];

      for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
         for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
            if (!world.isChunkLoaded(cx, cz) || !this.registry.claims(polity.id(), world.getUID(), cx, cz)) {
               return true;
            }
         }
      }

      for (BuildFootprint other : footprints) {
         if (other.id() != fp.id() && other.overlaps(minX, minZ, maxX, maxZ, 0)) {
            return true;
         }
      }

      for (HomeRecord home : homes) {
         if (!world.getUID().equals(home.worldId())) {
            continue;
         }

         boolean ownHome = home.centerX() >= fp.minX() && home.centerX() <= fp.maxX() && home.centerZ() >= fp.minZ() && home.centerZ() <= fp.maxZ();
         if (ownHome) {
            continue;
         }

         if (home.centerX() >= minX && home.centerX() <= maxX && home.centerZ() >= minZ && home.centerZ() <= maxZ) {
            return true;
         }
      }

      return false;
   }

   private static boolean isNonUpgradable(String blueprint) {
      return switch (blueprint) {
         case "farm-plot", "border-post", "street-lamp", "well-fountain", "mountain-stair", "sky-bridge",
            "palisade", "stone-wall", "timber-bridge", "stone-bridge", "aqueduct", "dock-pier",
            "viewing-platform", "road-segment", "paved-road" -> true;
         default -> false;
      };
   }

   public boolean expandBorderChunk(Polity polity, World world, int maxRadius) {
      if (world == null) {
         return false;
      }

      int radiusCap = polity.tier().maxRadiusChunks();
      int effectiveRadius = Math.min(maxRadius, radiusCap);
      List<ChunkPos> candidates = this.registry.expansionCandidates(polity, effectiveRadius);
      if (candidates.isEmpty()) {
         return false;
      }

      ChunkPos next = candidates.get(0);
      Map<String, Integer> claimCost = Map.of("wood", 6, "stone", 4);

      try {
         if (!this.settlements.spend(polity, claimCost)) {
            return false;
         }

         long now = System.currentTimeMillis();
         try {
            this.store.saveChunkClaim(polity.worldId(), next.chunkX(), next.chunkZ(), polity.id(), false, now, null);
         } catch (SQLException claimFailure) {
            for (Entry<String, Integer> entry : claimCost.entrySet()) {
               this.settlements.deposit(polity, entry.getKey(), entry.getValue());
            }
            throw claimFailure;
         }
         this.registry.loadClaim(polity.worldId(), next.chunkX(), next.chunkZ(), polity.id(), false);
         int dist = next.chebyshevDistance(polity.centerChunkX(), polity.centerChunkZ());
         if (dist > polity.radiusChunks()) {
            Polity grown = polity.withRadius(dist);
            this.store.updatePolityMeta(grown);
            this.registry.replace(grown);
         }

         if (this.tickets.isActive(polity.id())) {
            int r = Math.max(1, this.plugin.getConfig().getInt("chunk-tickets.ticket-radius-chunks", 2));
            this.tickets.ensurePolityTickets(polity, r);
         }

         this.store.logEvent(polity.id(), "CLAIM_CHUNK", next.chunkX() + "," + next.chunkZ());
         if (world.isChunkLoaded(next.chunkX(), next.chunkZ())) {
            this.relocateBorderPosts(polity, world, next.chunkX(), next.chunkZ());
         }

         return true;
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not expand chunk for " + polity.name() + ": " + exception.getMessage());
         return false;
      }
   }

   public boolean reclaimRuinedChunk(Polity polity, World world, int maxRadius) {
      if (world == null || this.politics == null) {
         return false;
      }

      Optional<ChunkPos> candidate = this.registry.reclaimCandidate(polity, id -> this.politics.isRuined(id));
      if (candidate.isEmpty()) {
         return false;
      }

      ChunkPos next = candidate.get();
      int effectiveRadius = Math.min(maxRadius, polity.tier().maxRadiusChunks());
      int dist = Math.max(Math.abs(next.chunkX() - polity.centerChunkX()), Math.abs(next.chunkZ() - polity.centerChunkZ()));
      if (dist > effectiveRadius) {
         return false;
      }

      Optional<Polity> owner = this.registry.ownerOfChunk(polity.worldId(), next.chunkX(), next.chunkZ());
      if (owner.isEmpty() || owner.get().id() == polity.id()) {
         return false;
      }

      Polity ruined = owner.get();
      long cooldownMs = Math.max(60L, this.plugin.getConfig().getLong("expansion.ruin-reclaim-cooldown-seconds", 900L)) * 1000L;
      long now = System.currentTimeMillis();

      try {
         long ruinedAt = this.store.ruinedSince(ruined.id());
         if (ruinedAt <= 0L || now - ruinedAt < cooldownMs) {
            return false;
         }

         this.store.annexChunk(next.worldId(), next.chunkX(), next.chunkZ(), ruined.id(), polity.id(), now);
         this.registry.transferClaim(next.worldId(), next.chunkX(), next.chunkZ(), ruined.id(), polity.id());
         if (this.storage != null) {
            this.storage.transferChunkOwnership(next.worldId(), next.chunkX(), next.chunkZ(), ruined.id(), polity.id());
         }

         if (this.construction != null) {
            this.construction.transferChunkRepairs(next.worldId(), next.chunkX(), next.chunkZ(), ruined.id(), polity.id());
         }

         if (this.signBoard != null) {
            this.signBoard.transferChunkSigns(next.worldId(), next.chunkX(), next.chunkZ(), ruined.id(), polity.id());
         }

         if (this.heraldry != null) {
            this.heraldry.recolorBannersInChunk(next.worldId(), next.chunkX(), next.chunkZ(), polity);
         }

         this.store.logEvent(polity.id(), "RUIN_RECLAIM", next.chunkX() + "," + next.chunkZ());
         return true;
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not reclaim ruined chunk for " + polity.name() + ": " + exception.getMessage());
         return false;
      }
   }

   private void relocateBorderPosts(Polity polity, World world, int claimChunkX, int claimChunkZ) {
      if (world == null || this.vanilla == null) {
         return;
      }

      if (this.housingDeficit(polity.id(), this.worldResidentCount(polity, world)) > 0) {
         return;
      }

      Set<Long> frontier = new HashSet<>();

      for (ChunkPos cp : this.registry.borderChunksOf(polity)) {
         frontier.add(ChunkPos.pack(cp.chunkX(), cp.chunkZ()));
      }

      for (BuildFootprint fp : new ArrayList<>(this.construction.footprintsOf(polity.id()))) {
         if (!fp.blueprint().equals("border-post")) {
            continue;
         }

         int cx = fp.centerX() >> 4;
         int cz = fp.centerZ() >> 4;
         if (!frontier.contains(ChunkPos.pack(cx, cz))) {
            int oldX = fp.centerX();
            int oldZ = fp.centerZ();
            if (this.construction.removeStructureFootprint(polity, fp, world, 8)) {
               this.store.logEvent(polity.id(), "BORDER_POST_MOVED", oldX + "," + oldZ);
            }
         }
      }

      int borderCap = Math.min(8, 3 + polity.tier().level());
      if (this.countBlueprint(polity.id(), "border-post") < borderCap) {
         Location spot = this.vanilla.findOuterBorderSite(polity, world, claimChunkX, claimChunkZ, this.construction.footprintsOf(polity.id()));
         if (spot != null) {
            try {
               this.construction.begin(polity, spot, "border-post", true);
            } catch (IllegalArgumentException | SQLException ignored) {
            }
         }
      }
   }

   private void promote(Polity polity, World world, SettlementTier targetTier) {
      try {
         Polity promoted = polity.withTier(targetTier);
         this.store.updatePolityMeta(promoted);
         this.registry.replace(promoted);
         this.store.logEvent(polity.id(), "TIER_UP", targetTier.name());
         if (this.politics != null && world != null && this.politics.canCelebratePromotion(promoted, targetTier)) {
            this.politics.triggerCelebration(promoted, world, "Rose to " + targetTier.displayName());
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Tier promotion failed for " + polity.name() + ": " + exception.getMessage());
      }
   }

   private void demote(Polity polity, SettlementTier demotedTier, SettlementState state) {
      try {
         Polity lowered = polity.withTier(demotedTier);
         this.store.updatePolityMeta(lowered);
         this.registry.replace(lowered);
         this.settlements.replace(state.withDemoteWarningAt(0L));
         this.store.logEvent(polity.id(), "TIER_DOWN", demotedTier.name());
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Tier demotion failed for " + polity.name() + ": " + exception.getMessage());
      }
   }

   public SettlementTier.TierMetrics buildTierMetrics(Polity polity, SettlementState state, int residents, int chunkCount) {
      long pid = polity.id();
      int completedBuildings = 0;
      int completedResidential = 0;
      boolean hasFarm = this.vanilla != null && this.vanilla.farmPlotCount(pid) > 0;
      boolean hasEconomyHub = false;
      boolean hasCivicPlazaOrSeat = false;
      boolean hasDefenseOrLaw = false;
      int wallSegments = 0;
      Set<String> distinctGrandCivic = new HashSet<>();

      for (BuildFootprint fp : this.construction.footprintsOf(pid)) {
         if (fp.completed()) {
            String bp = fp.blueprint();
            if ("palisade".equals(bp) || "stone-wall".equals(bp)) {
               wallSegments++;
            } else if (!"road-segment".equals(bp) && !"paved-road".equals(bp) && !"street-lamp".equals(bp) && !"border-post".equals(bp)) {
               completedBuildings++;
               if (ConstructionService.isResidentialBlueprint(bp)) {
                  completedResidential++;
               }

               if ("farm-plot".equals(bp)) {
                  hasFarm = true;
               }

               if (ECONOMY_HUB_BLUEPRINTS.contains(bp)) {
                  hasEconomyHub = true;
               }

               if (CIVIC_SEAT_BLUEPRINTS.contains(bp)) {
                  hasCivicPlazaOrSeat = true;
               }

               if (DEFENSE_OR_LAW_BLUEPRINTS.contains(bp)) {
                  hasDefenseOrLaw = true;
               }

               if (GRAND_CIVIC_BLUEPRINTS.contains(bp)) {
                  distinctGrandCivic.add(bp);
               }
            }
         }
      }

      if (wallSegments >= 2) {
         hasDefenseOrLaw = true;
      }

      int vanillaHomes = this.vanilla != null ? this.vanilla.totalHomesCount(pid) : 0;
      int totalHomes = Math.max(completedResidential, vanillaHomes);
      return new SettlementTier.TierMetrics(
         residents,
         chunkCount,
         state.stone(),
         state.wood(),
         polity.treasury(),
         completedBuildings,
         totalHomes,
         hasFarm,
         hasEconomyHub,
         hasCivicPlazaOrSeat,
         hasDefenseOrLaw,
         distinctGrandCivic.size()
      );
   }

   public String describeTierProgress(Polity polity, int residents) {
      SettlementState state = this.settlements.get(polity);
      int chunks = this.registry.chunkCount(polity.id());
      SettlementTier.TierMetrics m = this.buildTierMetrics(polity, state, residents, chunks);
      int sPop = this.plugin.getConfig().getInt("expansion.settlement-to-hamlet-pop", 5);
      int hPop = this.plugin.getConfig().getInt("expansion.hamlet-to-village-pop", 9);
      int vPop = this.plugin.getConfig().getInt("expansion.village-to-town-pop", 14);
      int tPop = this.plugin.getConfig().getInt("expansion.town-to-city-pop", 22);
      int cPop = this.plugin.getConfig().getInt("expansion.city-to-kingdom-pop", 32);
      return SettlementTier.describeNextTierProgress(polity.tier(), m, sPop, hPop, vPop, tPop, cPop);
   }

   private List<String> buildDemandCandidates(
      Polity polity, World world, SettlementState state, FactionState factions, Leadership lead, int builtCount, int residents
   ) {
      long pid = polity.id();
      int tier = polity.tier().level();
      Set<String> list = new LinkedHashSet<>();
      int builtHomesCount = 0;

      for (String bp : RESIDENTIAL_TYPES) {
         builtHomesCount += this.countBlueprint(pid, bp);
      }

      if (this.housingDeficit(pid, residents) > 0) {
         boolean hasMineShaft = this.construction.hasBlueprint(pid, "mine-shaft");
         List<String> homes = withoutStoneDemand(
            housingPriorityCandidates(residents, this.placedBedCount(pid), this.construction.pendingBedCount(pid), tier, builtHomesCount),
            hasMineShaft
         );
         list.addAll(homes);
         list.addAll(housingStockInputs(
            homes.stream().anyMatch(bp -> canAfford(state, bp)),
            this.countBlueprint(pid, "lumberyard") > 0,
            state.wood() < 22,
            hasMineShaft,
            state.stone() < 12
         ));
         if (!hasMineShaft && !list.contains("mine-shaft")) {
            list.add("mine-shaft");
         }

         return new ArrayList<>(list);
      }

      int vanillaFarms = this.vanilla != null ? this.vanilla.farmPlotCount(pid) : 0;
      int farmlandBlocks = this.vanilla != null ? this.vanilla.farmlandBlockCount(pid) : 0;
      int builtFarms = this.countBlueprint(pid, "farm-plot");
      int completedFarms = this.countCompletedBlueprint(pid, "farm-plot");
      int activeFarms = Math.max(0, builtFarms - completedFarms);
      int totalFarms = vanillaFarms + builtFarms;
      int effectiveFarmland = Math.max(farmlandBlocks, completedFarms * 24) + activeFarms * 24;
      String wallBp = tier >= 3 ? "stone-wall" : "palisade";
      String bridge = tier >= 3 ? "stone-bridge" : "timber-bridge";
      boolean martialLeader = lead != null && (lead.hasTrait(RulerTrait.CONQUEROR) || lead.hasTrait(RulerTrait.AUTHORITARIAN));
      boolean fortify = martialLeader
         || state.government() == Government.WARLORD
         || state.government() == Government.FEUDAL_BARONY
         || "MILITARY".equals(factions.buildFocus())
         || state.unrest() >= 25;
      if (residents >= 6 && !this.construction.hasBlueprint(pid, "jail-house") && state.wood() >= 16 && state.stone() >= 12) {
         list.add("jail-house");
      }

      {
         int lumberyards = this.countBlueprint(pid, "lumberyard");
         if (lumberyards == 0 && state.wood() < 36) {
            list.add("lumberyard");
         }

         if (lumberyards == 1 && state.wood() < 16 && residents >= 12) {
            list.add("lumberyard");
         }

         if (!this.construction.hasBlueprint(pid, "mine-shaft")) {
            list.add("mine-shaft");
         }

         if (wantsMasonYard(
            this.construction.hasBlueprint(pid, "mine-shaft"),
            this.construction.hasBlueprint(pid, "mason-yard"),
            state.stone(),
            state.wood()
         )) {
            list.add("mason-yard");
         }

         int maxFarmPlots = Math.max(2, (residents + 5) / 6);
         boolean needFoodFarm = (totalFarms == 0
            || effectiveFarmland < Math.max(18, residents * 3)
            || state.food() < Math.max(16, residents * 2)) && builtFarms < maxFarmPlots;
         if (needFoodFarm) {
            list.add("farm-plot");
         }

         if (!this.construction.hasBlueprint(pid, "notice-kiosk")) {
            list.add("notice-kiosk");
         }

         if (!this.construction.hasBlueprint(pid, "well-fountain")) {
            list.add("well-fountain");
         }

         if (residents >= 4 && !this.construction.hasBlueprint(pid, "town-square")) {
            list.add("town-square");
         }

         if (totalFarms >= 1 && state.food() >= 12 && !this.construction.hasBlueprint(pid, "granary")) {
            list.add("granary");
         }

         if (totalFarms >= 1 && state.food() < Math.max(26, residents * 3) && !this.construction.hasBlueprint(pid, "windmill")) {
            list.add("windmill");
         }

         if (this.construction.hasBlueprint(pid, "windmill") && state.food() < Math.max(30, residents * 3) && !this.construction.hasBlueprint(pid, "bakery")) {
            list.add("bakery");
         }

         if (totalFarms >= 2 && state.food() >= 30 && residents >= 8 && !this.construction.hasBlueprint(pid, "granary-mill")) {
            list.add("granary-mill");
         }

         if (tier >= 2 && totalFarms >= 1 && state.food() < residents * 4 && !this.construction.hasBlueprint(pid, "apiary-garden")) {
            list.add("apiary-garden");
         }

         int totalStock = state.wood() + state.stone() + state.iron() + state.food();
         if (totalStock >= 90 && !this.construction.hasBlueprint(pid, "warehouse")) {
            list.add("warehouse");
         }

         if ((state.iron() < 18 || tier >= 2 && residents >= 6) && !this.construction.hasBlueprint(pid, "smithy")) {
            list.add("smithy");
         }

         if (tier >= 2 && residents >= 10 && state.iron() >= 10 && !this.construction.hasBlueprint(pid, "blacksmith-yard")) {
            list.add("blacksmith-yard");
         }

         if ((residents >= 4 || state.unrest() >= 15) && !this.construction.hasBlueprint(pid, "guard-post")) {
            list.add("guard-post");
         }

         if ((state.unrest() >= 12 || residents >= 6) && !this.construction.hasBlueprint(pid, "magistrate-office")) {
            list.add("magistrate-office");
         }

         if ((state.unrest() >= 12 || residents >= 6) && !this.construction.hasBlueprint(pid, "jail-house")) {
            list.add("jail-house");
         }

         if ((tier >= 2 || polity.tier().maxHorseGuards() > 0) && !this.construction.hasBlueprint(pid, "stable-post")) {
            list.add("stable-post");
         }

         if ((state.unrest() >= 15 || state.approval() < 65 || residents >= 10) && !this.construction.hasBlueprint(pid, "tavern-inn")) {
            list.add("tavern-inn");
         }

         if ((state.unrest() >= 12 || state.approval() < 70 || tier >= 3) && !this.construction.hasBlueprint(pid, "chapel")) {
            list.add("chapel");
         }

         if (residents >= 8 && !this.construction.hasBlueprint(pid, "apothecary")) {
            list.add("apothecary");
         }

         if (residents >= 8 && tier >= 2 && !this.construction.hasBlueprint(pid, "archive-hall")) {
            list.add("archive-hall");
         }

         boolean needsWall = (fortify || tier >= 2 && residents >= 6) && this.hasUnbuiltPerimeterWallSlot(polity, world, wallBp);
         if (needsWall) {
            list.add(wallBp);
         }

         if (fortify || tier >= 2 && residents >= 7) {
            int[] wallBounds = this.computeSettlementWallBounds(polity, world);
            List<BuildFootprint> wallFootprints = this.construction.footprintsOf(pid);
            boolean realGateSlot = world != null && PerimeterWallSites.hasGateSlot(wallFootprints, perimeterWallEdges(wallBounds));
            boolean realWallCorner = world != null && PerimeterWallSites.hasWallCorner(wallFootprints, settlementCorners(wallBounds));
            if (realWallCorner && !this.construction.hasBlueprint(pid, "watchtower")) {
               list.add("watchtower");
            }

            if (realGateSlot && !this.construction.hasBlueprint(pid, "town-entrance")) {
               list.add("town-entrance");
            }

            if (realGateSlot && !this.construction.hasBlueprint(pid, "gatehouse")) {
               list.add("gatehouse");
            }

            if (tier >= 3 && residents >= 12 && realGateSlot && !this.construction.hasBlueprint(pid, "town-gate-keep")) {
               list.add("town-gate-keep");
            }

            if (fortify && !this.construction.hasBlueprint(pid, "barracks")) {
               list.add("barracks");
            }

            if (fortify && !this.construction.hasBlueprint(pid, "training-yard")) {
               list.add("training-yard");
            }
         }

         int desiredMarkets = Math.min(4, Math.max(0, residents / 6));
         if ((polity.treasury() >= 10L || residents >= 6) && this.countBlueprint(pid, "market-stall") < desiredMarkets) {
            list.add("market-stall");
         }

         if (tier >= 2 && (polity.treasury() >= 12L || residents >= 8) && !this.construction.hasBlueprint(pid, "trade-hall")) {
            list.add("trade-hall");
         }

         if (tier >= 2 && residents >= 8 && !this.construction.hasBlueprint(pid, "library")) {
            list.add("library");
         }

         if (tier >= 3 && residents >= 12) {
            if (!this.construction.hasBlueprint(pid, "town-hall")) {
               list.add("town-hall");
            }

            if (!this.construction.hasBlueprint(pid, "guild-hall")) {
               list.add("guild-hall");
            }

            if (!this.construction.hasBlueprint(pid, "war-hq")) {
               list.add("war-hq");
            }

            if (!this.construction.hasBlueprint(pid, "builders-hq")) {
               list.add("builders-hq");
            }

            if (!this.construction.hasBlueprint(pid, "bathhouse")) {
               list.add("bathhouse");
            }

            if (!this.construction.hasBlueprint(pid, "herbal-conservatory")) {
               list.add("herbal-conservatory");
            }

            if (!this.construction.hasBlueprint(pid, "courthouse")) {
               list.add("courthouse");
            }
         }

         if ((tier >= 2 || residents >= 6) && !this.construction.hasBlueprint(pid, "leader-house")) {
            list.add("leader-house");
         }

         if (tier >= 3
            && polity.treasury() >= 25L
            && this.construction.hasBlueprint(pid, "leader-house")
            && !this.construction.hasBlueprint(pid, "leader-villa")) {
            list.add("leader-villa");
         }

         if (tier >= 4
            && polity.treasury() >= 50L
            && this.construction.hasBlueprint(pid, "leader-villa")
            && !this.construction.hasBlueprint(pid, "leader-estate")) {
            list.add("leader-estate");
         }

         if (tier >= 4 && residents >= 16) {
            if (!this.construction.hasBlueprint(pid, "grand-library")) {
               list.add("grand-library");
            }

            if (!this.construction.hasBlueprint(pid, "treasury-hall")) {
               list.add("treasury-hall");
            }
         }

         if (tier >= 4 && residents >= 18) {
            if (!this.construction.hasBlueprint(pid, "cathedral")) {
               list.add("cathedral");
            }

            if (!this.construction.hasBlueprint(pid, "council-hall")) {
               list.add("council-hall");
            }

            if (!this.construction.hasBlueprint(pid, "grand-plaza")) {
               list.add("grand-plaza");
            }
         }

         if (tier >= 5 && residents >= 24 && !this.construction.hasBlueprint(pid, "senate-chamber")) {
            list.add("senate-chamber");
         }

         if (tier >= 6 && residents >= 28 && !this.construction.hasBlueprint(pid, "palace-keep")) {
            list.add("palace-keep");
         }

         if (state.government() == Government.THEOCRACY && !this.construction.hasBlueprint(pid, "memorial-obelisk")) {
            list.add("memorial-obelisk");
         }

         if (state.government() == Government.REPUBLIC && !this.construction.hasBlueprint(pid, "courthouse")) {
            list.add("courthouse");
         }

         if (lead != null) {
            if (lead.hasTrait(RulerTrait.ORGANIZER) && totalStock >= 140 && this.countBlueprint(pid, "warehouse") < 2) {
               list.add("warehouse");
            }

            if (lead.hasTrait(RulerTrait.TRADE_MEGALOMANIAC) && this.countBlueprint(pid, "market-stall") < Math.min(4, desiredMarkets + 1)) {
               list.add("market-stall");
            }

            if (lead.hasTrait(RulerTrait.ARCHITECT) && state.stone() >= 50 && !this.construction.hasBlueprint(pid, "clock-tower")) {
               list.add("clock-tower");
            }

            if ((lead.hasTrait(RulerTrait.ARCHITECT) || lead.hasTrait(RulerTrait.PIOUS))
               && state.stone() >= 40
               && !this.construction.hasBlueprint(pid, "memorial-obelisk")) {
               list.add("memorial-obelisk");
            }
         }

         if (totalFarms >= 1 && this.hasEarlyCore(polity)) {
            if (this.countBridges(pid) < maxCountForBlueprint(bridge, tier, fortify)
               && System.currentTimeMillis() >= this.nextBridgeProbeAt.getOrDefault(pid, 0L)) {
               list.add(bridge);
            }

            if (tier >= 2 && state.food() < residents * 4 && !this.construction.hasBlueprint(pid, "dock-pier")) {
               list.add("dock-pier");
            }

            if (hasRealMountainSite(world, polity)) {
               if (!this.construction.hasBlueprint(pid, "mountain-stair")) {
                  list.add("mountain-stair");
               }
            }

            if (hasMountainRelief(world, polity)) {
               if (tier >= 2 && !this.construction.hasBlueprint(pid, "aqueduct")) {
                  list.add("aqueduct");
               }

               if (tier >= 2 && !this.construction.hasBlueprint(pid, "viewing-platform")) {
                  list.add("viewing-platform");
               }

               if (tier >= 3 && !this.construction.hasBlueprint(pid, "sky-bridge")) {
                  list.add("sky-bridge");
               }
            }
         }

         int lampCap = Math.min(6, Math.max(1, residents / 4));
         if (builtCount >= 4 && this.countBlueprint(pid, "street-lamp") < lampCap) {
            list.add("street-lamp");
         }

         if (this.housingFirst(pid, residents)) {
            List<String> ordered = new ArrayList<>(chooseHousingBlueprints(1, tier, builtHomesCount));

            for (String bp : list) {
               if (!ordered.contains(bp)) {
                  ordered.add(bp);
               }
            }

            return ordered;
         }

         return new ArrayList<>(list);
      }
   }

   private static int maxCountForBlueprint(String bp, int tier, boolean fortify) {
      return switch (bp) {
         case "cottage", "house", "longhouse", "townhouse", "manor" -> 2 + tier;
         case "street-lamp" -> Math.min(6, Math.max(1, tier));
         case "market-stall" -> Math.min(4, Math.max(1, tier));
         case "tavern-inn", "well-fountain", "warehouse", "guard-post", "gatehouse" -> Math.min(2, Math.max(1, tier / 2));
         case "watchtower" -> Math.min(4, (fortify ? 2 : 1) + tier / 2);
         case "palisade", "stone-wall" -> requiredWallSegments(tier, fortify);
         case "timber-bridge", "stone-bridge" -> Math.min(2, Math.max(1, tier / 3));
         case "fisher-hut", "dock-pier" -> 1;
         case "town-gate-keep" -> Math.min(2, Math.max(1, tier / 3));
         case "border-post" -> Math.min(8, 3 + tier);
         default -> 1;
      };
   }

   public boolean scheduleMemorial(Polity polity, World world) {
      if (world == null || this.construction.hasBlueprint(polity.id(), "memorial-obelisk")) {
         return false;
      }

      this.pendingMemorials.add(polity.id());
      return true;
   }

   public static int requiredWallSegments(int tierLevel, boolean military) {
      int base = switch (tierLevel) {
         case 1 -> 16;
         case 2 -> 20;
         case 3 -> 24;
         case 4 -> 28;
         default -> 32;
      };
      return military ? Math.min(40, base + 4) : base;
   }

   private int countBlueprint(long polityId, String bp) {
      int count = 0;

      for (BuildFootprint fp : this.construction.footprintsOf(polityId)) {
         if (fp.blueprint().equals(bp)) {
            count++;
         }
      }

      return count;
   }

   private static boolean hasRealMountainSite(World world, Polity polity) {
      if (world == null) {
         return false;
      }

      int cx = (polity.centerChunkX() << 4) + 8;
      int cz = (polity.centerChunkZ() << 4) + 8;
      int maxRange = Math.min(72, Math.max(24, polity.radiusChunks() * 14));
      Map<Long, ChunkSnapshot> cache = new HashMap<>();

      for (int r = 14; r <= maxRange; r += 6) {
         for (int dx = -r; dx <= r; dx += 6) {
            for (int dz = -r; dz <= r; dz += 6) {
               if (Math.abs(dx) != r && Math.abs(dz) != r) {
                  continue;
               }

               int x = cx + dx;
               int z = cz + dz;
               if (world.isChunkLoaded(x >> 4, z >> 4)
                  && (TownPlanner.hasRealSlope(world, cache, x, z, true) || TownPlanner.hasRealSlope(world, cache, x, z, false))) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   private static boolean hasMountainRelief(World world, Polity polity) {
      if (world == null) {
         return false;
      }

      int cx = (polity.centerChunkX() << 4) + 8;
      int cz = (polity.centerChunkZ() << 4) + 8;
      int centerY = ConstructionService.naturalGroundY(world, cx, cz);
      int minY = centerY;
      int maxY = centerY;
      int[][] probes = new int[][]{{14, 0}, {-14, 0}, {0, 14}, {0, -14}, {22, 22}, {-22, -22}};

      for (int[] p : probes) {
         int px = cx + p[0];
         int pz = cz + p[1];
         if (world.isChunkLoaded(px >> 4, pz >> 4)) {
            int gy = ConstructionService.naturalGroundY(world, px, pz);
            minY = Math.min(minY, gy);
            maxY = Math.max(maxY, gy);
         }
      }

      return maxY - minY >= 5;
   }

   private boolean tryPlaceBlueprint(Polity polity, World world, String blueprint, int index) {
      int centerX = (polity.centerChunkX() << 4) + 8;
      int centerZ = (polity.centerChunkZ() << 4) + 8;
      if (blueprint.equals("road-segment") || blueprint.equals("paved-road")) {
         return false;
      }

      if (blueprint.equals("mountain-stair")) {
         return this.tryPlaceSlopeStair(polity, world, centerX, centerZ);
      }

      if (blueprint.equals("aqueduct")) {
         return this.tryPlaceAqueduct(polity, world, centerX, centerZ);
      }

      if (blueprint.equals("timber-bridge") || blueprint.equals("stone-bridge") || blueprint.equals("sky-bridge")) {
         return this.tryPlaceSpanBridge(polity, world, blueprint, centerX, centerZ);
      }

      if (blueprint.equals("palisade") || blueprint.equals("stone-wall")) {
         return this.tryPlaceFullPerimeterWall(polity, world, blueprint, centerX, centerZ);
      }

      if (blueprint.equals("street-lamp")) {
         long now = System.currentTimeMillis();
         if (now < this.nextLampProbeAt.getOrDefault(polity.id(), 0L)) {
            return false;
         }

         if (this.tryPlaceStreetLamp(polity, world, centerX, centerZ)) {
            return true;
         }

         this.nextLampProbeAt.put(polity.id(), now + 35000L);
         return false;
      } else if (!blueprint.equals("fisher-hut") && !blueprint.equals("dock-pier")) {
         if (!blueprint.equals("town-entrance") && !blueprint.equals("gatehouse") && !blueprint.equals("town-gate-keep")) {
            if (blueprint.equals("watchtower")) {
               int[] bounds = this.computeSettlementWallBounds(polity, world);
               int[][] corners = settlementCorners(bounds);
               List<BuildFootprint> wallFootprints = this.construction.footprintsOf(polity.id());

               for (int i = 0; i < corners.length; i++) {
                  int[] c = corners[(index + i) % corners.length];
                  int x = c[0];
                  int z = c[1];
                  if (!PerimeterWallSites.wallAtCorner(wallFootprints, x, z)) {
                     continue;
                  }

                  if (world.isChunkLoaded(x >> 4, z >> 4) && this.registry.claims(polity.id(), world.getUID(), x >> 4, z >> 4)) {
                     BlockFace facing = this.facingTowardStreet(polity, x, z, centerX, centerZ);
                     if (this.construction.isSiteClear(world, blueprint, x, z, facing)) {
                        int y = ConstructionService.naturalGroundY(world, x, z);

                        try {
                           if (this.construction.begin(polity, new Location(world, x, y, z), blueprint, facing) != null) {
                              return true;
                           }
                        } catch (IllegalArgumentException | SQLException var38) {
                        }
                     }
                  }
               }

               return false;
            } else {
               int[] range = TownPlanner.idealDistanceRange(blueprint);
               int stepSize = 5;
               int minRing = Math.max(1, range[0] / stepSize);
               int maxRing = Math.max(minRing + 3, Math.min(polity.radiusChunks() * 16 / stepSize, (range[1] + 8) / stepSize));
               List<BuildFootprint> existingFootprints = this.construction.footprintsOf(polity.id());
               List<HomeRecord> existingHomes = this.vanilla != null ? this.vanilla.homesOf(polity.id()) : List.of();
               Map<Long, ChunkSnapshot> cache = new HashMap<>();
               int bestX = Integer.MIN_VALUE;
               int bestZ = Integer.MIN_VALUE;
               BlockFace bestFacing = BlockFace.SOUTH;
               double bestScore = Double.NEGATIVE_INFINITY;
               int bestClearX = Integer.MIN_VALUE;
               int bestClearZ = Integer.MIN_VALUE;
               BlockFace bestClearFacing = BlockFace.SOUTH;
               double bestClearScore = Double.NEGATIVE_INFINITY;
               int validFound = 0;
               int probes = 0;
               int maxProbes = 56;
               int cursorOffset = Math.floorMod(this.nextSearchRing.getOrDefault(polity.id(), 0), Math.max(1, maxRing - minRing + 1));

               for (int off = 0; off <= maxRing - minRing && probes < maxProbes && validFound < 12; off++) {
                  int ring = minRing + (cursorOffset + off) % (maxRing - minRing + 1);
                  int step = ring * stepSize;

                  for (int dx = -step; dx <= step && probes < maxProbes && validFound < 12; dx += stepSize) {
                     for (int dz = -step; dz <= step && probes < maxProbes && validFound < 12; dz += stepSize) {
                        if (Math.abs(dx) == step || Math.abs(dz) == step) {
                           int x = centerX + dx;
                           int z = centerZ + dz;
                           if (world.isChunkLoaded(x >> 4, z >> 4) && this.registry.claims(polity.id(), world.getUID(), x >> 4, z >> 4)) {
                              probes++;
                              BlockFace facing = this.facingTowardStreet(polity, x, z, centerX, centerZ);
                              double score = TownPlanner.scoreSite(
                                 world, polity, cache, blueprint, x, z, facing, centerX, centerZ, existingFootprints, existingHomes
                              );
                              if (score != Double.NEGATIVE_INFINITY) {
                                 if (score > bestScore && this.construction.isSiteClear(world, blueprint, x, z, facing)) {
                                    bestScore = score;
                                    bestX = x;
                                    bestZ = z;
                                    bestFacing = facing;
                                    validFound++;
                                 } else if (score > bestClearScore
                                    && bestX == Integer.MIN_VALUE
                                    && this.construction.isSiteClearableByBuilders(world, blueprint, x, z, facing)) {
                                    bestClearScore = score;
                                    bestClearX = x;
                                    bestClearZ = z;
                                    bestClearFacing = facing;
                                 }
                              }
                           }
                        }
                     }
                  }
               }

               if (bestX != Integer.MIN_VALUE) {
                  int y = ConstructionService.naturalGroundY(world, bestX, bestZ);
                  int[] connHalf = BlueprintPlanner.footprintHalfExtents(blueprint, bestFacing);

                  if (this.canConnectBuildingToVillagePath(world, polity, bestX, bestZ, bestFacing, connHalf[0], connHalf[1])) {
                     try {
                        if (this.construction.begin(polity, new Location(world, bestX, y, bestZ), blueprint, bestFacing) != null) {
                           this.nextSearchRing.put(polity.id(), cursorOffset + 1);
                           this.connectBuildingToNearestVillagePath(world, polity, bestX, bestZ, bestFacing);
                           return true;
                        }
                     } catch (IllegalArgumentException | SQLException var39) {
                     }
                  }
               } else if (bestClearX != Integer.MIN_VALUE && !this.construction.hasActiveClearTask(polity.id())) {
                  this.construction.queueLandClearing(polity, world, blueprint, bestClearFacing, bestClearX, bestClearZ);
               }

               this.nextSearchRing.put(polity.id(), cursorOffset + 1);
               return false;
            }
         } else {
            List<int[]> gateSpots = this.realGateSpots(polity, world);
            int builtCount = this.countBlueprint(polity.id(), blueprint);

            for (int i = 0; i < gateSpots.size(); i++) {
               int[] gs = gateSpots.get((builtCount + i) % gateSpots.size());
               int x = gs[0];
               int z = gs[1];
               if (world.isChunkLoaded(x >> 4, z >> 4) && this.registry.claims(polity.id(), world.getUID(), x >> 4, z >> 4)) {
                  boolean eastWest = gs[2] == 1;
                  BlockFace gateFacing = eastWest ? BlockFace.EAST : BlockFace.SOUTH;
                  int[] gateHalf = BlueprintPlanner.footprintHalfExtents(blueprint, eastWest);
                  if (this.construction.isSiteClear(world, blueprint, x, z, eastWest)
                     && this.canConnectBuildingToVillagePath(world, polity, x, z, gateFacing, gateHalf[0], gateHalf[1])) {
                     int y = ConstructionService.naturalGroundY(world, x, z);

                     try {
                        if (this.construction.begin(polity, new Location(world, x, y, z), blueprint, eastWest) != null) {
                           this.connectBuildingToNearestVillagePath(world, polity, x, z, gateFacing);
                           return true;
                        }
                     } catch (IllegalArgumentException | SQLException var40) {
                     }
                  }
               }
            }

            return false;
         }
      } else {
         return this.tryPlaceShorelineBuilding(polity, world, blueprint, centerX, centerZ);
      }
   }

   private List<int[]> realGateSpots(Polity polity, World world) {
      List<int[]> spots = new ArrayList<>();

      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         String bp = fp.blueprint();
         if (!bp.equals("palisade") && !bp.equals("stone-wall")) {
            continue;
         }

         if (!fp.worldId().equals(world.getUID())) {
            continue;
         }

         int spanX = fp.maxX() - fp.minX();
         int spanZ = fp.maxZ() - fp.minZ();
         if (Math.max(spanX, spanZ) < 14) {
            continue;
         }

         int gx = (fp.minX() + fp.maxX()) / 2;
         int gz = (fp.minZ() + fp.maxZ()) / 2;
         int eastWest = spanX >= spanZ ? 0 : 1;
         boolean known = false;

         for (int[] spot : spots) {
            if (spot[0] == gx && spot[1] == gz) {
               known = true;
               break;
            }
         }

         if (!known) {
            spots.add(new int[]{gx, gz, eastWest});
         }
      }

      return spots;
   }

   private int[] computeSettlementWallBounds(Polity polity, World world) {
      long polityId = polity.id();
      int[] cached = this.lockedWallBounds.get(polityId);
      if (cached == null) {
         cached = this.loadWallBounds(polityId);
         if (cached == null) {
            cached = this.wallFootprintBounds(polityId);
         }

         if (cached != null) {
            this.lockedWallBounds.put(polityId, cached);
            this.saveWallBounds(polityId, cached);
         }
      }

      if (cached != null && this.hasWallFootprint(polityId)) {
         return cached;
      }

      int centerX = (polity.centerChunkX() << 4) + 8;
      int centerZ = (polity.centerChunkZ() << 4) + 8;
      int minX = centerX - 10;
      int maxX = centerX + 10;
      int minZ = centerZ - 10;
      int maxZ = centerZ + 10;

      for (long packed : this.registry.chunksOf(polityId)) {
         int cx = ChunkPos.unpackX(packed);
         int cz = ChunkPos.unpackZ(packed);
         minX = Math.min(minX, cx << 4);
         maxX = Math.max(maxX, (cx << 4) + 15);
         minZ = Math.min(minZ, cz << 4);
         maxZ = Math.max(maxZ, (cz << 4) + 15);
      }

      int[] desired = new int[]{minX, minZ, maxX, maxZ};
      if (cached == null || desired[0] < cached[0] || desired[1] < cached[1] || desired[2] > cached[2] || desired[3] > cached[3]) {
         this.lockedWallBounds.put(polityId, desired);
         this.saveWallBounds(polityId, desired);
      }

      return this.lockedWallBounds.get(polityId);
   }

   private boolean hasWallFootprint(long polityId) {
      for (BuildFootprint fp : this.construction.footprintsOf(polityId)) {
         if ("palisade".equals(fp.blueprint()) || "stone-wall".equals(fp.blueprint())) {
            return true;
         }
      }

      return false;
   }

   private int[] wallFootprintBounds(long polityId) {
      List<BuildFootprint> walls = new ArrayList<>();
      int minX = Integer.MAX_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int maxZ = Integer.MIN_VALUE;

      for (BuildFootprint fp : this.construction.footprintsOf(polityId)) {
         if (!"palisade".equals(fp.blueprint()) && !"stone-wall".equals(fp.blueprint())) {
            continue;
         }

         walls.add(fp);
         minX = Math.min(minX, fp.minX());
         minZ = Math.min(minZ, fp.minZ());
         maxX = Math.max(maxX, fp.maxX());
         maxZ = Math.max(maxZ, fp.maxZ());
      }

      if (walls.isEmpty() || maxX - minX < 8 || maxZ - minZ < 8) {
         return null;
      }

      int[] rect = new int[]{minX, minZ, maxX, maxZ};
      for (int[] edge : perimeterWallEdges(rect)) {
         if (!hasWallEdge(walls, edge)) {
            return null;
         }
      }

      return rect;
   }

   private static boolean hasWallEdge(List<BuildFootprint> walls, int[] edge) {
      int eMinX = Math.min(edge[0], edge[2]);
      int eMaxX = Math.max(edge[0], edge[2]);
      int eMinZ = Math.min(edge[1], edge[3]);
      int eMaxZ = Math.max(edge[1], edge[3]);

      for (BuildFootprint fp : walls) {
         if (fp.minX() == eMinX && fp.maxX() == eMaxX && fp.minZ() == eMinZ && fp.maxZ() == eMaxZ) {
            return true;
         }
      }

      return false;
   }

   private int[] loadWallBounds(long polityId) {
      try {
         String raw = this.store.loadRuntimeState(WALL_BOUNDS_NAMESPACE).get(Long.toString(polityId));
         if (raw == null) {
            return null;
         }

         String[] parts = raw.split(",");
         if (parts.length != 4) {
            return null;
         }

         int[] bounds = new int[4];
         for (int i = 0; i < 4; i++) {
            bounds[i] = Integer.parseInt(parts[i].trim());
         }

         return bounds[2] - bounds[0] >= 8 && bounds[3] - bounds[1] >= 8 ? bounds : null;
      } catch (SQLException | NumberFormatException ignored) {
         return null;
      }
   }

   private void saveWallBounds(long polityId, int[] bounds) {
      this.store.saveRuntimeState(
         WALL_BOUNDS_NAMESPACE, Map.of(Long.toString(polityId), bounds[0] + "," + bounds[1] + "," + bounds[2] + "," + bounds[3])
      );
   }

   private static int[][] settlementCorners(int[] bounds) {
      return new int[][]{{bounds[0], bounds[1]}, {bounds[2], bounds[1]}, {bounds[2], bounds[3]}, {bounds[0], bounds[3]}};
   }

   private static int[][] perimeterWallEdges(int[] bounds) {
      int minX = bounds[0];
      int minZ = bounds[1];
      int maxX = bounds[2];
      int maxZ = bounds[3];
      return new int[][]{
         {minX, minZ, maxX, minZ, 1, 1}, {minX, maxZ, maxX, maxZ, 1, 1}, {minX, minZ + 1, minX, maxZ - 1, 0, 0}, {maxX, minZ + 1, maxX, maxZ - 1, 0, 0}
      };
   }

   private static boolean hasContinuousWallEdge(List<BuildFootprint> existing, int[] edge, String wallBp) {
      int eMinX = Math.min(edge[0], edge[2]);
      int eMaxX = Math.max(edge[0], edge[2]);
      int eMinZ = Math.min(edge[1], edge[3]);
      int eMaxZ = Math.max(edge[1], edge[3]);

      for (BuildFootprint fp : existing) {
         if (fp.blueprint().equals(wallBp) && fp.minX() == eMinX && fp.maxX() == eMaxX && fp.minZ() == eMinZ && fp.maxZ() == eMaxZ) {
            return true;
         }
      }

      return false;
   }

   private boolean hasUnbuiltPerimeterWallSlot(Polity polity, World world, String wallBp) {
      if (world == null) {
         return false;
      }

      int[] bounds = this.computeSettlementWallBounds(polity, world);
      List<BuildFootprint> existing = this.construction.footprintsOf(polity.id());

      for (int[] edge : perimeterWallEdges(bounds)) {
         int midX = (edge[0] + edge[2]) / 2;
         int midZ = (edge[1] + edge[3]) / 2;
         if (world.isChunkLoaded(midX >> 4, midZ >> 4) && !hasContinuousWallEdge(existing, edge, wallBp)) {
            return true;
         }
      }

      return false;
   }

   private boolean tryPlaceFullPerimeterWall(Polity polity, World world, String wallBp, int centerX, int centerZ) {
      int[] bounds = this.computeSettlementWallBounds(polity, world);
      this.lockedWallBounds.putIfAbsent(polity.id(), bounds);
      List<BuildFootprint> existing = this.construction.footprintsOf(polity.id());
      int baseY = perimeterWallBaseY(world, bounds);

      for (int[] edge : perimeterWallEdges(bounds)) {
         if (!hasContinuousWallEdge(existing, edge, wallBp)) {
            int midX = (edge[0] + edge[2]) / 2;
            int midZ = (edge[1] + edge[3]) / 2;
            if (world.isChunkLoaded(midX >> 4, midZ >> 4)) {
               try {
                  if (this.construction.beginWallEdge(polity, world, wallBp, edge[0], edge[1], edge[2], edge[3], edge[4] == 1, edge[5] == 1, true, baseY) != null) {
                     return true;
                  }
               } catch (IllegalArgumentException | SQLException var15) {
               }
            }
         }
      }

      return false;
   }

   private static int perimeterWallBaseY(World world, int[] bounds) {
      int minX = bounds[0];
      int minZ = bounds[1];
      int maxX = bounds[2];
      int maxZ = bounds[3];
      List<Integer> ys = new ArrayList<>();

      for (int x = minX; x <= maxX; x += 4) {
         if (world.isChunkLoaded(x >> 4, minZ >> 4)) {
            ys.add(ConstructionService.naturalGroundY(world, x, minZ));
         }

         if (world.isChunkLoaded(x >> 4, maxZ >> 4)) {
            ys.add(ConstructionService.naturalGroundY(world, x, maxZ));
         }
      }

      for (int z = minZ; z <= maxZ; z += 4) {
         if (world.isChunkLoaded(minX >> 4, z >> 4)) {
            ys.add(ConstructionService.naturalGroundY(world, minX, z));
         }

         if (world.isChunkLoaded(maxX >> 4, z >> 4)) {
            ys.add(ConstructionService.naturalGroundY(world, maxX, z));
         }
      }

      if (ys.isEmpty()) {
         return ConstructionService.naturalGroundY(world, (minX + maxX) / 2, (minZ + maxZ) / 2);
      }

      return WallAltitude.median(ys.stream().mapToInt(Integer::intValue).toArray());
   }

   private static boolean isVillagePathMaterial(Material m) {
      return m == Material.DIRT_PATH
         || m == Material.GRAVEL
         || m == Material.COBBLESTONE
         || m == Material.MOSSY_COBBLESTONE
         || m == Material.SMOOTH_SANDSTONE
         || m == Material.PACKED_MUD;
   }

   private boolean connectBuildingToNearestVillagePath(World world, Polity polity, int bx, int bz, BlockFace facing) {
      if (this.tryConnectBuildingToVillagePath(world, polity, bx, bz, facing)) {
         return true;
      }

      LinkedHashMap<Long, int[]> pending = this.pendingPathConnects.computeIfAbsent(polity.id(), k -> new LinkedHashMap<>());
      pending.putIfAbsent(pathConnectKey(bx, bz, facing.ordinal()), new int[]{bx, bz, facing.ordinal()});
      return false;
   }

   private static long pathConnectKey(int bx, int bz, int facingOrdinal) {
      return packXZ(bx, bz) * 5L + facingOrdinal;
   }

   private void drainPendingPathConnects(Polity polity, World world) {
      LinkedHashMap<Long, int[]> pending = this.pendingPathConnects.computeIfAbsent(polity.id(), k -> new LinkedHashMap<>());
      List<int[]> remembered = new ArrayList<>(pending.values());
      List<int[]> derived = this.derivePendingPathConnects(polity, world);
      List<int[]> merged = PendingPathQueue.merge(remembered, derived);
      BlockFace[] faces = BlockFace.values();
      List<int[]> survivors = PendingPathQueue.retryAll(
         merged,
         entry -> this.buildingStillExists(polity, entry[0], entry[1]),
         entry -> {
            BlockFace pf = entry[2] >= 0 && entry[2] < faces.length ? faces[entry[2]] : BlockFace.SOUTH;
            return this.tryConnectBuildingToVillagePath(world, polity, entry[0], entry[1], pf);
         }
      );
      pending.clear();

      for (int[] entry : survivors) {
         pending.put(pathConnectKey(entry[0], entry[1], entry[2]), entry);
      }
   }

   private boolean buildingStillExists(Polity polity, int bx, int bz) {
      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         String bp = fp.blueprint();
         if (!bp.equals("road-segment") && !bp.equals("paved-road") && fp.containsXZ(bx, bz, 2)) {
            return true;
         }
      }

      return false;
   }

   private List<int[]> derivePendingPathConnects(Polity polity, World world) {
      List<int[]> derived = new ArrayList<>();
      int centerX = (polity.centerChunkX() << 4) + 8;
      int centerZ = (polity.centerChunkZ() << 4) + 8;

      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         String bp = fp.blueprint();
         if (PathConnectivity.chainExempt(bp)) {
            continue;
         }

         if (!fp.worldId().equals(world.getUID()) || !world.isChunkLoaded(fp.centerX() >> 4, fp.centerZ() >> 4)) {
            continue;
         }

         if (this.footprintHasChain(world, fp)) {
            continue;
         }

         BlockFace facing = this.facingTowardStreet(polity, fp.centerX(), fp.centerZ(), centerX, centerZ);
         derived.add(new int[]{fp.centerX(), fp.centerZ(), facing.ordinal(), 0});
      }

      return derived;
   }

   private boolean footprintHasChain(World world, BuildFootprint fp) {
      int[][] ring = TownPlanner.ringCells(fp.minX(), fp.minZ(), fp.maxX(), fp.maxZ(), 1);

      for (int[] cell : ring) {
         int x = cell[0];
         int z = cell[1];
         if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            continue;
         }

         int gy = ConstructionService.naturalGroundY(world, x, z);
         Material ground = world.getBlockAt(x, gy - 1, z).getType();
         if (RoadStandard.isRoadSurface(ground)) {
            return true;
         }
      }

      return false;
   }

   private int[] buildingFrontCell(Polity polity, int bx, int bz, BlockFace facing) {
      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         String bp = fp.blueprint();
         if (!bp.equals("road-segment")
            && !bp.equals("paved-road")
            && !bp.equals("street-lamp")
            && fp.containsXZ(bx, bz, 0)) {
            return TownPlanner.footprintEdgeOutside(fp.minX(), fp.minZ(), fp.maxX(), fp.maxZ(), bx, bz, facing);
         }
      }

      return new int[]{bx + facing.getModX() * 4, bz + facing.getModZ() * 4};
   }

   private record VillagePathPlan(int startX, int startZ, int targetX, int targetZ, Material matchMat, List<int[]> path, Map<Long, ChunkSnapshot> cache) {
   }

   public boolean canConnectBuildingToVillagePath(World world, Polity polity, int bx, int bz, BlockFace facing) {
      return this.villagePathIsBuildable(world, polity, this.planVillagePath(world, polity, this.buildingFrontCell(polity, bx, bz, facing), null));
   }

   public boolean canConnectBuildingToVillagePath(World world, Polity polity, int bx, int bz, BlockFace facing, int halfX, int halfZ) {
      int[] front = TownPlanner.footprintEdgeOutside(bx - halfX, bz - halfZ, bx + halfX, bz + halfZ, bx, bz, facing);
      int[] exclude = new int[]{bx - halfX, bz - halfZ, bx + halfX, bz + halfZ};
      return this.villagePathIsBuildable(world, polity, this.planVillagePath(world, polity, front, exclude));
   }

   private boolean villagePathIsBuildable(World world, Polity polity, ExpansionService.VillagePathPlan plan) {
      if (plan == null) {
         return false;
      }

      boolean[] laid = new boolean[plan.path().size()];

      for (int i = 0; i < plan.path().size(); i++) {
         int[] pt = plan.path().get(i);
         laid[i] = this.canPaintPathCell(world, polity, plan.cache(), pt[0], pt[1]);
      }

      return PathConnectivity.connects(plan.path(), laid, plan.startX(), plan.startZ(), plan.targetX(), plan.targetZ());
   }

   private void paintPathShoulders(World world, Polity polity, ExpansionService.VillagePathPlan plan, int index, Material bridgeWood) {
      List<int[]> path = plan.path();
      int[] prev = path.get(Math.max(0, index - 1));
      int[] next = path.get(Math.min(path.size() - 1, index + 1));
      int dx = next[0] - prev[0];
      int dz = next[1] - prev[1];
      int sx = Math.abs(dx) >= Math.abs(dz) ? 0 : 1;
      int sz = Math.abs(dx) >= Math.abs(dz) ? 1 : 0;
      int[] pt = path.get(index);
      if (pt[0] == plan.startX() && pt[1] == plan.startZ()) {
         return;
      }

      for (int side = -1; side <= 1; side += 2) {
         int qx = pt[0] + sx * side;
         int qz = pt[1] + sz * side;
         if (snapIsWater(world, plan.cache(), qx, qz)) {
            if (this.canPaintPathCell(world, polity, plan.cache(), qx, qz)) {
               this.paintWaterFootbridgeBlock(world, polity, qx, qz, bridgeWood);
            }
         } else {
            this.paintPathBlockIfNatural(world, polity, qx, qz, plan.matchMat());
         }
      }
   }

   private boolean tryConnectBuildingToVillagePath(World world, Polity polity, int bx, int bz, BlockFace facing) {
      ExpansionService.VillagePathPlan plan = this.planVillagePath(world, polity, this.buildingFrontCell(polity, bx, bz, facing), null);
      if (plan == null) {
         return false;
      }

      for (int[] pt : plan.path()) {
         if (!this.canPaintPathCell(world, polity, plan.cache(), pt[0], pt[1])) {
            return false;
         }
      }

      Material bridgeWood = biomeBridgePlank(world, plan.startX(), plan.startZ());
      boolean[] laid = new boolean[plan.path().size()];

      for (int i = 0; i < plan.path().size(); i++) {
         int[] pt = plan.path().get(i);
         int px = pt[0];
         int pz = pt[1];
         laid[i] = snapIsWater(world, plan.cache(), px, pz)
            ? this.paintWaterFootbridgeBlock(world, polity, px, pz, bridgeWood)
            : this.paintPathBlockIfNatural(world, polity, px, pz, plan.matchMat());
         this.paintPathShoulders(world, polity, plan, i, bridgeWood);
      }

      return PathConnectivity.connects(plan.path(), laid, plan.startX(), plan.startZ(), plan.targetX(), plan.targetZ());
   }

   private ExpansionService.VillagePathPlan planVillagePath(World world, Polity polity, int[] front, int[] excludeRect) {
      int startX = front[0];
      int startZ = front[1];
      int maxRadius = 22;
      Map<Long, ChunkSnapshot> cache = new HashMap<>();
      int targetX = Integer.MIN_VALUE;
      int targetZ = Integer.MIN_VALUE;
      Material matchMat = biomePathMaterial(world, startX, startZ);
      double bestDistSq = Double.MAX_VALUE;

      for (int r = 2; r <= maxRadius; r++) {
         for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
               if (Math.abs(dx) == r || Math.abs(dz) == r) {
                  int x = startX + dx;
                  int z = startZ + dz;
                  int cx = x >> 4;
                  int cz = z >> 4;
                  if (world.isChunkLoaded(cx, cz)) {
                     long ck = (long)cx << 32 | cz & 4294967295L;
                     ChunkSnapshot snap = cache.computeIfAbsent(ck, k -> world.getChunkAt(cx, cz).getChunkSnapshot(true, false, false));
                     int lx = x & 15;
                     int lz = z & 15;
                     int hy = Math.max(world.getMinHeight() + 1, Math.min(world.getMaxHeight() - 2, snap.getHighestBlockYAt(lx, lz)));
                     Material top = snap.getBlockType(lx, hy, lz);
                     Material below = snap.getBlockType(lx, hy - 1, lz);
                     Material found = isVillagePathMaterial(top) ? top : (isVillagePathMaterial(below) ? below : null);
                     if (found != null) {
                        double dSq = dx * dx + dz * dz;
                        if (dSq < bestDistSq) {
                           bestDistSq = dSq;
                           targetX = x;
                           targetZ = z;
                           matchMat = biomePathMaterial(world, x, z);
                        }
                     }
                  }
               }
            }
         }

         if (targetX != Integer.MIN_VALUE) {
            break;
         }
      }

      if (targetX == Integer.MIN_VALUE) {
         for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
            String bp = fp.blueprint();
            if (bp.equals("town-square")
               || bp.equals("grand-plaza")
               || bp.equals("town-entrance")
               || bp.equals("gatehouse")
               || bp.equals("town-gate-keep")
               || bp.equals("notice-kiosk")
               || bp.equals("guild-hall")
               || bp.equals("timber-bridge")
               || bp.equals("stone-bridge")
               || bp.equals("sky-bridge")
               || bp.equals("mountain-stair")
               || bp.equals("aqueduct")) {
               int[] edge = TownPlanner.footprintNearEdge(fp.minX(), fp.minZ(), fp.maxX(), fp.maxZ(), startX, startZ);
               int dx = edge[0] - startX;
               int dz = edge[1] - startZ;
               double dSq = dx * dx + dz * dz;
               if (dSq > 4.0 && dSq <= 784.0 && dSq < bestDistSq) {
                  bestDistSq = dSq;
                  targetX = edge[0];
                  targetZ = edge[1];
                  matchMat = biomePathMaterial(world, startX, startZ);
               }
            }
         }
      }

      if (targetX == Integer.MIN_VALUE) {
         int centerTx = (polity.centerChunkX() << 4) + 8;
         int centerTz = (polity.centerChunkZ() << 4) + 8;
         int cdx = centerTx - startX;
         int cdz = centerTz - startZ;
         if (cdx * cdx + cdz * cdz > 4 && cdx * cdx + cdz * cdz <= 2304) {
            targetX = centerTx;
            targetZ = centerTz;
            matchMat = biomePathMaterial(world, startX, startZ);
         }
      }

      if (targetX == Integer.MIN_VALUE) {
         return null;
      }

      List<int[]> path = this.findAdaptiveRoadPath(world, polity, cache, startX, startZ, targetX, targetZ, excludeRect);
      if (path.isEmpty() || !TownPlanner.pathCellsAreContiguous(path)) {
         return null;
      }

      if (excludeRect != null) {
         for (int[] pt : path) {
            if (pt[0] >= excludeRect[0] && pt[0] <= excludeRect[2] && pt[1] >= excludeRect[1] && pt[1] <= excludeRect[3]) {
               return null;
            }
         }
      }

      return new ExpansionService.VillagePathPlan(startX, startZ, targetX, targetZ, matchMat, path, cache);
   }

   private boolean canPaintPathCell(World world, Polity polity, Map<Long, ChunkSnapshot> cache, int x, int z) {
      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
         return false;
      }

      if (snapIsWater(world, cache, x, z)) {
         int topY = world.getHighestBlockYAt(x, z);
         Block surface = world.getBlockAt(x, topY, z);
         if (surface.getType() == Material.WATER) {
            return !this.construction.isStructureBlock(world.getBlockAt(x, topY + 1, z).getLocation());
         }

         Material sm = surface.getType();
         return TownPlanner.isPathGround(sm) || RoadStandard.isRoadSurface(sm);
      }

      int gy = ConstructionService.naturalGroundY(world, x, z);
      Block ground = world.getBlockAt(x, gy - 1, z);
      Material gm = ground.getType();
      if (RoadStandard.isRoadSurface(gm)) {
         return true;
      }

      if (!TownPlanner.isPathGround(gm)) {
         return false;
      }

      if (this.construction.isStructureBlock(ground.getLocation()) || this.insideForeignFootprint(polity, x, z)) {
         return false;
      }

      if (this.vanilla != null && this.vanilla.overlapsHomeOrDoorway(world.getUID(), x, z, x, z, 0)) {
         return false;
      }

      Material am = world.getBlockAt(x, gy, z).getType();
      return !Tag.CROPS.isTagged(am)
         && !Tag.DOORS.isTagged(am)
         && !Tag.BEDS.isTagged(am)
         && am != Material.WATER
         && am != Material.LAVA
         && !am.isSolid();
   }

   private List<int[]> findAdaptiveRoadPath(World world, Polity polity, Map<Long, ChunkSnapshot> cache, int startX, int startZ, int goalX, int goalZ, int[] excludeRect) {
      if (Math.abs(goalX - startX) + Math.abs(goalZ - startZ) > PathConnectivity.MAX_LEG) {
         return List.of();
      }

      int minH = world.getMinHeight();
      int maxH = world.getMaxHeight();
      int startY = snapGroundY(world, cache, startX, startZ, minH, maxH, 64);
      PriorityQueue<ExpansionService.RoadNode> open = new PriorityQueue<>(Comparator.comparingDouble(ExpansionService.RoadNode::fCost));
      Map<Long, Double> bestG = new HashMap<>();
      List<BuildFootprint> footprints = this.construction.footprintsOf(polity.id());
      open.add(new ExpansionService.RoadNode(startX, startZ, startY, 0.0, Math.abs(goalX - startX) + Math.abs(goalZ - startZ), null));
      bestG.put(packXZ(startX, startZ), 0.0);
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
      ExpansionService.RoadNode reached = null;
      int expansions = 0;

      while (!open.isEmpty() && expansions++ < PathConnectivity.MAX_EXPANSIONS * 3) {
         ExpansionService.RoadNode cur = open.poll();
         if (TownPlanner.pathReachesGoal(cur.x, cur.z, goalX, goalZ)) {
            reached = cur;
            break;
         }

         for (int[] d : dirs) {
            int nx = cur.x + d[0];
            int nz = cur.z + d[1];
            if (world.isChunkLoaded(nx >> 4, nz >> 4)
               && this.registry.claims(polity.id(), world.getUID(), nx >> 4, nz >> 4)
               && (this.vanilla == null || !this.vanilla.overlapsHomeOrDoorway(world.getUID(), nx, nz, nx, nz, 0))) {
               boolean excluded = excludeRect != null
                  && nx >= excludeRect[0]
                  && nx <= excludeRect[2]
                  && nz >= excludeRect[1]
                  && nz <= excludeRect[3]
                  && !(nx == goalX && nz == goalZ);
               if (!excluded && !hitsStructureFootprint(footprints, nx, nz)) {
                  int ny = snapGroundY(world, cache, nx, nz, minH, maxH, cur.y);
                  int dy = Math.abs(ny - cur.y);
                  if (dy <= RoadStandard.MAX_STEP_RISE) {
                     boolean water = snapIsWater(world, cache, nx, nz);
                     double stepCost = 1.0 + dy * 2.5;
                     if (water) {
                        stepCost += 4.5;
                     } else {
                        ChunkSnapshot snap = snapAt(world, cache, nx, nz);
                        if (snap != null && ny > minH + 1 && isVillagePathMaterial(snap.getBlockType(nx & 15, ny - 1, nz & 15))) {
                           stepCost = 0.45;
                        }
                     }

                     double ng = cur.g + stepCost;
                     long key = packXZ(nx, nz);
                     if (ng < bestG.getOrDefault(key, Double.MAX_VALUE)) {
                        bestG.put(key, ng);
                        double h = Math.abs(goalX - nx) + Math.abs(goalZ - nz);
                        open.add(new ExpansionService.RoadNode(nx, nz, ny, ng, ng + h * 1.15, cur));
                     }
                  }
               }
            }
         }
      }

      ExpansionService.RoadNode tail = reached;
      if (tail == null) {
         return List.of();
      }

      List<int[]> result = new ArrayList<>();

      for (ExpansionService.RoadNode n = tail; n != null; n = n.parent) {
         result.add(new int[]{n.x, n.z});
      }

      Collections.reverse(result);
      return result;
   }

   private static boolean hitsStructureFootprint(List<BuildFootprint> footprints, int x, int z) {
      for (BuildFootprint fp : footprints) {
         String bp = fp.blueprint();
         if (!bp.equals("road-segment")
            && !bp.equals("paved-road")
            && !bp.equals("town-entrance")
            && !bp.equals("gatehouse")
            && !bp.equals("town-gate-keep")
            && fp.containsXZ(x, z, 0)) {
            return true;
         }
      }

      return false;
   }

   private static long packXZ(int x, int z) {
      return (long)x << 32 | z & 4294967295L;
   }

   private static ChunkSnapshot snapAt(World world, Map<Long, ChunkSnapshot> cache, int x, int z) {
      int cx = x >> 4;
      int cz = z >> 4;
      if (!world.isChunkLoaded(cx, cz)) {
         return null;
      }

      long ck = (long)cx << 32 | cz & 4294967295L;
      return cache.computeIfAbsent(ck, k -> world.getChunkAt(cx, cz).getChunkSnapshot(true, false, false));
   }

   private static int snapGroundY(World world, Map<Long, ChunkSnapshot> cache, int x, int z, int minH, int maxH, int fallback) {
      ChunkSnapshot snap = snapAt(world, cache, x, z);
      return snap == null ? fallback : ConstructionService.naturalGroundY(snap, x & 15, z & 15, minH, maxH);
   }

   private static boolean snapIsWater(World world, Map<Long, ChunkSnapshot> cache, int x, int z) {
      ChunkSnapshot snap = snapAt(world, cache, x, z);
      if (snap == null) {
         return false;
      }

      int hy = Math.max(world.getMinHeight() + 1, Math.min(world.getMaxHeight() - 2, snap.getHighestBlockYAt(x & 15, z & 15)));
      return TownPlanner.isWaterColumn(snap, x & 15, z & 15, hy, world.getMinHeight() + 1);
   }

   private static Material biomeBridgePlank(World world, int x, int z) {
      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
         return Material.OAK_SLAB;
      } else {
         int gy = ConstructionService.naturalGroundY(world, x, z);
         String name = world.getBiome(x, gy, z).getKey().getKey();
         if (name.contains("taiga") || name.contains("snow") || name.contains("grove")) {
            return Material.SPRUCE_SLAB;
         } else if (name.contains("birch")) {
            return Material.BIRCH_SLAB;
         } else if (name.contains("desert") || name.contains("savanna")) {
            return Material.ACACIA_SLAB;
         } else if (name.contains("jungle")) {
            return Material.JUNGLE_SLAB;
         } else if (name.contains("cherry")) {
            return Material.CHERRY_SLAB;
         } else {
            return !name.contains("swamp") && !name.contains("mangrove") ? Material.OAK_SLAB : Material.MANGROVE_SLAB;
         }
      }
   }

   private boolean paintWaterFootbridgeBlock(World world, Polity polity, int x, int z, Material slabMat) {
      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
         return false;
      }

      int topY = world.getHighestBlockYAt(x, z);
      Block surface = world.getBlockAt(x, topY, z);
      if (surface.getType() == Material.WATER) {
         Block deck = world.getBlockAt(x, topY + 1, z);
         if (this.construction.isStructureBlock(deck.getLocation())) {
            return false;
         }

         if (deck.getType().isAir()) {
            deck.setType(slabMat, false);
         }

         return true;
      }

      return TownPlanner.isPathGround(surface.getType()) || RoadStandard.isRoadSurface(surface.getType());
   }

   static Material biomePathMaterial(World world, int x, int z) {
      return RoadStandard.dirtSurface();
   }

   static boolean roadStepAllowed(boolean hitsFootprint, int fromY, int toY) {
      return !hitsFootprint && !RoadStandard.stepIsSteep(fromY, toY);
   }

   private boolean insideForeignFootprint(Polity polity, int x, int z) {
      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         if (RoadStandard.isBuildingFootprint(fp.blueprint()) && fp.containsXZ(x, z, 0)) {
            return true;
         }
      }

      return false;
   }

   private void connectSpanApproaches(World world, Polity polity, int x, int z, BlockFace facing, int[] half) {
      boolean ew = facing == BlockFace.EAST || facing == BlockFace.WEST;
      int minBound = ew ? x - half[0] : z - half[1];
      int maxBound = ew ? x + half[0] : z + half[1];

      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         if (fp.worldId().equals(world.getUID())
            && fp.minX() <= x
            && fp.maxX() >= x
            && fp.minZ() <= z
            && fp.maxZ() >= z
            && !fp.blueprint().equals("road-segment")
            && !fp.blueprint().equals("paved-road")) {
            minBound = ew ? fp.minX() : fp.minZ();
            maxBound = ew ? fp.maxX() : fp.maxZ();
            break;
         }
      }

      int ax = ew ? minBound - 1 : x;
      int az = ew ? z : minBound - 1;
      int bx = ew ? maxBound + 1 : x;
      int bz = ew ? z : maxBound + 1;
      Material mat = biomePathMaterial(world, x, z);
      this.paintPathBlockIfNatural(world, polity, ax, az, mat);
      this.paintPathBlockIfNatural(world, polity, bx, bz, mat);
      Map<Long, ChunkSnapshot> cache = new HashMap<>();
      Material bridgeWood = biomeBridgePlank(world, ax, az);
      int outX = ew ? (ax < x ? -1 : 1) : 0;
      int outZ = ew ? 0 : (az < z ? -1 : 1);

      for (int step = 1; step <= 3; step++) {
         this.paintSpanApproachCell(world, polity, cache, ax + outX * step, az + outZ * step, mat, bridgeWood);
         this.paintSpanApproachCell(world, polity, cache, bx - outX * step, bz - outZ * step, mat, bridgeWood);
      }

      this.connectBuildingToNearestVillagePath(world, polity, ax, az, ew ? BlockFace.WEST : BlockFace.NORTH);
      this.connectBuildingToNearestVillagePath(world, polity, bx, bz, ew ? BlockFace.EAST : BlockFace.SOUTH);
   }

   private void paintSpanApproachCell(World world, Polity polity, Map<Long, ChunkSnapshot> cache, int x, int z, Material pathMat, Material bridgeWood) {
      if (snapIsWater(world, cache, x, z)) {
         this.paintWaterFootbridgeBlock(world, polity, x, z, bridgeWood);
      } else {
         this.paintPathBlockIfNatural(world, polity, x, z, pathMat);
      }
   }

   private boolean paintPathBlockIfNatural(World world, Polity polity, int x, int z, Material pathMat) {
      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
         return false;
      }

      int gy = ConstructionService.naturalGroundY(world, x, z);
      Block ground = world.getBlockAt(x, gy - 1, z);
      Material gm = ground.getType();
      if (RoadStandard.isRoadSurface(gm)) {
         if (RoadStandard.isDirtRoad(gm) && this.roadModernization != null) {
            this.roadModernization.register(polity.id(), world.getUID(), x, ground.getY(), z);
         }

         return true;
      }

      if (!TownPlanner.isPathGround(gm)) {
         return false;
      }

      if (this.construction.isStructureBlock(ground.getLocation()) || this.insideForeignFootprint(polity, x, z)) {
         return false;
      }

      if (this.vanilla != null && this.vanilla.overlapsHomeOrDoorway(world.getUID(), x, z, x, z, 0)) {
         return false;
      }

      Block above = world.getBlockAt(x, gy, z);
      Material am = above.getType();
      if (Tag.CROPS.isTagged(am)
         || Tag.DOORS.isTagged(am)
         || Tag.BEDS.isTagged(am)
         || am == Material.WATER
         || am == Material.LAVA
         || am.isSolid()) {
         return false;
      }

      ground.setType(pathMat, false);
      if (RoadStandard.isDirtRoad(ground.getType()) && this.roadModernization != null) {
         this.roadModernization.register(polity.id(), world.getUID(), x, ground.getY(), z);
      }

      if (!am.isAir() && (Tag.FLOWERS.isTagged(am) || am.name().contains("GRASS") || am.name().contains("FERN"))) {
         above.setType(Material.AIR, false);
      }

      return true;
   }

   private BlockFace facingTowardStreet(Polity polity, int x, int z, int centerX, int centerZ) {
      int targetX = centerX;
      int targetZ = centerZ;
      double bestDistSq = Double.MAX_VALUE;

      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         String bp = fp.blueprint();
         if (bp.equals("town-square")
            || bp.equals("grand-plaza")
            || bp.equals("town-entrance")
            || bp.equals("gatehouse")
            || bp.equals("town-gate-keep")
            || bp.equals("guild-hall")) {
            double dSq = Math.pow(fp.centerX() - x, 2.0) + Math.pow(fp.centerZ() - z, 2.0);
            if (dSq > 4.0 && dSq < 900.0 && dSq < bestDistSq) {
               bestDistSq = dSq;
               targetX = fp.centerX();
               targetZ = fp.centerZ();
            }
         }
      }

      int dx = targetX - x;
      int dz = targetZ - z;
      if (Math.abs(dx) >= Math.abs(dz)) {
         return dx >= 0 ? BlockFace.EAST : BlockFace.WEST;
      } else {
         return dz >= 0 ? BlockFace.SOUTH : BlockFace.NORTH;
      }
   }

   private boolean tryPlaceSlopeStair(Polity polity, World world, int centerX, int centerZ) {
      int maxRange = Math.min(72, Math.max(24, polity.radiusChunks() * 14));
      int minH = world.getMinHeight();
      int maxH = world.getMaxHeight();
      Map<Long, ChunkSnapshot> cache = new HashMap<>();
      List<BuildFootprint> footprints = this.construction.footprintsOf(polity.id());
      List<HomeRecord> homes = this.vanilla != null ? this.vanilla.homesOf(polity.id()) : List.of();
      int bestX = Integer.MIN_VALUE;
      int bestZ = Integer.MIN_VALUE;
      int bestY = 64;
      BlockFace bestFacing = BlockFace.EAST;
      double bestScore = Double.NEGATIVE_INFINITY;
      int probes = 0;

      for (int r = 14; r <= maxRange && probes < 56; r += 6) {
         for (int dx = -r; dx <= r && probes < 56; dx += 6) {
            for (int dz = -r; dz <= r && probes < 56; dz += 6) {
               if (Math.abs(dx) == r || Math.abs(dz) == r) {
                  int x = centerX + dx;
                  int z = centerZ + dz;
                  if (world.isChunkLoaded(x >> 4, z >> 4) && this.registry.claims(polity.id(), world.getUID(), x >> 4, z >> 4)) {
                     probes++;
                     int cY = snapGroundY(world, cache, x, z, minH, maxH, 64);
                     int dEW = Math.abs(snapGroundY(world, cache, x + 9, z, minH, maxH, cY) - snapGroundY(world, cache, x - 9, z, minH, maxH, cY));
                     int dNS = Math.abs(snapGroundY(world, cache, x, z + 9, minH, maxH, cY) - snapGroundY(world, cache, x, z - 9, minH, maxH, cY));
                     if (Math.max(dEW, dNS) >= TownPlanner.MOUNTAIN_MIN_RISE - 2) {
                        boolean ew = dEW >= dNS;
                        BlockFace facing = ew ? BlockFace.EAST : BlockFace.SOUTH;
                        if (TownPlanner.hasRealSlope(world, cache, x, z, ew)) {
                           double score = TownPlanner.scoreSite(world, polity, cache, "mountain-stair", x, z, facing, centerX, centerZ, footprints, homes)
                              + Math.max(dEW, dNS) * 3.0;
                           if (!(score <= bestScore) && this.construction.isSiteClear(world, "mountain-stair", x, z, facing)) {
                              bestScore = score;
                              bestX = x;
                              bestZ = z;
                              bestY = cY;
                              bestFacing = facing;
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      if (bestX == Integer.MIN_VALUE) {
         return false;
      }

      try {
         if (this.construction.begin(polity, new Location(world, bestX, bestY, bestZ), "mountain-stair", bestFacing) != null) {
            this.connectSpanApproaches(world, polity, bestX, bestZ, bestFacing, BlueprintPlanner.footprintHalfExtents("mountain-stair", bestFacing));
            return true;
         }
      } catch (IllegalArgumentException | SQLException var30) {
      }

      return false;
   }

   private boolean tryPlaceAqueduct(Polity polity, World world, int centerX, int centerZ) {
      int maxRange = Math.min(72, Math.max(24, polity.radiusChunks() * 14));
      int minH = world.getMinHeight();
      int maxH = world.getMaxHeight();
      Map<Long, ChunkSnapshot> cache = new HashMap<>();
      List<BuildFootprint> footprints = this.construction.footprintsOf(polity.id());
      List<HomeRecord> homes = this.vanilla != null ? this.vanilla.homesOf(polity.id()) : List.of();
      int bestX = Integer.MIN_VALUE;
      int bestZ = Integer.MIN_VALUE;
      int bestY = 64;
      BlockFace bestFacing = BlockFace.EAST;
      double bestScore = Double.NEGATIVE_INFINITY;
      int probes = 0;

      for (int r = 16; r <= maxRange && probes < 56; r += 6) {
         for (int dx = -r; dx <= r && probes < 56; dx += 6) {
            for (int dz = -r; dz <= r && probes < 56; dz += 6) {
               if (Math.abs(dx) == r || Math.abs(dz) == r) {
                  int x = centerX + dx;
                  int z = centerZ + dz;
                  if (world.isChunkLoaded(x >> 4, z >> 4) && this.registry.claims(polity.id(), world.getUID(), x >> 4, z >> 4)) {
                     probes++;
                     boolean ewValley = TownPlanner.hasRealValley(world, cache, x, z, true);
                     boolean nsValley = TownPlanner.hasRealValley(world, cache, x, z, false);
                     if (ewValley || nsValley) {
                        BlockFace facing = ewValley ? BlockFace.EAST : BlockFace.SOUTH;
                        double score = TownPlanner.scoreSite(world, polity, cache, "aqueduct", x, z, facing, centerX, centerZ, footprints, homes);
                        if (!(score <= bestScore) && this.construction.isSiteClear(world, "aqueduct", x, z, facing)) {
                           bestScore = score;
                           bestX = x;
                           bestZ = z;
                           bestY = snapGroundY(world, cache, x, z, minH, maxH, 64);
                           bestFacing = facing;
                        }
                     }
                  }
               }
            }
         }
      }

      if (bestX == Integer.MIN_VALUE) {
         return false;
      }

      try {
         if (this.construction.begin(polity, new Location(world, bestX, bestY, bestZ), "aqueduct", bestFacing) != null) {
            this.connectSpanApproaches(world, polity, bestX, bestZ, bestFacing, BlueprintPlanner.footprintHalfExtents("aqueduct", bestFacing));
            return true;
         }
      } catch (IllegalArgumentException | SQLException var28) {
      }

      return false;
   }

   private boolean tryPlaceShorelineBuilding(Polity polity, World world, String blueprint, int centerX, int centerZ) {
      int maxRange = Math.min(72, Math.max(20, polity.radiusChunks() * 14));
      BlockFace[] dirs = new BlockFace[]{BlockFace.EAST, BlockFace.WEST, BlockFace.SOUTH, BlockFace.NORTH};
      Map<Long, ChunkSnapshot> cache = new HashMap<>();
      List<BuildFootprint> footprints = this.construction.footprintsOf(polity.id());
      List<HomeRecord> homes = this.vanilla != null ? this.vanilla.homesOf(polity.id()) : List.of();
      int bestX = Integer.MIN_VALUE;
      int bestZ = Integer.MIN_VALUE;
      BlockFace bestFacing = BlockFace.EAST;
      double bestScore = Double.NEGATIVE_INFINITY;
      int probes = 0;

      for (int r = 10; r <= maxRange && probes < 64; r += 4) {
         for (int dx = -r; dx <= r && probes < 64; dx += 4) {
            for (int dz = -r; dz <= r && probes < 64; dz += 4) {
               if (Math.abs(dx) == r || Math.abs(dz) == r) {
                  int x = centerX + dx;
                  int z = centerZ + dz;
                  if (world.isChunkLoaded(x >> 4, z >> 4) && this.registry.claims(polity.id(), world.getUID(), x >> 4, z >> 4)) {
                     probes++;
                     int waterDirs = 0;
                     BlockFace waterFacing = null;

                     for (BlockFace d : dirs) {
                        int px = x + d.getModX() * 3;
                        int pz = z + d.getModZ() * 3;
                        if (snapIsWater(world, cache, px, pz)) {
                           waterDirs++;
                           if (waterFacing == null) {
                              waterFacing = d;
                           }
                        }
                     }

                     if (waterFacing != null
                        && waterDirs < 4
                        && (!blueprint.equals("dock-pier") || TownPlanner.hasDeepShoreline(world, cache, x, z, waterFacing))) {
                        double score = TownPlanner.scoreSite(world, polity, cache, blueprint, x, z, waterFacing, centerX, centerZ, footprints, homes);
                        if (!(score <= bestScore) && this.construction.isSiteClear(world, blueprint, x, z, waterFacing)) {
                           bestScore = score;
                           bestX = x;
                           bestZ = z;
                           bestFacing = waterFacing;
                        }
                     }
                  }
               }
            }
         }
      }

      if (bestX == Integer.MIN_VALUE) {
         return false;
      }

      int y = ConstructionService.naturalGroundY(world, bestX, bestZ);

      try {
         if (this.construction.begin(polity, new Location(world, bestX, y, bestZ), blueprint, bestFacing) != null) {
            this.connectBuildingToNearestVillagePath(world, polity, bestX, bestZ, bestFacing.getOppositeFace());
            return true;
         }
      } catch (IllegalArgumentException | SQLException var30) {
      }

      return false;
   }

   private boolean tryPlaceSpanBridge(Polity polity, World world, String blueprint, int centerX, int centerZ) {
      this.nextBridgeProbeAt.put(polity.id(), System.currentTimeMillis() + 60000L);
      int maxRange = Math.min(72, Math.max(24, polity.radiusChunks() * 14));
      int minH = world.getMinHeight();
      int maxH = world.getMaxHeight();
      boolean skyBridge = blueprint.equals("sky-bridge");
      List<BuildFootprint> existing = this.construction.footprintsOf(polity.id());
      List<HomeRecord> homes = this.vanilla != null ? this.vanilla.homesOf(polity.id()) : List.of();
      Map<Long, ChunkSnapshot> cache = new HashMap<>();
      int bestX = Integer.MIN_VALUE;
      int bestZ = Integer.MIN_VALUE;
      int bestY = 64;
      BlockFace bestFacing = BlockFace.EAST;
      double bestScore = Double.NEGATIVE_INFINITY;
      int probes = 0;

      for (int r = 14; r <= maxRange && probes < 60; r += 6) {
         for (int dx = -r; dx <= r && probes < 60; dx += 6) {
            for (int dz = -r; dz <= r && probes < 60; dz += 6) {
               if (Math.abs(dx) == r || Math.abs(dz) == r) {
                  int x = centerX + dx;
                  int z = centerZ + dz;
                  if (world.isChunkLoaded(x >> 4, z >> 4) && this.registry.claims(polity.id(), world.getUID(), x >> 4, z >> 4)) {
                     probes++;
                     boolean ewSpan = TownPlanner.hasValidBridgeCrossing(world, cache, x, z, true, skyBridge);
                     boolean nsSpan = TownPlanner.hasValidBridgeCrossing(world, cache, x, z, false, skyBridge);
                     if (ewSpan || nsSpan) {
                        BlockFace facing = ewSpan ? BlockFace.EAST : BlockFace.SOUTH;
                        double score = TownPlanner.scoreSite(world, polity, cache, blueprint, x, z, facing, centerX, centerZ, existing, homes);
                        if (!(score <= bestScore) && this.construction.isSiteClear(world, blueprint, x, z, facing)) {
                           bestScore = score;
                           bestX = x;
                           bestZ = z;
                           bestY = snapGroundY(world, cache, x, z, minH, maxH, 64);
                           bestFacing = facing;
                        }
                     }
                  }
               }
            }
         }
      }

      if (bestX == Integer.MIN_VALUE) {
         return false;
      }

      try {
         if (this.construction.begin(polity, new Location(world, bestX, bestY, bestZ), blueprint, bestFacing) != null) {
            this.connectSpanApproaches(world, polity, bestX, bestZ, bestFacing, BlueprintPlanner.footprintHalfExtents(blueprint, bestFacing));
            return true;
         }
      } catch (IllegalArgumentException | SQLException var30) {
      }

      return false;
   }

   private boolean tryPlaceStreetLamp(Polity polity, World world, int centerX, int centerZ) {
      int maxRange = Math.max(16, Math.min(38, polity.radiusChunks() * 14));
      BlockFace[] dirs = new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
      Map<Long, ChunkSnapshot> cache = new HashMap<>();

      for (int r = 3; r <= maxRange; r += 2) {
         for (int dx = -r; dx <= r; dx += 2) {
            for (int dz = -r; dz <= r; dz += 2) {
               if (Math.abs(dx) == r || Math.abs(dz) == r) {
                  int px = centerX + dx;
                  int pz = centerZ + dz;
                  int pcx = px >> 4;
                  int pcz = pz >> 4;
                  if (world.isChunkLoaded(pcx, pcz) && this.registry.claims(polity.id(), world.getUID(), pcx, pcz)) {
                     long ck = (long)pcx << 32 | pcz & 4294967295L;
                     ChunkSnapshot snap = cache.computeIfAbsent(ck, k -> world.getChunkAt(pcx, pcz).getChunkSnapshot(true, false, false));
                     int hy = Math.max(world.getMinHeight() + 1, Math.min(world.getMaxHeight() - 2, snap.getHighestBlockYAt(px & 15, pz & 15)));
                     Material top = snap.getBlockType(px & 15, hy, pz & 15);
                     Material below = snap.getBlockType(px & 15, hy - 1, pz & 15);
                     if (isVillagePathMaterial(top) || isVillagePathMaterial(below)) {
                        for (BlockFace d : dirs) {
                           int lx = px + d.getModX();
                           int lz = pz + d.getModZ();
                           if (world.isChunkLoaded(lx >> 4, lz >> 4) && this.registry.claims(polity.id(), world.getUID(), lx >> 4, lz >> 4)) {
                              int lgy = ConstructionService.naturalGroundY(world, lx, lz);
                              Material curbTop = world.getBlockAt(lx, lgy, lz).getType();
                              Material curbGround = world.getBlockAt(lx, lgy - 1, lz).getType();
                              if (!isVillagePathMaterial(curbTop)
                                 && !isVillagePathMaterial(curbGround)
                                 && world.getBlockAt(lx, lgy + 1, lz).getLightFromBlocks() < 11) {
                                 BlockFace lampFacing = d.getOppositeFace();
                                 if (this.construction.isSiteClear(world, "street-lamp", lx, lz, lampFacing)) {
                                    try {
                                       if (this.construction.begin(polity, new Location(world, lx, lgy, lz), "street-lamp", lampFacing) != null) {
                                          return true;
                                       }
                                    } catch (IllegalArgumentException | SQLException var32) {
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
      }

      return false;
   }

   private record RoadNode(int x, int z, int y, double g, double fCost, ExpansionService.RoadNode parent) {
   }
}
