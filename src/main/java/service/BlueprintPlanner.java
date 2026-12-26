package dev.politycraft.service;

import dev.politycraft.model.BlockTask;
import dev.politycraft.model.ContainerRole;
import dev.politycraft.model.Polity;
import dev.politycraft.model.SignRole;
import dev.politycraft.model.StructureKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.BlockFace;

public final class BlueprintPlanner {
   private static final Map<String, BlueprintPlanner.BlueprintSpec> SPECS = Map.ofEntries(
      Map.entry("notice-kiosk", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("wood", 10, "stone", 4), 2, 2, "Notice Board")),
      Map.entry("magistrate-office", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 26, "wood", 24, "iron", 2), 5, 5, "Magistrate")),
      Map.entry("courthouse", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 44, "wood", 30, "iron", 6), 6, 7, "Courthouse")),
      Map.entry("town-hall", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 58, "wood", 44, "iron", 8), 6, 9, "Town Hall")),
      Map.entry("council-hall", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 64, "wood", 48, "iron", 10), 8, 8, "Council Hall")),
      Map.entry("senate-chamber", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 86, "wood", 54, "iron", 14), 7, 7, "Senate Chamber")),
      Map.entry("palace-keep", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 120, "wood", 70, "iron", 22), 6, 6, "Royal Palace")),
      Map.entry("grand-plaza", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 42, "wood", 12, "iron", 4), 6, 6, "Grand Plaza")),
      Map.entry("town-square", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 16, "wood", 10), 4, 4, "Town Square")),
      Map.entry("library", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("wood", 28, "stone", 20), 4, 5, "Library")),
      Map.entry("border-post", new BlueprintPlanner.BlueprintSpec(StructureKind.BANNER, Map.of("wood", 4), 2, 1, "Border Post")),
      Map.entry("town-entrance", new BlueprintPlanner.BlueprintSpec(StructureKind.GATE, Map.of("wood", 10, "stone", 8), 4, 2, "Town Entrance")),
      Map.entry("palisade", new BlueprintPlanner.BlueprintSpec(StructureKind.WALL, Map.of("wood", 12), 3, 1, "Palisade")),
      Map.entry("stone-wall", new BlueprintPlanner.BlueprintSpec(StructureKind.WALL, Map.of("stone", 20, "wood", 4), 4, 1, "Stone Wall")),
      Map.entry("gatehouse", new BlueprintPlanner.BlueprintSpec(StructureKind.GATE, Map.of("stone", 26, "wood", 14), 6, 2, "Gatehouse")),
      Map.entry("watchtower", new BlueprintPlanner.BlueprintSpec(StructureKind.TOWER, Map.of("wood", 22, "stone", 22), 3, 3, "Watchtower")),
      Map.entry("guard-post", new BlueprintPlanner.BlueprintSpec(StructureKind.TOWER, Map.of("stone", 20, "wood", 14), 4, 4, "Guard Post")),
      Map.entry("barracks", new BlueprintPlanner.BlueprintSpec(StructureKind.BUILDING, Map.of("stone", 36, "wood", 32, "iron", 6), 5, 5, "Barracks")),
      Map.entry("granary", new BlueprintPlanner.BlueprintSpec(StructureKind.STORAGE, Map.of("wood", 24, "stone", 10), 2, 3, "Granary")),
      Map.entry("warehouse", new BlueprintPlanner.BlueprintSpec(StructureKind.STORAGE, Map.of("wood", 36, "stone", 24), 4, 4, "Warehouse")),
      Map.entry("lumberyard", new BlueprintPlanner.BlueprintSpec(StructureKind.WORKSHOP, Map.of("wood", 16), 6, 4, "Lumberyard")),
      Map.entry("mine-shaft", new BlueprintPlanner.BlueprintSpec(StructureKind.WORKSHOP, Map.of("wood", 18), 4, 4, "Mine Shaft")),
      Map.entry("mason-yard", new BlueprintPlanner.BlueprintSpec(StructureKind.WORKSHOP, Map.of("stone", 22, "wood", 16), 5, 5, "Mason Yard")),
      Map.entry("smithy", new BlueprintPlanner.BlueprintSpec(StructureKind.WORKSHOP, Map.of("stone", 24, "wood", 16, "iron", 4), 5, 4, "Smithy")),
      Map.entry("windmill", new BlueprintPlanner.BlueprintSpec(StructureKind.WORKSHOP, Map.of("wood", 34, "stone", 16), 4, 3, "Windmill")),
      Map.entry("bakery", new BlueprintPlanner.BlueprintSpec(StructureKind.WORKSHOP, Map.of("stone", 18, "wood", 20), 4, 3, "Bakery")),
      Map.entry("apothecary", new BlueprintPlanner.BlueprintSpec(StructureKind.WORKSHOP, Map.of("wood", 20, "stone", 16), 2, 3, "Apothecary")),
      Map.entry("herbal-conservatory", new BlueprintPlanner.BlueprintSpec(StructureKind.WORKSHOP, Map.of("wood", 18, "stone", 12), 4, 3, "Conservatory")),
      Map.entry("market-stall", new BlueprintPlanner.BlueprintSpec(StructureKind.BUILDING, Map.of("wood", 14), 3, 3, "Market")),
      Map.entry("trade-hall", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("wood", 42, "stone", 38, "iron", 6), 5, 5, "Trade Hall")),
      Map.entry("cottage", new BlueprintPlanner.BlueprintSpec(StructureKind.HOUSE, Map.of("wood", 22, "stone", 12), 4, 4, "Cottage")),
      Map.entry("house", new BlueprintPlanner.BlueprintSpec(StructureKind.HOUSE, Map.of("wood", 28, "stone", 18), 5, 5, "Family House")),
      Map.entry("longhouse", new BlueprintPlanner.BlueprintSpec(StructureKind.HOUSE, Map.of("wood", 40, "stone", 22), 7, 4, "Longhouse")),
      Map.entry("townhouse", new BlueprintPlanner.BlueprintSpec(StructureKind.HOUSE, Map.of("wood", 34, "stone", 32, "iron", 2), 4, 5, "Townhouse")),
      Map.entry("manor", new BlueprintPlanner.BlueprintSpec(StructureKind.HOUSE, Map.of("wood", 48, "stone", 46, "iron", 6), 6, 6, "Manor House")),
      Map.entry("tavern-inn", new BlueprintPlanner.BlueprintSpec(StructureKind.HOUSE, Map.of("wood", 42, "stone", 24), 6, 6, "Tavern & Inn")),
      Map.entry("bathhouse", new BlueprintPlanner.BlueprintSpec(StructureKind.BUILDING, Map.of("stone", 30, "wood", 14), 4, 5, "Bathhouse")),
      Map.entry("well-fountain", new BlueprintPlanner.BlueprintSpec(StructureKind.BUILDING, Map.of("stone", 14, "wood", 6), 3, 3, "Village Well")),
      Map.entry("jail-house", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("wood", 22, "stone", 14), 7, 7, "Jailhouse")),
      Map.entry("farm-plot", new BlueprintPlanner.BlueprintSpec(StructureKind.FARM, Map.of("wood", 10, "food", 4), 3, 3, "Farm Plot")),
      Map.entry("road-segment", new BlueprintPlanner.BlueprintSpec(StructureKind.ROAD, Map.of("wood", 2), 2, 1, "Road")),
      Map.entry("street-lamp", new BlueprintPlanner.BlueprintSpec(StructureKind.BUILDING, Map.of("wood", 4, "stone", 2, "iron", 1), 1, 0, "Street Lamp")),
      Map.entry("archive-hall", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 24, "wood", 22, "iron", 2), 4, 4, "Archive Hall")),
      Map.entry("clock-tower", new BlueprintPlanner.BlueprintSpec(StructureKind.TOWER, Map.of("stone", 40, "wood", 24, "iron", 6), 4, 4, "Clock Tower")),
      Map.entry("memorial-obelisk", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 20, "iron", 4), 4, 4, "Memorial")),
      Map.entry("timber-bridge", new BlueprintPlanner.BlueprintSpec(StructureKind.ROAD, Map.of("wood", 16), 4, 1, "Timber Bridge")),
      Map.entry("stone-bridge", new BlueprintPlanner.BlueprintSpec(StructureKind.ROAD, Map.of("stone", 24), 4, 1, "Stone Bridge")),
      Map.entry("sky-bridge", new BlueprintPlanner.BlueprintSpec(StructureKind.ROAD, Map.of("stone", 32, "wood", 12), 5, 1, "Sky Bridge")),
      Map.entry("mountain-stair", new BlueprintPlanner.BlueprintSpec(StructureKind.ROAD, Map.of("stone", 18, "wood", 10), 3, 1, "Mountain Stair")),
      Map.entry("viewing-platform", new BlueprintPlanner.BlueprintSpec(StructureKind.BUILDING, Map.of("wood", 18, "stone", 8), 3, 3, "Platform")),
      Map.entry("dock-pier", new BlueprintPlanner.BlueprintSpec(StructureKind.BUILDING, Map.of("wood", 22), 3, 1, "Dock Pier")),
      Map.entry("training-yard", new BlueprintPlanner.BlueprintSpec(StructureKind.BUILDING, Map.of("wood", 16, "stone", 10, "iron", 2), 3, 3, "Training Yard")),
      Map.entry("stable-post", new BlueprintPlanner.BlueprintSpec(StructureKind.BUILDING, Map.of("wood", 22, "stone", 8), 3, 2, "Stable Post")),
      Map.entry("aqueduct", new BlueprintPlanner.BlueprintSpec(StructureKind.ROAD, Map.of("stone", 22), 4, 1, "Aqueduct")),
      Map.entry("chapel", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 36, "wood", 28, "iron", 4), 4, 7, "Chapel")),
      Map.entry("fisher-hut", new BlueprintPlanner.BlueprintSpec(StructureKind.WORKSHOP, Map.of("wood", 20, "stone", 6), 4, 4, "Fisher Hut")),
      Map.entry("granary-mill", new BlueprintPlanner.BlueprintSpec(StructureKind.STORAGE, Map.of("stone", 34, "wood", 30, "food", 6), 6, 5, "Granary Mill")),
      Map.entry("town-gate-keep", new BlueprintPlanner.BlueprintSpec(StructureKind.GATE, Map.of("stone", 42, "wood", 18, "iron", 6), 5, 2, "Gate Keep")),
      Map.entry(
         "blacksmith-yard", new BlueprintPlanner.BlueprintSpec(StructureKind.WORKSHOP, Map.of("stone", 34, "wood", 24, "iron", 8), 6, 5, "Blacksmith Yard")
      ),
      Map.entry("guild-hall", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 52, "wood", 44, "iron", 8), 7, 6, "Guild Hall")),
      Map.entry("apiary-garden", new BlueprintPlanner.BlueprintSpec(StructureKind.FARM, Map.of("wood", 18, "stone", 8, "food", 4), 3, 3, "Apiary Garden")),
      Map.entry("leader-house", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("wood", 36, "stone", 28, "iron", 4), 5, 4, "Leader's House")),
      Map.entry("leader-villa", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("wood", 56, "stone", 48, "iron", 8), 5, 5, "Leader's Villa")),
      Map.entry("leader-estate", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("wood", 80, "stone", 76, "iron", 14), 8, 8, "Leader's Estate")),
      Map.entry("cathedral", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 105, "wood", 52, "iron", 12), 8, 11, "Grand Cathedral")),
      Map.entry("grand-library", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 72, "wood", 68, "iron", 8), 6, 8, "Grand Library")),
      Map.entry("war-hq", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 64, "wood", 40, "iron", 12), 5, 5, "War HQ")),
      Map.entry("builders-hq", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("wood", 54, "stone", 46, "iron", 6), 6, 5, "Builders HQ")),
      Map.entry("treasury-hall", new BlueprintPlanner.BlueprintSpec(StructureKind.HALL, Map.of("stone", 68, "wood", 34, "iron", 14), 8, 7, "Treasury Hall"))
   );

   public static Map<String, Integer> upgradeCost(int targetTier) {
      return targetTier >= 3 ? Map.of("stone", 22, "iron", 5, "wood", 10) : Map.of("stone", 14, "wood", 10);
   }

   public static boolean supported(String blueprint) {
      return blueprint != null && SPECS.containsKey(blueprint);
   }

   public static Map<String, Integer> cost(String blueprint) {
      BlueprintPlanner.BlueprintSpec spec = blueprint == null ? null : SPECS.get(blueprint);
      if (spec == null) {
         throw new IllegalArgumentException("Unknown blueprint: " + blueprint);
      } else {
         return spec.cost();
      }
   }

   public static StructureKind kindOf(String blueprint) {
      BlueprintPlanner.BlueprintSpec spec = blueprint == null ? null : SPECS.get(blueprint);
      return spec == null ? StructureKind.BUILDING : spec.kind();
   }

   public static String displayName(String blueprint) {
      if (blueprint == null) {
         return "";
      }
      BlueprintPlanner.BlueprintSpec spec = SPECS.get(blueprint);
      return spec != null ? spec.label() : blueprint.replace('-', ' ').toUpperCase(Locale.ROOT);
   }

   public static int footprintRadius(String blueprint) {
      BlueprintPlanner.BlueprintSpec spec = blueprint == null ? null : SPECS.get(blueprint);
      return spec == null ? 2 : Math.max(spec.halfX(), spec.halfZ());
   }

   public static int[] footprintHalfExtents(String blueprint, boolean eastWest) {
      return footprintHalfExtents(blueprint, eastWest ? BlockFace.EAST : BlockFace.SOUTH);
   }

   public static int[] footprintHalfExtents(String blueprint, BlockFace facing) {
      BlueprintPlanner.BlueprintSpec spec = blueprint == null ? null : SPECS.get(blueprint);
      if (spec == null) {
         return new int[]{2, 2};
      } else {
         boolean eastWest = facing == BlockFace.EAST || facing == BlockFace.WEST;
         if (isAxial(blueprint)) {
            if (isCrossRoad(blueprint)) {
               return eastWest ? new int[]{spec.halfZ(), spec.halfX()} : new int[]{spec.halfX(), spec.halfZ()};
            }
            return eastWest ? new int[]{spec.halfX(), spec.halfZ()} : new int[]{spec.halfZ(), spec.halfX()};
         } else {
            return eastWest ? new int[]{spec.halfZ(), spec.halfX()} : new int[]{spec.halfX(), spec.halfZ()};
         }
      }
   }

   public static boolean isAdaptiveBlueprint(String blueprint) {
      if (blueprint == null) {
         return false;
      }
      return switch (blueprint) {
         case "mountain-stair", "aqueduct", "timber-bridge", "stone-bridge", "sky-bridge", "dock-pier", "road-segment", "paved-road" -> true;
         default -> false;
      };
   }

   public static int[] computePlanBounds(List<BlockTask> plan, int centerX, int centerZ, int[] fallbackHalf) {
      int minX = Integer.MAX_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int maxZ = Integer.MIN_VALUE;

      for (BlockTask task : plan) {
         if (task.material() != Material.AIR) {
            minX = Math.min(minX, task.x());
            minZ = Math.min(minZ, task.z());
            maxX = Math.max(maxX, task.x());
            maxZ = Math.max(maxZ, task.z());
         }
      }

      return minX == Integer.MAX_VALUE
         ? new int[]{centerX - fallbackHalf[0], centerZ - fallbackHalf[1], centerX + fallbackHalf[0], centerZ + fallbackHalf[1]}
         : new int[]{minX, minZ, maxX, maxZ};
   }

   private static boolean isAxial(String blueprint) {
      return switch (blueprint) {
         case "town-entrance", "palisade", "stone-wall", "gatehouse", "town-gate-keep", "road-segment", "paved-road", "timber-bridge", "stone-bridge", "sky-bridge", "mountain-stair", "dock-pier", "aqueduct", "farm-plot", "border-post" -> true;
         default -> false;
      };
   }

   private static boolean isCrossRoad(String blueprint) {
      return blueprint.equals("town-entrance") || blueprint.equals("gatehouse") || blueprint.equals("town-gate-keep");
   }

   public static List<BlockTask> plan(Polity polity, Location origin, String blueprint, boolean eastWest) {
      return plan(polity, origin, blueprint, eastWest ? BlockFace.EAST : BlockFace.SOUTH);
   }

   public static List<BlockTask> plan(Polity polity, Location origin, String blueprint, BlockFace facing) {
      BlockFace dir = facing != BlockFace.NORTH && facing != BlockFace.EAST && facing != BlockFace.WEST ? BlockFace.SOUTH : facing;
      boolean eastWest = dir == BlockFace.EAST || dir == BlockFace.WEST;
      World world = origin.getWorld();
      if (world == null) {
         throw new IllegalArgumentException("Origin world is null");
      }

      BlueprintPlanner.Palette p = paletteFor(world.getBiome(origin));
      Material bannerMat = polity.heraldry().bannerMaterial();
      Material woolPrimary = woolFor(polity.heraldry().field().name());
      int x = origin.getBlockX();
      int y = origin.getBlockY();
      int z = origin.getBlockZ();
      int variant = Math.floorMod(polity.id(), 4);

      Material wallChoice = switch (variant) {
         case 1 -> p.plank;
         case 2 -> p.stoneBrick;
         case 3 -> p.polishedStone;
         default -> p.plank;
      };
      Material pillarChoice = variant != 1 && variant != 3 ? p.log : p.strippedLog;

      Material wainscotChoice = switch (variant) {
         case 1 -> p.polishedStone;
         case 2 -> p.stone;
         default -> p.stoneBrick;
      };
      Material roofChoice = variant == 0 ? p.slab : p.darkSlab;
      Map<Long, ChunkSnapshot> snapCache = new HashMap<>();
      List<BlockTask> t = new ArrayList<>();
      switch (blueprint) {
         case "notice-kiosk":
            buildStreetsNoticeKiosk(world, t, x, y, z, p, bannerMat);
            break;
         case "magistrate-office":
            buildMagistrateOffice(world, t, x, y, z, p, bannerMat, StructureKind.HALL);
            break;
         case "courthouse":
            buildCourthouse(world, t, x, y, z, p, bannerMat, StructureKind.HALL);
            break;
         case "town-hall":
            buildTownHall(world, t, x, y, z, p, bannerMat, StructureKind.HALL);
            break;
         case "council-hall":
            buildCouncilHall(world, t, x, y, z, p, bannerMat, StructureKind.HALL);
            break;
         case "senate-chamber":
            buildSenateChamber(world, t, x, y, z, p, bannerMat, StructureKind.HALL);
            break;
         case "palace-keep":
            buildPalaceKeep(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "grand-plaza":
            buildStreetsGrandPlaza(world, t, x, y, z, p, bannerMat);
            break;
         case "trade-hall":
            buildTradeHall(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "border-post":
            buildStreetsBorderPost(world, t, x, y, z, eastWest, p, bannerMat);
            break;
         case "street-lamp":
            buildStreetsStreetLamp(world, t, x, y, z, p);
            break;
         case "town-entrance":
            buildTownEntrance(world, t, x, y, z, p, bannerMat, eastWest);
            break;
         case "palisade":
            buildPalisade(world, t, x, y, z, p, bannerMat, eastWest);
            break;
         case "stone-wall":
            buildStoneWall(world, t, x, y, z, p, bannerMat, eastWest);
            break;
         case "gatehouse":
            buildGatehouse(world, t, x, y, z, p, bannerMat, eastWest);
            break;

         case "watchtower":
            buildWatchtower(world, t, x, y, z, p, bannerMat);
            break;

         case "granary":
            buildGranary(world, t, x, y, z, p, bannerMat);
            break;
         case "warehouse":
            buildWarehouse(world, t, x, y, z, p, bannerMat);
            break;
         case "lumberyard":
            buildIndLumberyard(world, t, x, y, z, p, bannerMat, StructureKind.WORKSHOP);
            break;

         case "mine-shaft":
            buildIndMineShaft(world, t, x, y, z, p, bannerMat, StructureKind.WORKSHOP);
            break;

         case "smithy":
            buildIndSmithy(world, t, x, y, z, p, bannerMat, StructureKind.WORKSHOP);
            break;

         case "windmill":
            buildIndWindmill(world, t, x, y, z, p, bannerMat, StructureKind.WORKSHOP);
            break;

         case "bakery":
            buildIndBakery(world, t, x, y, z, p, bannerMat, woolPrimary, StructureKind.WORKSHOP);
            break;

         case "apothecary":
            buildApothecary(world, t, x, y, z, p);
            break;
         case "barracks":
            buildBarracks(world, t, x, y, z, p, bannerMat);
            break;
         case "market-stall":
            buildMarketStallVariant(world, t, x, y, z, p, bannerMat, woolPrimary, variant % 3);
            break;
         case "cottage":
            buildCottageVariant(world, t, x, y, z, p, bannerMat, woolPrimary, variant);
            break;
         case "house":
            buildHouse(world, t, x, y, z, p, bannerMat, woolPrimary, variant);
            break;
         case "longhouse":
            buildLonghouse(world, t, x, y, z, p, bannerMat, woolPrimary, variant);
            break;
         case "townhouse":
            buildTownhouse(world, t, x, y, z, p, bannerMat, woolPrimary, variant);
            break;
         case "manor":
            buildManor(world, t, x, y, z, p, bannerMat, woolPrimary, variant);
            break;
         case "tavern-inn":
            buildTavernInn(world, t, x, y, z, p, bannerMat, woolPrimary, variant);
            break;
         case "well-fountain":
            buildWellFountainVariant(world, t, x, y, z, p, bannerMat, variant);
            break;
         case "farm-plot":
            buildIrrigatedFarmVariant(world, snapCache, t, x, y, z, p, bannerMat, polity.id());
            break;
         case "jail-house":
            buildJailHouse(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "road-segment":
            buildStreetsRoadSegment(world, t, x, y, z, eastWest, p);
            break;
         case "paved-road":
            buildStreetsPavedRoad(world, t, x, y, z, eastWest, p, bannerMat);
            break;
         case "archive-hall":
            buildArchiveHall(world, t, x, y, z, p, bannerMat);
            break;
         case "clock-tower":
            buildClockTower(world, t, x, y, z, p, bannerMat);
            break;
         case "memorial-obelisk":
            buildMemorialObelisk(world, t, x, y, z, p, bannerMat);
            break;
         case "timber-bridge":
            buildAdaptiveBridge(world, snapCache, t, x, y, z, eastWest, false, false, p, bannerMat);
            break;
         case "stone-bridge":
            buildAdaptiveBridge(world, snapCache, t, x, y, z, eastWest, true, false, p, bannerMat);
            break;
         case "sky-bridge":
            buildAdaptiveBridge(world, snapCache, t, x, y, z, eastWest, true, true, p, bannerMat);
            break;
         case "mountain-stair":
            buildAdaptiveMountainStair(world, snapCache, t, x, y, z, eastWest, p, bannerMat);
            break;
         case "viewing-platform":
            buildViewingPlatform(world, t, x, y, z, p, bannerMat);
            break;
         case "dock-pier":
            buildAdaptiveDockPier(world, snapCache, t, x, y, z, dir, p, bannerMat);
            break;
         case "training-yard":
            buildTrainingYard(world, t, x, y, z, p, bannerMat);
            break;

         case "stable-post":
            buildStablePost(world, t, x, y, z, p, bannerMat);
            break;

         case "aqueduct":
            buildAdaptiveAqueduct(world, snapCache, t, x, y, z, eastWest, p, bannerMat);
            break;
         case "town-square":
            buildStreetsTownSquare(world, t, x, y, z, p, bannerMat);
            break;
         case "library":
            buildLibrary(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "bathhouse":
            buildBathhouse(world, t, x, y, z, p);
            break;
         case "herbal-conservatory":
            buildHerbalConservatory(world, t, x, y, z, p);
            break;
         case "guard-post":
            buildGuardPost(world, t, x, y, z, p, bannerMat);
            break;
         case "mason-yard":
            buildIndMasonYard(world, t, x, y, z, p, bannerMat, StructureKind.WORKSHOP);
            break;

         case "chapel":
            buildChapel(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "fisher-hut":
            buildFisherHut(world, t, x, y, z, p, bannerMat, woolPrimary, variant);
            break;

         case "granary-mill":
            buildIndGranaryMill(world, t, x, y, z, p, bannerMat, StructureKind.STORAGE);
            break;

         case "town-gate-keep":
            buildTownGateKeep(world, t, x, y, z, p, bannerMat, eastWest);
            break;
         case "blacksmith-yard":
            buildIndBlacksmithYard(world, t, x, y, z, p, bannerMat, StructureKind.WORKSHOP);
            break;
         case "guild-hall":
            buildGuildHall(world, t, x, y, z, p, bannerMat, StructureKind.HALL);
            break;
         case "apiary-garden":
            buildApiaryGarden(world, t, x, y, z, p, bannerMat);
            break;

         case "leader-house":
            buildLeaderHouse(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "leader-villa":
            buildLeaderVilla(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "leader-estate":
            buildLeaderEstate(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "cathedral":
            buildCathedral(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "grand-library":
            buildGrandLibrary(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "war-hq":
            buildWarHq(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "builders-hq":
            buildBuildersHq(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         case "treasury-hall":
            buildTreasuryHall(world, t, x, y, z, p, bannerMat, woolPrimary);
            break;
         default:
            throw new IllegalArgumentException("Unknown blueprint: " + blueprint);
      }

      if (t.isEmpty()) {
         return List.of();
      }

      List<BlockTask> result = dir != BlockFace.SOUTH && !isAxial(blueprint) ? rotateTasks(world, x, y, z, dir, t, p.stone) : t;
      applyTerrainAdaptation(world, snapCache, result, blueprint, x, y, z, dir, p);
      reinforceHangingLanterns(result, p);
      fixWallSigns(result);
      sealSlabRoofLayers(result);
      connectIronBars(result);
      sortBuildPlan(result);
      return result;
   }

   private static List<BlockTask> rotateTasks(World world, int ox, int oy, int oz, BlockFace dir, List<BlockTask> raw, Material foundationFill) {
      List<BlockTask> rotated = new ArrayList<>(raw.size());

      for (BlockTask task : raw) {
         if (task.y() >= oy) {
            int dx = task.x() - ox;
            int dz = task.z() - oz;
            int rdx;
            int rdz;
            switch (dir) {
               case NORTH:
                  rdx = -dx;
                  rdz = -dz;
                  break;
               case EAST:
                  rdx = dz;
                  rdz = -dx;
                  break;
               case WEST:
                  rdx = -dz;
                  rdz = dx;
                  break;
               default:
                  rdx = dx;
                  rdz = dz;
            }

            int wx = ox + rdx;
            int wz = oz + rdz;
            if (task.y() == oy) {
               addFoundation(world, rotated, wx, oy - 1, wz, foundationFill);
            }

            String rotData = rotateBlockDataFacing(task.blockData(), dir);
            rotated.add(new BlockTask(wx, task.y(), wz, task.material(), rotData, task.kind(), task.containerRole(), task.signRole()));
         }
      }

      return rotated;
   }

   public static String rotateBlockDataFacing(String data, BlockFace dir) {
      if (data != null && data.contains("facing=")) {
         String[] parts = data.split(",");
         StringBuilder out = new StringBuilder(data.length());

         for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
               out.append(',');
            }

            String token = parts[i].trim();
            if (token.startsWith("facing=")) {
               String orig = token.substring("facing=".length()).trim().toLowerCase(Locale.ROOT);

               String mapped = switch (dir) {
                  case NORTH -> {
                     switch (orig) {
                        case "south":
                           yield "north";
                        case "north":
                           yield "south";
                        case "east":
                           yield "west";
                        case "west":
                           yield "east";
                        default:
                           yield orig;
                     }
                  }
                  case EAST -> {
                     switch (orig) {
                        case "south":
                           yield "east";
                        case "east":
                           yield "north";
                        case "north":
                           yield "west";
                        case "west":
                           yield "south";
                        default:
                           yield orig;
                     }
                  }
                  case WEST -> {
                     switch (orig) {
                        case "south":
                           yield "west";
                        case "west":
                           yield "north";
                        case "north":
                           yield "east";
                        case "east":
                           yield "south";
                        default:
                           yield orig;
                     }
                  }
                  default -> orig;
               };
               out.append("facing=").append(mapped);
            } else {
               out.append(token);
            }
         }

         return out.toString();
      } else {
         return data;
      }
   }

   private static void addBed(List<BlockTask> t, int footX, int footY, int footZ, Material bed, BlockFace headDir, StructureKind kind) {
      String faceName = headDir.name().toLowerCase(Locale.ROOT);
      int headX = footX + headDir.getModX();
      int headZ = footZ + headDir.getModZ();
      t.add(new BlockTask(footX, footY, footZ, bed, "part=foot,facing=" + faceName, kind));
      t.add(new BlockTask(headX, footY, headZ, bed, "part=head,facing=" + faceName, kind));
   }

   private static void addDoor(List<BlockTask> t, int x, int lowerY, int z, Material door, BlockFace doorDir, StructureKind kind) {
      String faceName = doorDir.name().toLowerCase(Locale.ROOT);
      t.add(new BlockTask(x, lowerY, z, door, "facing=" + faceName + ",half=lower,open=false", kind));
      t.add(new BlockTask(x, lowerY + 1, z, door, "facing=" + faceName + ",half=upper,open=false", kind));
   }

   private static void reinforceHangingLanterns(List<BlockTask> tasks, BlueprintPlanner.Palette palette) {
      Map<String, Integer> lastIndex = new HashMap<>();

      for (int i = 0; i < tasks.size(); i++) {
         BlockTask task = tasks.get(i);
         lastIndex.put(task.x() + ":" + task.y() + ":" + task.z(), i);
      }

      for (int i = 0; i < tasks.size(); i++) {
         BlockTask task = tasks.get(i);
         if ((task.material() == Material.LANTERN || task.material() == Material.SOUL_LANTERN)
            && task.blockData() != null
            && task.blockData().contains("hanging=true")) {
            Integer supportIndex = lastIndex.get(task.x() + ":" + (task.y() + 1) + ":" + task.z());
            if (supportIndex != null) {
               BlockTask support = tasks.get(supportIndex);
               if (isWeakLanternSupport(support.material())) {
                  tasks.set(
                     supportIndex,
                     new BlockTask(
                        support.x(),
                        support.y(),
                        support.z(),
                        palette.log,
                        support.blockData(),
                        support.kind(),
                        support.containerRole(),
                        support.signRole()
                     )
                  );
               }
            }
         }
      }
   }

   private static void fixWallSigns(List<BlockTask> tasks) {
      Map<String, Integer> lastIndex = new HashMap<>();
      for (int i = 0; i < tasks.size(); i++) {
         BlockTask task = tasks.get(i);
         lastIndex.put(task.x() + ":" + task.y() + ":" + task.z(), i);
      }

      Map<Integer, BlockTask> replacements = new HashMap<>();
      int original = tasks.size();
      for (int i = 0; i < original; i++) {
         BlockTask task = tasks.get(i);
         if (task.material() == null || !task.material().name().endsWith("_WALL_SIGN") || task.blockData() == null) {
            continue;
         }

         BlockFace face = signFacing(task.blockData());
         if (face == null) {
            continue;
         }

         if (hasSolidTask(tasks, lastIndex, task.x() - face.getModX(), task.y(), task.z() - face.getModZ())) {
            continue;
         }

         int fx = task.x() + face.getModX();
         int fz = task.z() + face.getModZ();
         if (hasSolidTask(tasks, lastIndex, fx, task.y(), fz)) {
            replacements.put(i, copySign(task, replaceSignFacing(task.blockData(), face.getOppositeFace())));
            continue;
         }

         Material wallMat = neighbourWallMaterial(tasks, lastIndex, task.x(), task.y(), task.z());
         if (wallMat == null || lastIndex.containsKey(fx + ":" + task.y() + ":" + fz)) {
            replacements.put(i, new BlockTask(task.x(), task.y(), task.z(), Material.AIR, task.kind()));
            continue;
         }

         replacements.put(i, new BlockTask(task.x(), task.y(), task.z(), wallMat, task.kind()));
         BlockTask moved = copySign(task, task.blockData());
         tasks.add(new BlockTask(fx, task.y(), fz, moved.material(), moved.blockData(), moved.kind(), moved.containerRole(), moved.signRole()));
         lastIndex.put(fx + ":" + task.y() + ":" + fz, tasks.size() - 1);
      }

      for (Map.Entry<Integer, BlockTask> replacement : replacements.entrySet()) {
         tasks.set(replacement.getKey(), replacement.getValue());
      }
   }

   private static BlockTask copySign(BlockTask task, String data) {
      return new BlockTask(task.x(), task.y(), task.z(), task.material(), data, task.kind(), task.containerRole(), task.signRole());
   }

   private static BlockFace signFacing(String data) {
      for (String token : data.split(",")) {
         String trimmed = token.trim();
         if (trimmed.startsWith("facing=")) {
            try {
               return BlockFace.valueOf(trimmed.substring("facing=".length()).trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
               return null;
            }
         }
      }
      return null;
   }

   private static String replaceSignFacing(String data, BlockFace face) {
      String[] parts = data.split(",");
      StringBuilder out = new StringBuilder(data.length());
      for (int i = 0; i < parts.length; i++) {
         if (i > 0) {
            out.append(',');
         }
         String trimmed = parts[i].trim();
         out.append(trimmed.startsWith("facing=") ? "facing=" + face.name().toLowerCase(Locale.ROOT) : trimmed);
      }
      return out.toString();
   }

   private static boolean hasSolidTask(List<BlockTask> tasks, Map<String, Integer> lastIndex, int x, int y, int z) {
      Integer idx = lastIndex.get(x + ":" + y + ":" + z);
      if (idx == null) {
         return false;
      }
      return isSolidSupport(tasks.get(idx).material());
   }

   private static boolean isSolidSupport(Material m) {
      if (m == null || m == Material.AIR) {
         return false;
      }
      String name = m.name();
      return !name.equals("WATER")
         && !name.equals("LAVA")
         && !name.contains("GLASS")
         && !name.contains("LEAVES")
         && !name.contains("FENCE")
         && !name.endsWith("_WALL")
         && !name.endsWith("_SLAB")
         && !name.endsWith("_STAIRS")
         && !name.endsWith("_DOOR")
         && !name.endsWith("_TRAPDOOR")
         && !name.endsWith("_SIGN")
         && !name.endsWith("_BANNER")
         && !name.endsWith("_CARPET")
         && !name.endsWith("_BED")
         && !name.endsWith("_BUTTON")
         && !name.endsWith("_PRESSURE_PLATE")
         && !name.endsWith("_RAIL")
         && !name.equals("LANTERN")
         && !name.equals("SOUL_LANTERN")
         && !name.equals("TORCH")
         && !name.equals("WALL_TORCH")
         && !name.equals("CHEST")
         && !name.equals("BARREL")
         && !name.equals("LECTERN")
         && !name.equals("ANVIL")
         && !name.equals("CAULDRON")
         && !name.equals("WATER_CAULDRON")
         && !name.equals("FLOWER_POT")
         && !name.equals("BELL")
         && !name.equals("HOPPER")
         && !name.equals("COMPOSTER")
         && !name.equals("GRINDSTONE")
         && !name.equals("SMITHING_TABLE")
         && !name.equals("CRAFTING_TABLE")
         && !name.equals("FURNACE")
         && !name.equals("BLAST_FURNACE")
         && !name.equals("SMOKER")
         && !name.equals("NOTE_BLOCK")
         && !name.equals("TARGET")
         && !name.equals("CAMPFIRE")
         && !name.equals("BOOKSHELF")
         && !name.equals("IRON_BARS")
         && !name.equals("IRON_CHAIN")
         && !name.equals("LADDER")
         && !name.equals("HAY_BLOCK");
   }

   private static Material neighbourWallMaterial(List<BlockTask> tasks, Map<String, Integer> lastIndex, int x, int y, int z) {
      int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
      for (int[] d : dirs) {
         Integer idx = lastIndex.get((x + d[0]) + ":" + y + ":" + (z + d[1]));
         if (idx != null) {
            Material m = tasks.get(idx).material();
            if (isSolidSupport(m)) {
               return m;
            }
         }
      }
      return null;
   }

   private static boolean isWeakLanternSupport(Material material) {
      String name = material.name();
      return name.contains("FENCE") || name.endsWith("_WALL") || name.endsWith("_SLAB") || name.endsWith("_STAIRS") || name.endsWith("_SIGN");
   }

   private static void sealSlabRoofLayers(List<BlockTask> tasks) {
      Map<String, BlockTask> net = new HashMap<>();
      for (BlockTask task : tasks) {
         String key = task.x() + ":" + task.y() + ":" + task.z();
         if (task.material() == Material.AIR) {
            net.remove(key);
         } else {
            net.put(key, task);
         }
      }

      Map<String, String> sealed = new HashMap<>();
      for (Map.Entry<String, BlockTask> entry : net.entrySet()) {
         BlockTask task = entry.getValue();
         if (isBottomSlab(task)
            && (hasRoofStepAbove(net, task.x(), task.y(), task.z()) || isRoofCapSlab(net, task.x(), task.y(), task.z()))) {
            sealed.put(entry.getKey(), "type=double");
         }
      }

      if (sealed.isEmpty()) {
         return;
      }

      for (int i = 0; i < tasks.size(); i++) {
         BlockTask task = tasks.get(i);
         if (isBottomSlab(task) && sealed.containsKey(task.x() + ":" + task.y() + ":" + task.z())) {
            tasks.set(
               i,
               new BlockTask(task.x(), task.y(), task.z(), task.material(), "type=double", task.kind(), task.containerRole(), task.signRole())
            );
         }
      }
   }

   private static boolean isBottomSlab(BlockTask task) {
      Material material = task.material();
      if (material == null || !material.name().endsWith("_SLAB")) {
         return false;
      }
      String data = task.blockData();
      return data == null || data.isBlank() || !data.contains("type=double") && !data.contains("type=top");
   }

   private static boolean hasRoofStepAbove(Map<String, BlockTask> net, int x, int y, int z) {
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            BlockTask above = net.get((x + dx) + ":" + (y + 1) + ":" + (z + dz));
            if (above != null && isRoofStepMaterial(above.material())) {
               return true;
            }
         }
      }
      return false;
   }

   private static boolean isRoofCapSlab(Map<String, BlockTask> net, int x, int y, int z) {
      BlockTask above = net.get(x + ":" + (y + 1) + ":" + z);
      if (above == null || !isSolidCapMaterial(above.material())) {
         return false;
      }
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            BlockTask below = net.get((x + dx) + ":" + (y - 1) + ":" + (z + dz));
            if (below != null && isRoofStepMaterial(below.material())) {
               return true;
            }
         }
      }
      return false;
   }

   private static boolean isRoofStepMaterial(Material material) {
      if (material == null) {
         return false;
      }
      String name = material.name();
      return name.endsWith("_SLAB") || name.endsWith("_STAIRS");
   }

   private static boolean isSolidCapMaterial(Material material) {
      if (material == null || material == Material.AIR || isRoofStepMaterial(material)) {
         return false;
      }
      String name = material.name();
      return !name.endsWith("_BANNER") && !name.endsWith("_SIGN") && !name.contains("FENCE") && !name.endsWith("_WALL")
         && !name.endsWith("_DOOR") && !name.endsWith("_TRAPDOOR") && !name.endsWith("_BUTTON") && !name.endsWith("_PRESSURE_PLATE")
         && !name.endsWith("_CARPET") && !name.endsWith("_BED") && !name.equals("LANTERN") && !name.equals("SOUL_LANTERN")
         && !name.equals("TORCH") && !name.equals("WALL_TORCH") && !name.equals("CHEST") && !name.equals("BARREL")
         && !name.equals("FLOWER_POT") && !name.equals("LECTERN") && !name.equals("ANVIL") && !name.equals("CAULDRON")
         && !name.equals("HOPPER") && !name.equals("BELL") && !name.equals("CANDLE") && !name.equals("CAMPFIRE");
   }

   private static void connectIronBars(List<BlockTask> tasks) {
      Map<String, Material> net = new HashMap<>();
      for (BlockTask task : tasks) {
         String key = task.x() + ":" + task.y() + ":" + task.z();
         if (task.material() == Material.AIR) {
            net.remove(key);
         } else {
            net.put(key, task.material());
         }
      }

      for (int i = 0; i < tasks.size(); i++) {
         BlockTask task = tasks.get(i);
         if (task.material() != Material.IRON_BARS) {
            continue;
         }
         boolean north = barConnects(net.get(task.x() + ":" + task.y() + ":" + (task.z() - 1)));
         boolean east = barConnects(net.get((task.x() + 1) + ":" + task.y() + ":" + task.z()));
         boolean south = barConnects(net.get(task.x() + ":" + task.y() + ":" + (task.z() + 1)));
         boolean west = barConnects(net.get((task.x() - 1) + ":" + task.y() + ":" + task.z()));
         String data = "north=" + north + ",east=" + east + ",south=" + south + ",west=" + west;
         tasks.set(i, new BlockTask(task.x(), task.y(), task.z(), task.material(), data, task.kind(), task.containerRole(), task.signRole()));
      }
   }

   private static boolean barConnects(Material neighbour) {
      if (neighbour == null || neighbour == Material.AIR) {
         return false;
      }
      String name = neighbour.name();
      return neighbour == Material.IRON_BARS
         || name.contains("GLASS_PANE")
         || name.contains("FENCE")
         || name.endsWith("_WALL")
         || isSolidSupport(neighbour);
   }

   private static void sortBuildPlan(List<BlockTask> plan) {
      plan.sort(Comparator.comparingInt(BlueprintPlanner::taskPhase));
   }

   private static int taskPhase(BlockTask task) {
      Material m = task.material();
      if (m == Material.WATER) {
         return 2;
      } else if (m == Material.AIR) {
         return 0;
      } else if (Tag.BANNERS.isTagged(m)
         || Tag.ALL_SIGNS.isTagged(m)
         || Tag.CROPS.isTagged(m)
         || m == Material.LANTERN
         || m == Material.SOUL_LANTERN
         || m == Material.FLOWER_POT
         || m == Material.PUMPKIN
         || m == Material.MELON) {
         return 3;
      } else {
         return !Tag.DOORS.isTagged(m)
               && !Tag.BEDS.isTagged(m)
               && m != Material.CHEST
               && m != Material.BARREL
               && m != Material.CRAFTING_TABLE
               && m != Material.FURNACE
               && m != Material.BLAST_FURNACE
               && m != Material.SMOKER
               && m != Material.CARTOGRAPHY_TABLE
               && m != Material.LOOM
               && m != Material.LECTERN
               && m != Material.ANVIL
               && m != Material.GRINDSTONE
               && m != Material.SMITHING_TABLE
               && m != Material.BREWING_STAND
               && m != Material.WATER_CAULDRON
               && m != Material.COMPOSTER
               && m != Material.BEEHIVE
               && m != Material.CAMPFIRE
               && m != Material.STONECUTTER
               && m != Material.BOOKSHELF
               && m != Material.HAY_BLOCK
            ? 0
            : 1;
      }
   }

   private static void buildStreetsNoticeKiosk(World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat) {
      Material eaveSlab = p.darkSlab;
      Material eaveStair = matchingStairFor(p.darkSlab, p.log);
      padFloor(world, t, x, y, z, 2, 2, p.polishedStone, p.stone, StructureKind.HALL);

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
               boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
               setTask(t, x + dx, y, z + dz, corner ? p.polishedStone : p.stoneBrick, StructureKind.HALL);
            }
         }
      }

      for (int dx = -2; dx <= 2; dx++) {
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + dx, y + dy, z - 2, p.plank, StructureKind.HALL));
         }
      }

      for (int px : new int[]{-2, 2}) {
         for (int pz : new int[]{-2, 2}) {
            setTask(t, x + px, y + 1, z + pz, p.stoneBrick, StructureKind.HALL);
            setTask(t, x + px, y + 2, z + pz, p.log, StructureKind.HALL);
            setTask(t, x + px, y + 3, z + pz, p.log, StructureKind.HALL);
         }
      }

      t.add(new BlockTask(x - 1, y + 2, z - 1, p.wallSign, "facing=south", StructureKind.HALL, null, SignRole.NOTICE_POLITICS));
      t.add(new BlockTask(x, y + 2, z - 1, p.wallSign, "facing=south", StructureKind.HALL, null, SignRole.NOTICE_DECREES));
      t.add(new BlockTask(x + 1, y + 2, z - 1, p.wallSign, "facing=south", StructureKind.HALL, null, SignRole.NOTICE_WANTED));
      t.add(new BlockTask(x - 1, y + 1, z - 1, p.wallSign, "facing=south", StructureKind.HALL, null, SignRole.NOTICE_BUILDS));
      t.add(new BlockTask(x + 1, y + 1, z - 1, p.wallSign, "facing=south", StructureKind.HALL, null, SignRole.NOTICE_DIPLOMACY));
      t.add(new BlockTask(x, y + 1, z - 1, Material.LECTERN, "facing=south", StructureKind.HALL));
      t.add(new BlockTask(x - 2, y + 1, z, p.woodStair, "facing=west,half=bottom", StructureKind.HALL));
      t.add(new BlockTask(x + 2, y + 1, z, p.woodStair, "facing=east,half=bottom", StructureKind.HALL));
      t.add(new BlockTask(x, y + 3, z, Material.LANTERN, "hanging=true", StructureKind.HALL));

      int ry = y + 4;
      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            int m = Math.max(Math.abs(dx), Math.abs(dz));
            if (m == 3) {
               if (Math.abs(dx) == 3 && Math.abs(dz) == 3) {
                  t.add(new BlockTask(x + dx, ry, z + dz, eaveSlab, StructureKind.HALL));
               } else {
                  String face = Math.abs(dx) == 3 ? (dx > 0 ? "west" : "east") : (dz > 0 ? "north" : "south");
                  t.add(new BlockTask(x + dx, ry, z + dz, eaveStair, "facing=" + face + ",half=bottom", StructureKind.HALL));
               }
            } else {
               t.add(new BlockTask(x + dx, ry, z + dz, p.slab, StructureKind.HALL));
            }
         }
      }

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            int m = Math.max(Math.abs(dx), Math.abs(dz));
            if (m == 2) {
               if (Math.abs(dx) == 2 && Math.abs(dz) == 2) {
                  t.add(new BlockTask(x + dx, ry + 1, z + dz, eaveSlab, StructureKind.HALL));
               } else {
                  String face = Math.abs(dx) == 2 ? (dx > 0 ? "west" : "east") : (dz > 0 ? "north" : "south");
                  t.add(new BlockTask(x + dx, ry + 1, z + dz, eaveStair, "facing=" + face + ",half=bottom", StructureKind.HALL));
               }
            } else {
               t.add(new BlockTask(x + dx, ry + 1, z + dz, p.slab, StructureKind.HALL));
            }
         }
      }

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            int m = Math.max(Math.abs(dx), Math.abs(dz));
            if (m == 1) {
               if (Math.abs(dx) == 1 && Math.abs(dz) == 1) {
                  t.add(new BlockTask(x + dx, ry + 2, z + dz, eaveSlab, StructureKind.HALL));
               } else {
                  String face = Math.abs(dx) == 1 ? (dx > 0 ? "west" : "east") : (dz > 0 ? "north" : "south");
                  t.add(new BlockTask(x + dx, ry + 2, z + dz, eaveStair, "facing=" + face + ",half=bottom", StructureKind.HALL));
               }
            } else {
               t.add(new BlockTask(x + dx, ry + 2, z + dz, p.slab, StructureKind.HALL));
            }
         }
      }

      t.add(new BlockTask(x, ry + 3, z, p.log, StructureKind.HALL));
      t.add(new BlockTask(x, ry + 4, z, bannerMat, StructureKind.BANNER));

      for (int sx : new int[]{-3, 3}) {
         for (int sz : new int[]{-3, 3}) {
            t.add(new BlockTask(x + sx, ry - 1, z + sz, Material.LANTERN, "hanging=true", StructureKind.HALL));
         }
      }

      t.add(new BlockTask(x - 1, y + 1, z + 2, Material.FLOWER_POT, StructureKind.HALL));
      t.add(new BlockTask(x + 1, y + 1, z + 2, Material.FLOWER_POT, StructureKind.HALL));
   }

   private static void buildStreetsBorderPost(World world, List<BlockTask> t, int x, int y, int z, boolean eastWest, BlueprintPlanner.Palette p, Material bannerMat) {
      for (int a = -1; a <= 1; a++) {
         for (int d = -2; d <= 2; d++) {
            int bx = axialX(eastWest, x, z, a, d);
            int bz = axialZ(eastWest, x, z, a, d);
            addFoundation(world, t, bx, y - 1, bz, p.stone);
            Material mat;
            if (a == 0) {
               mat = p.polishedStone;
            } else if (Math.abs(d) == 2) {
               mat = p.stone;
            } else {
               mat = p.stoneBrick;
            }

            t.add(new BlockTask(bx, y, bz, mat, StructureKind.BANNER));
         }
      }

      for (int a : new int[]{-1, 1}) {
         for (int dy = 1; dy <= 4; dy++) {
            int bx = axialX(eastWest, x, z, a, 0);
            int bz = axialZ(eastWest, x, z, a, 0);
            t.add(new BlockTask(bx, y + dy, bz, p.log, StructureKind.BANNER));
         }

         for (int d : new int[]{-1, 1}) {
            int bx = axialX(eastWest, x, z, a, d);
            int bz = axialZ(eastWest, x, z, a, d);
            t.add(new BlockTask(bx, y + 1, bz, p.wall, StructureKind.BANNER));
            t.add(new BlockTask(bx, y + 2, bz, Material.LANTERN, StructureKind.BANNER));
         }
      }

      t.add(new BlockTask(x, y + 1, z, p.log, StructureKind.BANNER));
      t.add(new BlockTask(x, y + 2, z, p.log, StructureKind.BANNER));
      t.add(new BlockTask(x, y + 4, z, p.log, StructureKind.BANNER));
      t.add(new BlockTask(x, y + 3, z, Material.LANTERN, "hanging=true", StructureKind.BANNER));
      t.add(new BlockTask(x, y + 5, z, p.log, StructureKind.BANNER));
      t.add(new BlockTask(x, y + 6, z, bannerMat, StructureKind.BANNER));
   }

   private static void buildStreetsTownSquare(World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat) {
      Material spireStair = matchingStairFor(p.darkSlab, p.log);
      padFloor(world, t, x, y, z, 4, 4, p.polishedStone, p.stone, StructureKind.HALL);

      for (int dx = -4; dx <= 4; dx++) {
         for (int dz = -4; dz <= 4; dz++) {
            int m = Math.max(Math.abs(dx), Math.abs(dz));
            Material mat;
            if (m == 4) {
               mat = Math.abs(dx) == 4 && Math.abs(dz) == 4 ? p.polishedStone : p.stoneBrick;
            } else if (m == 3) {
               mat = dx == 0 || dz == 0 ? p.stoneBrick : p.stone;
            } else if (m == 2) {
               mat = p.polishedStone;
            } else {
               mat = p.stoneBrick;
            }

            setTask(t, x + dx, y, z + dz, mat, StructureKind.HALL);
         }
      }

      for (int px : new int[]{-1, 1}) {
         for (int pz : new int[]{-1, 1}) {
            t.add(new BlockTask(x + px, y + 1, z + pz, p.stoneBrick, StructureKind.HALL));
            t.add(new BlockTask(x + px, y + 2, z + pz, p.log, StructureKind.HALL));
            t.add(new BlockTask(x + px, y + 3, z + pz, p.log, StructureKind.HALL));
            t.add(new BlockTask(x + px, y + 4, z + pz, p.log, StructureKind.HALL));
         }
      }

      t.add(new BlockTask(x, y + 2, z - 1, p.fence, StructureKind.HALL));
      t.add(new BlockTask(x, y + 2, z + 1, p.fence, StructureKind.HALL));
      t.add(new BlockTask(x - 1, y + 2, z, p.fence, StructureKind.HALL));
      t.add(new BlockTask(x + 1, y + 2, z, p.fence, StructureKind.HALL));

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            t.add(new BlockTask(x + dx, y + 4, z + dz, p.darkSlab, StructureKind.HALL));
         }
      }

      t.add(new BlockTask(x, y + 3, z, Material.LANTERN, "hanging=true", StructureKind.HALL));

      int sy = y + 5;
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            int m = Math.max(Math.abs(dx), Math.abs(dz));
            if (m == 2) {
               if (Math.abs(dx) == 2 && Math.abs(dz) == 2) {
                  t.add(new BlockTask(x + dx, sy, z + dz, p.darkSlab, StructureKind.HALL));
               } else {
                  String face = Math.abs(dx) == 2 ? (dx > 0 ? "west" : "east") : (dz > 0 ? "north" : "south");
                  t.add(new BlockTask(x + dx, sy, z + dz, spireStair, "facing=" + face + ",half=bottom", StructureKind.HALL));
               }
            } else {
               t.add(new BlockTask(x + dx, sy, z + dz, p.darkSlab, StructureKind.HALL));
            }
         }
      }

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            int m = Math.max(Math.abs(dx), Math.abs(dz));
            if (m == 1) {
               if (Math.abs(dx) == 1 && Math.abs(dz) == 1) {
                  t.add(new BlockTask(x + dx, sy + 1, z + dz, p.darkSlab, StructureKind.HALL));
               } else {
                  String face = Math.abs(dx) == 1 ? (dx > 0 ? "west" : "east") : (dz > 0 ? "north" : "south");
                  t.add(new BlockTask(x + dx, sy + 1, z + dz, spireStair, "facing=" + face + ",half=bottom", StructureKind.HALL));
               }
            } else {
               t.add(new BlockTask(x + dx, sy + 1, z + dz, p.darkSlab, StructureKind.HALL));
            }
         }
      }

      t.add(new BlockTask(x, sy + 2, z, p.log, StructureKind.HALL));
      t.add(new BlockTask(x, sy + 3, z, bannerMat, StructureKind.BANNER));

      for (int sx : new int[]{-4, 4}) {
         for (int sz : new int[]{-4, 4}) {
            t.add(new BlockTask(x + sx, y + 1, z + sz, p.stoneBrick, StructureKind.HALL));
            t.add(new BlockTask(x + sx, y + 2, z + sz, p.wall, StructureKind.HALL));
            t.add(new BlockTask(x + sx, y + 3, z + sz, Material.LANTERN, StructureKind.HALL));
         }
      }

      for (int dz = -1; dz <= 1; dz++) {
         t.add(new BlockTask(x - 3, y + 1, z + dz, p.woodStair, "facing=west,half=bottom", StructureKind.HALL));
         t.add(new BlockTask(x + 3, y + 1, z + dz, p.woodStair, "facing=east,half=bottom", StructureKind.HALL));
      }

      for (int dx = -2; dx <= 2; dx++) {
         boolean post = Math.abs(dx) == 2;
         t.add(new BlockTask(x + dx, y + 1, z - 4, post ? p.log : p.plank, StructureKind.HALL));
         t.add(new BlockTask(x + dx, y + 2, z - 4, post ? p.log : p.plank, StructureKind.HALL));
         t.add(new BlockTask(x + dx, y + 3, z - 4, p.darkSlab, StructureKind.HALL));
      }

      t.add(new BlockTask(x - 1, y + 2, z - 3, p.wallSign, "facing=south", StructureKind.HALL, null, SignRole.NOTICE_POLITICS));
      t.add(new BlockTask(x, y + 2, z - 3, p.wallSign, "facing=south", StructureKind.HALL, null, SignRole.NOTICE_DECREES));
      t.add(new BlockTask(x + 1, y + 2, z - 3, p.wallSign, "facing=south", StructureKind.HALL, null, SignRole.NOTICE_WANTED));

      t.add(new BlockTask(x - 2, y + 1, z + 3, Material.LECTERN, "facing=south", StructureKind.HALL));
      t.add(new BlockTask(x - 3, y + 1, z + 4, Material.FLOWER_POT, StructureKind.HALL));
      t.add(new BlockTask(x + 3, y + 1, z + 4, Material.FLOWER_POT, StructureKind.HALL));
   }

   private static void buildStreetsGrandPlaza(World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat) {
      Material pavilionStair = matchingStairFor(p.darkSlab, p.log);
      padFloor(world, t, x, y, z, 6, 6, p.stone, p.stone, StructureKind.HALL);

      for (int dx = -6; dx <= 6; dx++) {
         for (int dz = -6; dz <= 6; dz++) {
            int m = Math.max(Math.abs(dx), Math.abs(dz));
            Material mat;
            if (m == 6) {
               mat = Math.abs(dx) == 6 && Math.abs(dz) == 6 ? p.polishedStone : p.stoneBrick;
            } else if (m == 5) {
               mat = dx == 0 || dz == 0 || Math.abs(dx) == Math.abs(dz) ? p.polishedStone : p.stone;
            } else if (m == 4) {
               mat = p.polishedStone;
            } else {
               mat = p.stone;
            }

            setTask(t, x + dx, y, z + dz, mat, StructureKind.HALL);
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            int m = Math.max(Math.abs(dx), Math.abs(dz));
            if (m == 3) {
               boolean accent = dx == 0 || dz == 0 || Math.abs(dx) == 3 && Math.abs(dz) == 3;
               t.add(new BlockTask(x + dx, y + 1, z + dz, accent ? p.polishedStone : p.stoneBrick, StructureKind.HALL));
            } else if (dx == 0 && dz == 0) {
               t.add(new BlockTask(x, y + 1, z, p.polishedStone, StructureKind.HALL));
            } else {
               t.add(new BlockTask(x + dx, y + 1, z + dz, Material.WATER, StructureKind.HALL));
            }
         }
      }

      t.add(new BlockTask(x, y + 2, z, p.polishedStone, StructureKind.HALL));
      t.add(new BlockTask(x, y + 3, z, p.stoneBrick, StructureKind.HALL));
      t.add(new BlockTask(x, y + 4, z, p.polishedStone, StructureKind.HALL));
      t.add(new BlockTask(x, y + 5, z, p.polishedStone, StructureKind.HALL));
      t.add(new BlockTask(x, y + 6, z, p.stoneBrick, StructureKind.HALL));
      t.add(new BlockTask(x, y + 7, z, p.fence, StructureKind.HALL));
      t.add(new BlockTask(x, y + 8, z, bannerMat, StructureKind.BANNER));

      for (int sx : new int[]{-5, 5}) {
         for (int sz : new int[]{-5, 5}) {
            for (int px = -1; px <= 1; px += 2) {
               for (int pz = -1; pz <= 1; pz += 2) {
                  t.add(new BlockTask(x + sx + px, y + 1, z + sz + pz, p.stoneBrick, StructureKind.HALL));
                  t.add(new BlockTask(x + sx + px, y + 2, z + sz + pz, p.log, StructureKind.HALL));
                  t.add(new BlockTask(x + sx + px, y + 3, z + sz + pz, p.log, StructureKind.HALL));
               }
            }

            for (int dx = -1; dx <= 1; dx++) {
               for (int dz = -1; dz <= 1; dz++) {
                  if (Math.abs(dx) == 1 && Math.abs(dz) == 1 || dx == 0 && dz == 0) {
                     t.add(new BlockTask(x + sx + dx, y + 4, z + sz + dz, p.darkSlab, StructureKind.HALL));
                  } else {
                     String face = dx != 0 ? (dx > 0 ? "west" : "east") : (dz > 0 ? "north" : "south");
                     t.add(new BlockTask(x + sx + dx, y + 4, z + sz + dz, pavilionStair, "facing=" + face + ",half=bottom", StructureKind.HALL));
                  }
               }
            }

            t.add(new BlockTask(x + sx, y + 5, z + sz, Material.LANTERN, StructureKind.HALL));
         }
      }

      for (int dz : new int[]{2, 3}) {
         t.add(new BlockTask(x + 4, y + 1, z + dz, p.woodStair, "facing=east,half=bottom", StructureKind.HALL));
         t.add(new BlockTask(x - 4, y + 1, z - dz, p.woodStair, "facing=west,half=bottom", StructureKind.HALL));
      }

      for (int dx : new int[]{1, 2}) {
         t.add(new BlockTask(x + dx, y + 1, z + 4, p.woodStair, "facing=south,half=bottom", StructureKind.HALL));
         t.add(new BlockTask(x - dx, y + 1, z - 4, p.woodStair, "facing=north,half=bottom", StructureKind.HALL));
      }

      for (int sx : new int[]{-4, 4}) {
         for (int sz : new int[]{-4, 4}) {
            t.add(new BlockTask(x + sx, y + 1, z + sz, Material.FLOWER_POT, StructureKind.HALL));
         }
      }

      for (int sx : new int[]{-3, 3}) {
         for (int sz : new int[]{-3, 3}) {
            t.add(new BlockTask(x + sx, y + 2, z + sz, Material.LANTERN, StructureKind.HALL));
         }
      }

      t.add(new BlockTask(x + 3, y + 1, z + 4, Material.LECTERN, "facing=south", StructureKind.HALL));
   }

   private static void buildStreetsRoadSegment(World world, List<BlockTask> t, int x, int y, int z, boolean eastWest, BlueprintPlanner.Palette p) {
      for (int d = -2; d <= 2; d++) {
         for (int w = -1; w <= 1; w++) {
            int bx = axialX(eastWest, x, z, w, d);
            int bz = axialZ(eastWest, x, z, w, d);
            int by = surfaceY(world, bx, bz, y) - 1;
            addFoundation(world, t, bx, by - 1, bz, Material.DIRT);
            t.add(new BlockTask(bx, by, bz, Material.DIRT_PATH, StructureKind.ROAD));
            t.add(new BlockTask(bx, by + 1, bz, Material.AIR, StructureKind.ROAD));
            t.add(new BlockTask(bx, by + 2, bz, Material.AIR, StructureKind.ROAD));
            t.add(new BlockTask(bx, by + 3, bz, Material.AIR, StructureKind.ROAD));
         }
      }
   }

   private static void buildStreetsPavedRoad(World world, List<BlockTask> t, int x, int y, int z, boolean eastWest, BlueprintPlanner.Palette p, Material bannerMat) {
      for (int d = -2; d <= 2; d++) {
         for (int w = -2; w <= 2; w++) {
            int bx = axialX(eastWest, x, z, w, d);
            int bz = axialZ(eastWest, x, z, w, d);
            int by = surfaceY(world, bx, bz, y) - 1;
            addFoundation(world, t, bx, by - 1, bz, Material.DIRT);
            t.add(new BlockTask(bx, by, bz, Material.DIRT_PATH, StructureKind.ROAD));
            t.add(new BlockTask(bx, by + 1, bz, Material.AIR, StructureKind.ROAD));
            t.add(new BlockTask(bx, by + 2, bz, Material.AIR, StructureKind.ROAD));
            t.add(new BlockTask(bx, by + 3, bz, Material.AIR, StructureKind.ROAD));
         }
      }

      int lx = axialX(eastWest, x, z, 2, 0);
      int lz = axialZ(eastWest, x, z, 2, 0);
      int ly = surfaceY(world, lx, lz, y) - 1;
      t.add(new BlockTask(lx, ly + 1, lz, p.log, StructureKind.ROAD));
      t.add(new BlockTask(lx, ly + 2, lz, p.fence, StructureKind.ROAD));
      t.add(new BlockTask(lx, ly + 3, lz, p.fence, StructureKind.ROAD));
      t.add(new BlockTask(lx, ly + 4, lz, p.log, StructureKind.ROAD));
      t.add(new BlockTask(lx, ly + 5, lz, Material.LANTERN, StructureKind.ROAD));

      int bx2 = axialX(eastWest, x, z, -2, 0);
      int bz2 = axialZ(eastWest, x, z, -2, 0);
      int by2 = surfaceY(world, bx2, bz2, y) - 1;
      t.add(new BlockTask(bx2, by2 + 1, bz2, p.log, StructureKind.ROAD));
      t.add(new BlockTask(bx2, by2 + 2, bz2, p.fence, StructureKind.ROAD));
      t.add(new BlockTask(bx2, by2 + 3, bz2, p.log, StructureKind.ROAD));
      t.add(new BlockTask(bx2, by2 + 4, bz2, bannerMat, StructureKind.BANNER));
   }

   private static void buildStreetsStreetLamp(World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p) {
      addFoundation(world, t, x, y - 1, z, p.stone);
      t.add(new BlockTask(x, y, z, p.stoneBrick, StructureKind.BUILDING));
      t.add(new BlockTask(x, y + 1, z, p.polishedStone, StructureKind.BUILDING));
      t.add(new BlockTask(x, y + 2, z, p.wall, StructureKind.BUILDING));
      t.add(new BlockTask(x, y + 3, z, p.fence, StructureKind.BUILDING));
      t.add(new BlockTask(x, y + 4, z, p.fence, StructureKind.BUILDING));
      t.add(new BlockTask(x, y + 5, z, p.log, StructureKind.BUILDING));
      t.add(new BlockTask(x - 1, y + 5, z, p.log, StructureKind.BUILDING));
      t.add(new BlockTask(x + 1, y + 5, z, p.log, StructureKind.BUILDING));

      for (int sx : new int[]{-1, 1}) {
         t.add(new BlockTask(x + sx, y + 4, z, Material.IRON_CHAIN, StructureKind.BUILDING));
         t.add(new BlockTask(x + sx, y + 3, z, Material.LANTERN, "hanging=true", StructureKind.BUILDING));
      }

      t.add(new BlockTask(x, y + 6, z, p.darkSlab, StructureKind.BUILDING));
   }

   private static void setTask(List<BlockTask> t, int bx, int by, int bz, Material mat, StructureKind kind) {
      t.removeIf(task -> task.x() == bx && task.y() == by && task.z() == bz);
      t.add(new BlockTask(bx, by, bz, mat, kind));
   }

   private static void addCeilingChandelier(List<BlockTask> t, int x, int roofBaseY, int z, int halfX, int dx, int dz, int bottomY, StructureKind kind) {
      int layerY = roofBaseY + (halfX + 1 - Math.abs(dx));
      int supportY = dx == 0 ? layerY - 1 : layerY;

      for (int cy = supportY - 1; cy > bottomY; cy--) {
         t.add(new BlockTask(x + dx, cy, z + dz, Material.IRON_CHAIN, kind));
      }

      t.add(new BlockTask(x + dx, bottomY, z + dz, Material.LANTERN, "hanging=true", kind));
   }

   private static void addSteppedSpire(
      List<BlockTask> t, int x, int baseY, int z, int startRadius, Material cap, Material finial, StructureKind kind
   ) {
      int yy = baseY;

      for (int r = startRadius; r >= 1; r--, yy++) {
         for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
               t.add(new BlockTask(x + dx, yy, z + dz, cap, kind));
            }
         }
      }

      setTask(t, x, yy, z, finial, kind);
   }

   private static void addPediment(
      List<BlockTask> t, int x, int baseY, int z, int halfWidth, Material face, Material trim, StructureKind kind
   ) {
      for (int k = 0; k <= halfWidth; k++) {
         int w = halfWidth - k;

         for (int dx = -w; dx <= w; dx++) {
            t.add(new BlockTask(x + dx, baseY + k, z, dx == -w || dx == w || k == 0 ? trim : face, kind));
         }
      }
   }

   private static void addBattlementRing(
      List<BlockTask> t, int x, int y, int z, int half, Material wall, Material merlon, StructureKind kind
   ) {
      for (int dx = -half; dx <= half; dx++) {
         for (int dz = -half; dz <= half; dz++) {
            if (Math.abs(dx) == half || Math.abs(dz) == half) {
               t.add(new BlockTask(x + dx, y, z + dz, wall, kind));
               if (Math.floorMod(dx + dz, 2) == 0) {
                  t.add(new BlockTask(x + dx, y + 1, z + dz, merlon, kind));
               }
            }
         }
      }
   }

   private static void addLanternCupola(
      List<BlockTask> t, int x, int baseY, int z, Material drum, Material cap, Material finial, StructureKind kind
   ) {
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            if (Math.abs(dx) == 1 || Math.abs(dz) == 1) {
               t.add(new BlockTask(x + dx, baseY, z + dz, drum, kind));
               t.add(new BlockTask(x + dx, baseY + 1, z + dz, drum, kind));
            }

            t.add(new BlockTask(x + dx, baseY + 2, z + dz, cap, kind));
         }
      }

      setTask(t, x, baseY + 3, z, finial, kind);
   }

   private static int axialX(boolean eastWest, int x, int z, int across, int along) {
      return eastWest ? x + along : x + across;
   }

   private static int axialZ(boolean eastWest, int x, int z, int across, int along) {
      return eastWest ? z + across : z + along;
   }

   private static String axialData(boolean eastWest, String data) {
      if (!eastWest || data == null) {
         return data;
      }

      StringBuilder out = new StringBuilder();
      for (String part : data.split(",")) {
         String tok = part.trim();
         if (out.length() > 0) {
            out.append(',');
         }

         if (tok.startsWith("facing=")) {
            String f = tok.substring("facing=".length());
            String mapped = switch (f) {
               case "south" -> "east";
               case "east" -> "south";
               case "north" -> "west";
               case "west" -> "north";
               default -> f;
            };
            out.append("facing=").append(mapped);
         } else {
            out.append(tok);
         }
      }

      return out.toString();
   }

   private static void addStairHipRoof(
      List<BlockTask> t, int x, int baseY, int z, int halfX, int halfZ, Material stairMat, Material slabMat, StructureKind kind
   ) {
      int layers = Math.min(halfX, halfZ);

      for (int k = 0; k <= layers; k++) {
         int hx = halfX - k;
         int hz = halfZ - k;
         int yy = baseY + k;

         for (int dx = -hx; dx <= hx; dx++) {
            for (int dz = -hz; dz <= hz; dz++) {
               boolean edgeX = Math.abs(dx) == hx;
               boolean edgeZ = Math.abs(dz) == hz;

               if (k == layers || !edgeX && !edgeZ) {
                  t.add(new BlockTask(x + dx, yy, z + dz, slabMat, kind));
               } else {
                  String face = edgeX ? (dx > 0 ? "west" : "east") : (dz > 0 ? "north" : "south");
                  t.add(new BlockTask(x + dx, yy, z + dz, stairMat, "facing=" + face + ",half=bottom", kind));
               }
            }
         }
      }
   }

   private static void buildTownEntrance(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, boolean eastWest
   ) {
      StructureKind k = StructureKind.GATE;
      Material roofStair = matchingStairFor(p.darkSlab, p.plank);

      // Paved apron nine wide and five deep, polished border and medallion.
      for (int a = -4; a <= 4; a++) {
         for (int d = -2; d <= 2; d++) {
            int bx = axialX(eastWest, x, z, a, d);
            int bz = axialZ(eastWest, x, z, a, d);
            addDeepFoundation(world, t, bx, y - 1, bz, p.stone);
            boolean trim = Math.abs(a) == 4 || Math.abs(d) == 2 || a == 0 && d == 0;
            t.add(new BlockTask(bx, y - 1, bz, trim ? p.polishedStone : p.stoneBrick, StructureKind.ROAD));
         }
      }

      // Twin square gate towers, three by three, under stepped slate caps.
      for (int side : new int[]{-1, 1}) {
         for (int i = 2; i <= 4; i++) {
            int a = side * i;
            for (int d = -1; d <= 1; d++) {
               int bx = axialX(eastWest, x, z, a, d);
               int bz = axialZ(eastWest, x, z, a, d);
               boolean quoin = i == 4 && Math.abs(d) == 1;

               for (int dy = 0; dy <= 7; dy++) {
                  Material m;
                  if (dy == 0) {
                     m = p.stone;
                  } else if (dy == 6 || quoin) {
                     m = p.polishedStone;
                  } else {
                     m = p.stoneBrick;
                  }

                  if (dy == 4 && (i == 4 && d == 0 || i == 3 && Math.abs(d) == 1)) {
                     m = Material.IRON_BARS;
                  }

                  t.add(new BlockTask(bx, y + dy, bz, m, k));
               }
            }
         }

         int cx = axialX(eastWest, x, z, side * 3, 0);
         int cz = axialZ(eastWest, x, z, side * 3, 0);
         addStairHipRoof(t, cx, y + 8, cz, 1, 1, roofStair, p.darkSlab, k);
         t.add(new BlockTask(
            cx, y + 10, cz, side < 0 ? bannerMat : Material.LANTERN, side < 0 ? StructureKind.BANNER : k
         ));
      }

      // Timber tie ceiling over the passage and a pitched tile way-roof between the towers.
      for (int d = -1; d <= 1; d++) {
         t.add(new BlockTask(axialX(eastWest, x, z, 0, d), y + 4, axialZ(eastWest, x, z, 0, d), p.log, k));
      }

      if (eastWest) {
         buildGableRoofAlongZ(t, x, y + 4, z, 1, 1, roofStair, p.darkSlab, p.plank, p.log, k);
      } else {
         buildGableRoofAlongX(t, x, y + 4, z, 1, 1, roofStair, p.darkSlab, p.plank, p.log, k);
      }

      t.add(new BlockTask(x, y + 3, z, Material.LANTERN, "hanging=true", k));
      t.add(new BlockTask(x, y + 7, z, bannerMat, StructureKind.BANNER));
   }

   private static void buildTownGateKeep(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, boolean eastWest
   ) {
      StructureKind k = StructureKind.GATE;
      Material roofStair = matchingStairFor(p.darkSlab, p.plank);

      for (int a = -5; a <= 5; a++) {
         for (int d = -2; d <= 2; d++) {
            int bx = axialX(eastWest, x, z, a, d);
            int bz = axialZ(eastWest, x, z, a, d);
            addDeepFoundation(world, t, bx, y - 1, bz, p.stone);
            boolean interior = Math.abs(d) <= 1 && (Math.abs(a) <= 1 || Math.abs(a) >= 3 && Math.abs(a) <= 4);
            t.add(new BlockTask(bx, y, bz, interior ? p.polishedStone : p.stoneBrick, k));
         }
      }

      // Massive keep straddling the road: central passage, two guard chambers, stone upper mass.
      for (int dy = 1; dy <= 9; dy++) {
         for (int a = -5; a <= 5; a++) {
            for (int d = -2; d <= 2; d++) {
               boolean passage = Math.abs(a) <= 1;
               boolean chamber = Math.abs(a) >= 3 && Math.abs(a) <= 4 && Math.abs(d) <= 1;
               boolean doorway = Math.abs(a) == 2 && d == -1;
               boolean shell = Math.abs(a) == 5 || Math.abs(d) == 2;

               if (doorway && dy <= 2) {
                  continue;
               }

               Material m;
               if (passage && dy <= 3 || chamber && dy <= 3) {
                  m = Material.AIR;
               } else if (chamber && dy == 4) {
                  m = p.plank;
               } else if (dy == 1) {
                  m = p.stone;
               } else if (dy == 5 || dy == 9) {
                  m = p.polishedStone;
               } else {
                  m = p.stoneBrick;
               }

               if (passage && dy == 4 && a == 0 && Math.abs(d) == 2) {
                  m = p.polishedStone;
               }

               if (shell && dy == 7 && (Math.abs(a) == 5 && d == 0 || Math.abs(d) == 2 && (Math.abs(a) == 3 || a == 0))) {
                  m = Material.IRON_BARS;
               }

               t.add(new BlockTask(axialX(eastWest, x, z, a, d), y + dy, axialZ(eastWest, x, z, a, d), m, k));
            }
         }
      }

      for (int side : new int[]{-1, 1}) {
         int dxp = axialX(eastWest, x, z, side * 2, -1);
         int dzp = axialZ(eastWest, x, z, side * 2, -1);
         String face = side > 0 ? "west" : "east";
         t.add(new BlockTask(dxp, y + 1, dzp, p.door, axialData(eastWest, "facing=" + face + ",half=lower,open=false"), k));
         t.add(new BlockTask(dxp, y + 2, dzp, p.door, axialData(eastWest, "facing=" + face + ",half=upper,open=false"), k));
      }

      // Roof terrace with a crenellated parapet and a central lookout turret under a slate cap.
      for (int a = -5; a <= 5; a++) {
         for (int d = -2; d <= 2; d++) {
            int bx = axialX(eastWest, x, z, a, d);
            int bz = axialZ(eastWest, x, z, a, d);
            t.add(new BlockTask(bx, y + 10, bz, p.stoneBrick, k));
            boolean rim = Math.abs(a) == 5 || Math.abs(d) == 2;
            if (!rim) {
               continue;
            }

            boolean corner = Math.abs(a) == 5 && Math.abs(d) == 2;
            t.add(new BlockTask(bx, y + 11, bz, corner ? p.polishedStone : p.stoneBrick, k));
            boolean merlon = corner || (Math.abs(d) == 2 ? Math.floorMod(a, 2) == 0 : Math.floorMod(d + 1, 2) == 0);
            if (merlon) {
               t.add(new BlockTask(bx, y + 12, bz, p.stoneBrick, k));
            }
         }
      }

      int cx = axialX(eastWest, x, z, 0, 0);
      int cz = axialZ(eastWest, x, z, 0, 0);
      for (int dy = 11; dy <= 14; dy++) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
               t.add(new BlockTask(cx + dx, y + dy, cz + dz, corner || dy == 14 ? p.polishedStone : p.stoneBrick, k));
            }
         }
      }

      addStairHipRoof(t, cx, y + 15, cz, 1, 1, roofStair, p.darkSlab, k);
      t.add(new BlockTask(cx, y + 17, cz, bannerMat, StructureKind.BANNER));
      t.add(new BlockTask(x, y + 3, z, Material.LANTERN, "hanging=true", k));

      // Furnish the two narrow guard chambers inside the keep.
      for (int side : new int[]{-1, 1}) {
         furnishGuardChamber(t, x, y, z, p, k, eastWest, side, 4);
      }
   }

   private static void buildPalisade(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, boolean eastWest
   ) {
      int[] ground = new int[7];

      for (int d = -3; d <= 3; d++) {
         ground[d + 3] = surfaceY(world, axialX(eastWest, x, z, 0, d), axialZ(eastWest, x, z, 0, d), y);
      }

      int[] top = WallAltitude.profile(ground, y, WallAltitude.MAX_RISE, 1, 3);
      boolean[] broken = WallAltitude.breaks(ground, y);

      for (int d = -3; d <= 3; d++) {
         if (broken[d + 3]) {
            continue;
         }

         int bx = axialX(eastWest, x, z, 0, d);
         int bz = axialZ(eastWest, x, z, 0, d);
         int by = ground[d + 3];
         int ty = top[d + 3];
         addBoundedFoundation(world, t, bx, by - 1, bz, p.stone, WallAltitude.MAX_FOUNDATION);

         for (int wy = by; wy <= ty + 1; wy++) {
            t.add(new BlockTask(bx, wy, bz, p.log, StructureKind.WALL));
         }

         if (Math.floorMod(d, 2) == 0) {
            t.add(new BlockTask(bx, ty + 2, bz, p.strippedLog, StructureKind.WALL));
            t.add(new BlockTask(bx, ty + 3, bz, p.slab, StructureKind.WALL));
         } else {
            t.add(new BlockTask(bx, ty + 2, bz, p.fence, StructureKind.WALL));
         }

         int rx = axialX(eastWest, x, z, -1, d);
         int rz = axialZ(eastWest, x, z, -1, d);
         int rby = surfaceY(world, rx, rz, by);
         if (Math.abs(rby - y) <= WallAltitude.MAX_DEVIATION + 1) {
            addBoundedFoundation(world, t, rx, rby - 1, rz, p.stone, WallAltitude.MAX_FOUNDATION);
            int rTop = Math.max(ty, rby + 1);

            for (int wy = rby; wy <= rTop; wy++) {
               t.add(new BlockTask(rx, wy, rz, p.log, StructureKind.WALL));
            }

            t.add(new BlockTask(rx, rTop + 1, rz, p.fence, StructureKind.WALL));
         }

         if (Math.abs(d) == 2 || d == 0) {
            int fx = axialX(eastWest, x, z, 1, d);
            int fz = axialZ(eastWest, x, z, 1, d);
            int fby = surfaceY(world, fx, fz, by);
            int fTop = Math.max(ty, fby + 1);
            addBoundedFoundation(world, t, fx, fby - 1, fz, p.stone, WallAltitude.MAX_FOUNDATION);

            for (int wy = fby; wy <= fTop; wy++) {
               t.add(new BlockTask(fx, wy, fz, wy == fby ? p.log : p.strippedLog, StructureKind.WALL));
            }

            t.add(new BlockTask(fx, fTop + 1, fz, p.slab, StructureKind.WALL));
         }
      }

      if (!broken[3]) {
         t.add(new BlockTask(
            axialX(eastWest, x, z, 0, 0), top[3] + 4, axialZ(eastWest, x, z, 0, 0), bannerMat, StructureKind.BANNER
         ));
      }
   }

   private static void buildStoneWall(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, boolean eastWest
   ) {
      int[] ground = new int[9];

      for (int d = -4; d <= 4; d++) {
         ground[d + 4] = surfaceY(world, axialX(eastWest, x, z, 0, d), axialZ(eastWest, x, z, 0, d), y);
      }

      int[] top = WallAltitude.profile(ground, y, WallAltitude.MAX_RISE, 2, 2);
      boolean[] broken = WallAltitude.breaks(ground, y);

      for (int d = -4; d <= 4; d++) {
         if (broken[d + 4]) {
            continue;
         }

         int bx = axialX(eastWest, x, z, 0, d);
         int bz = axialZ(eastWest, x, z, 0, d);
         int ty = top[d + 4];
         boolean endPier = Math.abs(d) == 4;

         for (int a = -1; a <= 1; a++) {
            int cx = axialX(eastWest, x, z, a, d);
            int cz = axialZ(eastWest, x, z, a, d);
            int cby = surfaceY(world, cx, cz, ground[d + 4]);
            if (cby + WallAltitude.MAX_ABOVE_LOCAL < ty || cby > ty) {
               continue;
            }

            addBoundedFoundation(world, t, cx, cby - 1, cz, p.stone, WallAltitude.MAX_FOUNDATION);

            for (int wy = cby; wy <= ty - 1; wy++) {
               t.add(new BlockTask(cx, wy, cz, wy == cby ? p.stone : p.stoneBrick, StructureKind.WALL));
            }
         }

         if (endPier) {
            for (int a = -1; a <= 1; a++) {
               int cx = axialX(eastWest, x, z, a, d);
               int cz = axialZ(eastWest, x, z, a, d);
               t.add(new BlockTask(cx, ty, cz, a == 0 ? p.stoneBrick : p.stone, StructureKind.WALL));
               t.add(new BlockTask(cx, ty + 1, cz, p.stoneBrick, StructureKind.WALL));
               t.add(new BlockTask(cx, ty + 2, cz, p.polishedStone, StructureKind.WALL));
            }

            int px = axialX(eastWest, x, z, 0, d);
            int pz = axialZ(eastWest, x, z, 0, d);
            if (d < 0) {
               t.add(new BlockTask(px, ty + 3, pz, p.polishedStone, StructureKind.WALL));
               t.add(new BlockTask(px, ty + 4, pz, bannerMat, StructureKind.BANNER));
            } else {
               t.add(new BlockTask(px, ty + 3, pz, Material.LANTERN, StructureKind.WALL));
            }
         } else {
            t.add(new BlockTask(bx, ty, bz, p.stoneBrick, StructureKind.WALL));
            for (int a : new int[]{-1, 1}) {
               int cx = axialX(eastWest, x, z, a, d);
               int cz = axialZ(eastWest, x, z, a, d);
               int cby = surfaceY(world, cx, cz, ground[d + 4]);
               int cap = Math.min(ty + 2, cby + WallAltitude.MAX_ABOVE_LOCAL);
               if (ty <= cap) {
                  t.add(new BlockTask(cx, ty, cz, p.stone, StructureKind.WALL));
               }

               if (ty + 1 <= cap) {
                  t.add(new BlockTask(cx, ty + 1, cz, p.stoneBrick, StructureKind.WALL));
               }

               boolean merlon = a == 1 ? Math.floorMod(d, 2) == 0 : Math.floorMod(d, 2) != 0;
               if (merlon && ty + 2 <= cap) {
                  t.add(new BlockTask(cx, ty + 2, cz, p.stoneBrick, StructureKind.WALL));
               }
            }
         }
      }
   }

   private static void buildGatehouse(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, boolean eastWest
   ) {
      StructureKind k = StructureKind.GATE;
      Material roofStair = matchingStairFor(p.darkSlab, p.plank);

      // Paved gate road, thirteen wide.
      for (int a = -6; a <= 6; a++) {
         for (int d = -2; d <= 2; d++) {
            int bx = axialX(eastWest, x, z, a, d);
            int bz = axialZ(eastWest, x, z, a, d);
            addDeepFoundation(world, t, bx, y - 1, bz, p.stone);
            Material floor = Math.abs(a) <= 1 ? (a == 0 ? p.polishedStone : p.stoneBrick) : p.stoneBrick;
            t.add(new BlockTask(bx, y, bz, floor, k));
         }
      }

      // Twin five-by-five drum towers, each with a hollow guard chamber and an inner doorway.
      for (int side : new int[]{-1, 1}) {
         for (int i = 2; i <= 6; i++) {
            int a = side * i;
            for (int d = -2; d <= 2; d++) {
               int bx = axialX(eastWest, x, z, a, d);
               int bz = axialZ(eastWest, x, z, a, d);
               boolean inner = i >= 3 && i <= 5 && Math.abs(d) <= 1;
               boolean corner = (i == 2 || i == 6) && Math.abs(d) == 2;
               boolean doorway = i == 2 && d == -1;

               for (int dy = 1; dy <= 11; dy++) {
                  Material m;
                  if (doorway && dy <= 2) {
                     continue;
                  }
                  if (inner && dy <= 3) {
                     m = Material.AIR;
                  } else if (inner && dy == 4) {
                     m = p.plank;
                  } else if (dy == 1) {
                     m = p.stone;
                  } else if (corner) {
                     m = p.polishedStone;
                  } else if (dy == 8 || dy == 11) {
                     m = p.polishedStone;
                  } else {
                     m = p.stoneBrick;
                  }

                  if (dy == 6 && (i == 6 && d == 0 || i == 4 && Math.abs(d) == 2)) {
                     m = Material.IRON_BARS;
                  }

                  t.add(new BlockTask(bx, y + dy, bz, m, k));
               }
            }
         }

         int doorX = axialX(eastWest, x, z, side * 2, -1);
         int doorZ = axialZ(eastWest, x, z, side * 2, -1);
         String face = side > 0 ? "west" : "east";
         t.add(new BlockTask(doorX, y + 1, doorZ, p.door, axialData(eastWest, "facing=" + face + ",half=lower,open=false"), k));
         t.add(new BlockTask(doorX, y + 2, doorZ, p.door, axialData(eastWest, "facing=" + face + ",half=upper,open=false"), k));

         int cx = axialX(eastWest, x, z, side * 4, 0);
         int cz = axialZ(eastWest, x, z, side * 4, 0);
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               t.add(new BlockTask(cx + dx, y + 12, cz + dz, p.darkSlab, k));
            }
         }

         addStairHipRoof(t, cx, y + 13, cz, 1, 1, roofStair, p.darkSlab, k);
         t.add(new BlockTask(cx, y + 15, cz, bannerMat, StructureKind.BANNER));
      }

      // Central gate arch, timber-backed and roofed with a pitched slate gable between the towers.
      for (int a = -1; a <= 1; a++) {
         for (int d = -2; d <= 2; d++) {
            int bx = axialX(eastWest, x, z, a, d);
            int bz = axialZ(eastWest, x, z, a, d);
            for (int dy = 1; dy <= 3; dy++) {
               t.add(new BlockTask(bx, y + dy, bz, Material.AIR, k));
            }

            Material arch = a == 0 && Math.abs(d) == 2 ? p.polishedStone : p.stoneBrick;
            t.add(new BlockTask(bx, y + 4, bz, arch, k));
            for (int dy = 5; dy <= 8; dy++) {
               t.add(new BlockTask(bx, y + dy, bz, dy == 8 ? p.polishedStone : p.stoneBrick, k));
            }
         }
      }

      if (eastWest) {
         buildGableRoofAlongZ(t, x, y + 9, z, 2, 2, roofStair, p.darkSlab, p.plank, p.log, k);
      } else {
         buildGableRoofAlongX(t, x, y + 9, z, 2, 2, roofStair, p.darkSlab, p.plank, p.log, k);
      }

      t.add(new BlockTask(x, y + 3, z, Material.LANTERN, "hanging=true", k));

      // Furnish both drum-tower guard chambers: armoury stores, watch desk, stool and lantern.
      for (int side : new int[]{-1, 1}) {
         furnishGuardChamber(t, x, y, z, p, k, eastWest, side, 5);
      }
   }

   private static void furnishGuardChamber(
      List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, StructureKind k, boolean eastWest, int side, int outerA
   ) {
      t.add(new BlockTask(
         axialX(eastWest, x, z, side * outerA, -1), y + 1, axialZ(eastWest, x, z, side * outerA, -1),
         Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY
      ));
      t.add(new BlockTask(
         axialX(eastWest, x, z, side * outerA, 0), y + 1, axialZ(eastWest, x, z, side * outerA, 0),
         Material.BARREL, null, StructureKind.STORAGE, ContainerRole.ARMORY
      ));
      t.add(new BlockTask(
         axialX(eastWest, x, z, side * outerA, 1), y + 1, axialZ(eastWest, x, z, side * outerA, 1), p.darkSlab, k
      ));
      String stoolFace = "facing=" + (eastWest ? (side > 0 ? "north" : "south") : (side > 0 ? "west" : "east")) + ",half=bottom";
      t.add(new BlockTask(
         axialX(eastWest, x, z, side * (outerA - 1), 1), y + 1, axialZ(eastWest, x, z, side * (outerA - 1), 1),
         p.woodStair, stoolFace, k
      ));
      t.add(new BlockTask(
         axialX(eastWest, x, z, side * (outerA - 1), 0), y + 3, axialZ(eastWest, x, z, side * (outerA - 1), 0),
         Material.LANTERN, "hanging=true", k
      ));
   }

   private static void buildWatchtower(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      StructureKind k = StructureKind.TOWER;
      Material roofStair = matchingStairFor(p.darkSlab, p.plank);
      padFloor(world, t, x, y, z, 3, 3, p.polishedStone, p.stone, k);

      // Ground guard room: seven by seven outside, five by five inside, three high.
      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
               boolean edge = Math.abs(dx) == 3 || Math.abs(dz) == 3;
               if (!edge) {
                  t.add(new BlockTask(x + dx, y + dy, z + dz, Material.AIR, k));
                  continue;
               }

               boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
               if (dz == 3 && dx == 0 && dy <= 2) {
                  continue;
               }

               Material m;
               if (corner) {
                  m = dy == 1 ? p.stone : p.polishedStone;
               } else if (dy == 3 && (Math.abs(dx) == 3 && dz == 0 || dz == -3 && dx == 0 || Math.abs(dx) == 3 && (dz == -2 || dz == 2))) {
                  m = Material.IRON_BARS;
               } else {
                  m = dy == 1 ? p.stone : p.stoneBrick;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, m, k));
            }
         }
      }

      addDoor(t, x, y + 1, z + 3, p.door, BlockFace.SOUTH, k);

      // Guard-room ceiling with a one-block ladder opening on the centre line.
      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            t.add(new BlockTask(x + dx, y + 4, z + dz, dx == 0 && dz == 0 ? Material.AIR : p.stoneBrick, k));
         }
      }

      // Slender stone shaft with a central one-by-one ladder well.
      for (int dy = 5; dy <= 11; dy++) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
               Material m;
               if (dx == 0 && dz == 0) {
                  m = Material.AIR;
               } else if (corner) {
                  m = p.polishedStone;
               } else if (dy == 8) {
                  m = Material.IRON_BARS;
               } else {
                  m = p.stoneBrick;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, m, k));
            }
         }
      }

      // Flared lookout deck with the ladder well carried through the floor.
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
            Material m = dx == 0 && dz == 0 ? Material.AIR : (edge ? p.stoneBrick : p.plank);
            t.add(new BlockTask(x + dx, y + 12, z + dz, m, k));
         }
      }

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
            boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
            if (corner) {
               for (int dy = 13; dy <= 15; dy++) {
                  t.add(new BlockTask(x + dx, y + dy, z + dz, p.log, k));
               }
            } else if (edge) {
               t.add(new BlockTask(x + dx, y + 13, z + dz, p.fence, k));
            }
         }
      }

      addStairHipRoof(t, x, y + 16, z, 2, 2, roofStair, p.darkSlab, k);
      t.add(new BlockTask(x, y + 19, z, bannerMat, StructureKind.BANNER));

      // Ladder up the central well, with a log post carrying the lower rungs off the guard-room floor.
      for (int dy = 1; dy <= 12; dy++) {
         t.add(new BlockTask(x, y + dy, z, Material.LADDER, "facing=north", k));
      }

      for (int dy = 1; dy <= 4; dy++) {
         t.add(new BlockTask(x, y + dy, z - 1, p.log, k));
      }

      // Guard-room stores along the back wall with a watch table and two stools.
      t.add(new BlockTask(x - 2, y + 1, z - 2, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 1, y + 1, z - 2, p.plank, k));
      t.add(new BlockTask(x, y + 1, z - 2, p.plank, k));
      t.add(new BlockTask(x + 1, y + 1, z - 2, p.plank, k));
      t.add(new BlockTask(x + 2, y + 1, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 1, y + 1, z - 1, p.woodStair, "facing=south,half=bottom", k));
      t.add(new BlockTask(x + 1, y + 1, z - 1, p.woodStair, "facing=south,half=bottom", k));
      t.add(new BlockTask(x + 2, y + 1, z + 1, Material.CRAFTING_TABLE, k));
      t.add(new BlockTask(x - 1, y + 3, z, Material.LANTERN, "hanging=true", k));
      t.add(new BlockTask(x + 1, y + 3, z, Material.LANTERN, "hanging=true", k));

      // Lookout deck: a bench and a lantern hanging from the pavilion cap.
      t.add(new BlockTask(x - 1, y + 13, z + 1, p.darkSlab, k));
      t.add(new BlockTask(x, y + 15, z, Material.LANTERN, "hanging=true", k));
   }

   private static void buildGuardPost(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      StructureKind k = StructureKind.TOWER;
      Material roofStair = matchingStairFor(p.darkSlab, p.plank);
      padFloor(world, t, x, y, z, 3, 3, p.polishedStone, p.stone, k);

      // Front veranda step under the eaves.
      for (int dx = -3; dx <= 3; dx++) {
         addDeepFoundation(world, t, x + dx, y - 1, z + 4, p.stone);
         t.add(new BlockTask(x + dx, y - 1, z + 4, Math.abs(dx) == 3 ? p.polishedStone : p.stoneBrick, k));
      }

      // Timber-framed watch room: seven by seven, three high.
      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
               boolean edge = Math.abs(dx) == 3 || Math.abs(dz) == 3;
               if (!edge) {
                  t.add(new BlockTask(x + dx, y + dy, z + dz, Material.AIR, k));
                  continue;
               }

               boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
               if (dz == 3 && dx == 0 && dy <= 2) {
                  continue;
               }

               boolean window = dy == 2 && (
                  Math.abs(dx) == 3 && dz == 0 || dz == -3 && Math.abs(dx) == 1
               );

               Material m;
               if (corner) {
                  m = dy == 1 ? p.stoneBrick : p.log;
               } else if (window) {
                  m = Material.GLASS;
               } else {
                  m = dy == 1 ? p.stoneBrick : p.plank;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, m, k));
            }
         }
      }

      addDoor(t, x, y + 1, z + 3, p.door, BlockFace.SOUTH, k);

      // Veranda posts carry the overhanging eaves.
      for (int dx : new int[]{-3, 3}) {
         t.add(new BlockTask(x + dx, y, z + 4, p.stoneBrick, k));
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + dx, y + dy, z + 4, p.log, k));
         }
      }

      // Steep pyramidal slate roof, a corner chimney and a banner finial.
      addStairHipRoof(t, x, y + 4, z, 4, 4, roofStair, p.darkSlab, k);
      for (int dy = 4; dy <= 8; dy++) {
         setTask(t, x + 2, y + dy, z - 2, p.stoneBrick, k);
      }

      setTask(t, x + 2, y + 9, z - 2, p.polishedStone, k);
      t.add(new BlockTask(x, y + 9, z, bannerMat, StructureKind.BANNER));

      // Watch-room fit-out: armoury stores and a kit bench on the back wall, stool facing it, hanging lanterns.
      t.add(new BlockTask(x - 2, y + 1, z - 2, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 1, y + 1, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x, y + 1, z - 2, p.plank, k));
      t.add(new BlockTask(x + 1, y + 1, z - 2, p.plank, k));
      t.add(new BlockTask(x + 2, y + 1, z - 2, Material.CRAFTING_TABLE, k));
      t.add(new BlockTask(x, y + 1, z - 1, p.woodStair, "facing=south,half=bottom", k));
      t.add(new BlockTask(x + 1, y + 1, z - 1, p.woodStair, "facing=south,half=bottom", k));
      t.add(new BlockTask(x - 1, y + 3, z, Material.LANTERN, "hanging=true", k));
      t.add(new BlockTask(x + 1, y + 3, z, Material.LANTERN, "hanging=true", k));
   }

   private static void buildBarracks(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      StructureKind k = StructureKind.BUILDING;
      Material roofStair = matchingStairFor(p.darkSlab, p.plank);

      // Eleven-by-nine garrison hall on a stone plinth, with a ground-level porch terrace.
      for (int dx = -5; dx <= 5; dx++) {
         for (int dz = -4; dz <= 4; dz++) {
            addDeepFoundation(world, t, x + dx, y - 1, z + dz, p.stone);
            boolean rim = Math.abs(dx) == 5 || Math.abs(dz) == 4;
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, k));
            t.add(new BlockTask(x + dx, y, z + dz, rim ? p.stoneBrick : p.polishedStone, k));
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         addDeepFoundation(world, t, x + dx, y - 1, z + 5, p.stone);
         t.add(new BlockTask(x + dx, y - 1, z + 5, Math.abs(dx) == 3 ? p.stoneBrick : p.polishedStone, k));
      }

      // Ground storey: heavy stone walls and windows.
      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               boolean edge = Math.abs(dx) == 5 || Math.abs(dz) == 4;
               if (!edge) {
                  continue;
               }

               boolean corner = Math.abs(dx) == 5 && Math.abs(dz) == 4;
               boolean frontDoor = dz == 4 && dx == 0;
               boolean backDoor = dz == -4 && dx == 0;
               if ((frontDoor || backDoor) && dy <= 2) {
                  continue;
               }

               boolean window = dy == 2 && !corner && !frontDoor && !backDoor && (
                  Math.abs(dx) == 5 && Math.abs(dz) == 2
                     || Math.abs(dx) == 5 && dz == 0
                     || dz == -4 && Math.abs(dx) == 3
                     || dz == 4 && Math.abs(dx) == 3
               );

               Material m;
               if (window) {
                  m = Material.GLASS;
               } else {
                  m = dy == 1 ? p.stone : p.stoneBrick;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, m, k));
            }
         }
      }

      addDoor(t, x, y + 1, z + 4, p.door, BlockFace.SOUTH, k);
      addDoor(t, x, y + 1, z - 4, p.door, BlockFace.NORTH, k);

      // Belt course at first-floor level; the upper floor leaves a straight stair well on the west side.
      for (int dx = -5; dx <= 5; dx++) {
         for (int dz = -4; dz <= 4; dz++) {
            boolean edge = Math.abs(dx) == 5 || Math.abs(dz) == 4;
            boolean stairWell = dx == -4 && dz >= -2 && dz <= 1;
            if (stairWell) {
               t.add(new BlockTask(x + dx, y + 4, z + dz, Material.AIR, k));
            } else if (edge) {
               t.add(new BlockTask(x + dx, y + 4, z + dz, p.log, k));
            } else {
               t.add(new BlockTask(x + dx, y + 4, z + dz, p.plank, k));
            }
         }
      }

      // Upper storey: timber framing with log corners, a log top plate and two-high windows.
      for (int dy = 5; dy <= 7; dy++) {
         for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               boolean edge = Math.abs(dx) == 5 || Math.abs(dz) == 4;
               if (!edge) {
                  continue;
               }

               boolean corner = Math.abs(dx) == 5 && Math.abs(dz) == 4;
               boolean window = (dy == 5 || dy == 6) && !corner && (
                  Math.abs(dx) == 5 && (dz == -2 || dz == 0 || dz == 2)
                     || Math.abs(dz) == 4 && (dx == -3 || dx == -1 || dx == 1 || dx == 3)
               );

               Material m;
               if (corner || dy == 7) {
                  m = p.log;
               } else if (window) {
                  m = Material.GLASS;
               } else {
                  m = p.plank;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, m, k));
            }
         }
      }

      // Porch piers and lintel beam with lantern and banner at the entrance.
      for (int dx : new int[]{-3, 3}) {
         t.add(new BlockTask(x + dx, y, z + 5, p.stoneBrick, k));
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + dx, y + dy, z + 5, p.log, k));
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         t.add(new BlockTask(x + dx, y + 4, z + 5, p.log, k));
      }

      t.add(new BlockTask(x - 3, y + 5, z + 5, bannerMat, StructureKind.BANNER));
      t.add(new BlockTask(x + 3, y + 5, z + 5, Material.LANTERN, k));

      // Broad hipped slate roof, stone chimney at the rear corner and a ridge banner.
      addStairHipRoof(t, x, y + 8, z, 5, 4, roofStair, p.darkSlab, k);
      for (int dy = 8; dy <= 13; dy++) {
         setTask(t, x + 3, y + dy, z - 3, p.stoneBrick, k);
      }

      setTask(t, x + 3, y + 14, z - 3, p.polishedStone, k);
      t.add(new BlockTask(x, y + 13, z, bannerMat, StructureKind.BANNER));

      // --- Interior: ground-floor armoury and mess hall, upper bunk room ---

      // Stair run up the west wall, continuing into the first-floor landing at the north end of the well.
      t.add(new BlockTask(x - 4, y + 4, z - 2, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x - 4, y + 1, z + 1, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x - 4, y + 2, z, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x - 4, y + 3, z - 1, p.woodStair, "facing=north,half=bottom", k));

      // Ground floor, north-west: armoury corner (anvil, grindstone, fitting bench and stores).
      t.add(new BlockTask(x - 4, y + 1, z - 3, Material.ANVIL, k));
      t.add(new BlockTask(x - 3, y + 1, z - 3, Material.GRINDSTONE, "facing=south", k));
      t.add(new BlockTask(x - 2, y + 1, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 1, y + 1, z - 3, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 4, y + 1, z - 2, Material.SMITHING_TABLE, k));
      t.add(new BlockTask(x - 3, y + 1, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 2, y + 1, z - 2, p.darkSlab, k));
      t.add(new BlockTask(x - 2, y + 1, z - 1, p.woodStair, "facing=south,half=bottom", k));

      // Ground floor, centre-east: long refectory table with stools on both sides facing it.
      for (int dx = 1; dx <= 3; dx++) {
         t.add(new BlockTask(x + dx, y + 1, z, p.plank, k));
         t.add(new BlockTask(x + dx, y + 1, z - 1, p.woodStair, "facing=north,half=bottom", k));
         t.add(new BlockTask(x + dx, y + 1, z + 1, p.woodStair, "facing=south,half=bottom", k));
      }

      // Ground floor, north-east: kit corner; south-east: cook hearth.
      t.add(new BlockTask(x + 2, y + 1, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x + 3, y + 1, z - 3, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x + 4, y + 1, z - 3, Material.CRAFTING_TABLE, k));
      t.add(new BlockTask(x + 4, y + 1, z + 2, Material.FURNACE, "facing=west", k));
      t.add(new BlockTask(x + 4, y + 1, z + 3, Material.SMOKER, "facing=west", k));

      // Hanging lanterns under the first-floor joists.
      t.add(new BlockTask(x - 2, y + 3, z, Material.LANTERN, "hanging=true", k));
      t.add(new BlockTask(x + 2, y + 3, z, Material.LANTERN, "hanging=true", k));
      t.add(new BlockTask(x, y + 3, z - 2, Material.LANTERN, "hanging=true", k));
      t.add(new BlockTask(x, y + 3, z + 2, Material.LANTERN, "hanging=true", k));

      // Upper bunk room: three beds against the north wall, two against the east wall, lockers between.
      addBed(t, x - 2, y + 5, z - 2, Material.WHITE_BED, BlockFace.NORTH, k);
      addBed(t, x, y + 5, z - 2, Material.RED_BED, BlockFace.NORTH, k);
      addBed(t, x + 2, y + 5, z - 2, Material.BLUE_BED, BlockFace.NORTH, k);
      addBed(t, x + 3, y + 5, z, Material.WHITE_BED, BlockFace.EAST, k);
      addBed(t, x + 3, y + 5, z + 2, Material.BLUE_BED, BlockFace.EAST, k);
      t.add(new BlockTask(x - 3, y + 5, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 1, y + 5, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x + 1, y + 5, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x + 3, y + 5, z - 2, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));

      // Sergeant's desk in the south-west corner, stool facing it across the room side.
      t.add(new BlockTask(x - 3, y + 5, z + 3, p.darkSlab, k));
      t.add(new BlockTask(x - 3, y + 5, z + 2, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x - 4, y + 5, z + 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));

      // Lanterns hung from the roof ring over the bunk room.
      t.add(new BlockTask(x - 1, y + 7, z, Material.LANTERN, "hanging=true", k));
      t.add(new BlockTask(x + 2, y + 7, z, Material.LANTERN, "hanging=true", k));
      t.add(new BlockTask(x - 2, y + 7, z + 2, Material.LANTERN, "hanging=true", k));

      // Solid plank ceiling pads over each bunk (timber soffit under the hip roof).
      for (int dx : new int[]{-2, 0, 2}) {
         for (int dz : new int[]{-3, -2}) {
            setTask(t, x + dx, y + 8, z + dz, p.plank, k);
         }
      }

      for (int dz : new int[]{0, 2}) {
         for (int dx : new int[]{3, 4}) {
            setTask(t, x + dx, y + 8, z + dz, p.plank, k);
         }
      }
   }

   private static void buildGableRoofAlongX(
      List<BlockTask> t,
      int x,
      int baseY,
      int z,
      int halfX,
      int halfZ,
      Material stairMat,
      Material ridgeSlab,
      Material gableWall,
      Material trim,
      StructureKind kind
   ) {
      int span = halfZ + 1;

      for (int dz = -span; dz <= span; dz++) {
         int layerY = baseY + (span - Math.abs(dz));

         for (int dx = -halfX - 1; dx <= halfX + 1; dx++) {
            if (dz == 0) {
               if (Math.abs(dx) <= halfX) {
                  t.add(new BlockTask(x + dx, layerY - 1, z, trim, kind));
               }

               t.add(new BlockTask(x + dx, layerY, z, ridgeSlab, kind));
            } else {
               String face = dz < 0 ? "south" : "north";
               t.add(new BlockTask(x + dx, layerY, z + dz, stairMat, "facing=" + face + ",half=bottom", kind));
            }
         }
      }

      for (int gx : new int[]{-halfX, halfX}) {
         for (int dz = -halfZ; dz <= halfZ; dz++) {
            int topY = baseY + (span - Math.abs(dz)) - 1;

            for (int gy = baseY; gy <= topY; gy++) {
               t.add(new BlockTask(x + gx, gy, z + dz, gableWall, kind));
            }
         }
      }
   }

   private static void buildGableRoofAlongZ(
      List<BlockTask> t,
      int x,
      int baseY,
      int z,
      int halfX,
      int halfZ,
      Material stairMat,
      Material ridgeSlab,
      Material gableWall,
      Material trim,
      StructureKind kind
   ) {
      int span = halfX + 1;

      for (int dx = -span; dx <= span; dx++) {
         int layerY = baseY + (span - Math.abs(dx));

         for (int dz = -halfZ - 1; dz <= halfZ + 1; dz++) {
            if (dx == 0) {
               if (Math.abs(dz) <= halfZ) {
                  t.add(new BlockTask(x, layerY - 1, z + dz, trim, kind));
               }

               t.add(new BlockTask(x, layerY, z + dz, ridgeSlab, kind));
            } else {
               String face = dx < 0 ? "east" : "west";
               t.add(new BlockTask(x + dx, layerY, z + dz, stairMat, "facing=" + face + ",half=bottom", kind));
            }
         }
      }

      for (int gz : new int[]{-halfZ, halfZ}) {
         for (int dx = -halfX; dx <= halfX; dx++) {
            int topY = baseY + (span - Math.abs(dx)) - 1;

            for (int gy = baseY; gy <= topY; gy++) {
               t.add(new BlockTask(x + dx, gy, z + gz, gableWall, kind));
            }
         }
      }
   }

   private static void addStairHipRoof(
      List<BlockTask> t, int x, int baseY, int z, int hx, int hz,
      Material stairMat, Material deck, Material trim, StructureKind kind, int layers
   ) {
      for (int k = 0; k < layers; k++) {
         int ax = hx - k;
         int az = hz - k;
         int yy = baseY + k;

         for (int dx = -ax; dx <= ax; dx++) {
            for (int dz = -az; dz <= az; dz++) {
               boolean edgeX = Math.abs(dx) == ax;
               boolean edgeZ = Math.abs(dz) == az;
               if (!edgeX && !edgeZ) {
                  t.add(new BlockTask(x + dx, yy, z + dz, deck, kind));
               } else if (edgeX && edgeZ) {
                  t.add(new BlockTask(x + dx, yy, z + dz, trim, kind));
               } else if (edgeX) {
                  t.add(new BlockTask(x + dx, yy, z + dz, stairMat, "facing=" + (dx < 0 ? "east" : "west") + ",half=bottom", kind));
               } else {
                  t.add(new BlockTask(x + dx, yy, z + dz, stairMat, "facing=" + (dz < 0 ? "south" : "north") + ",half=bottom", kind));
               }
            }
         }
      }
   }

   private static void buildMarketStallVariant(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary, int variant
   ) {
      StructureKind kind = StructureKind.BUILDING;

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, p.stone);
            boolean rim = Math.abs(dx) == 2 || Math.abs(dz) == 2;
            Material floor = rim ? p.polishedStone : ((dx + dz) % 2 == 0 ? p.stoneBrick : p.polishedStone);
            t.add(new BlockTask(x + dx, y, z + dz, floor, kind));
         }
      }

      for (int sx : new int[]{-2, 2}) {
         for (int dy = 1; dy <= 5; dy++) {
            t.add(new BlockTask(x + sx, y + dy, z - 2, p.log, kind));
         }
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + sx, y + dy, z + 2, p.log, kind));
         }
      }

      for (int dx = -1; dx <= 1; dx++) {
         t.add(new BlockTask(x + dx, y + 1, z - 2, p.stoneBrick, kind));
         for (int dy = 2; dy <= 5; dy++) {
            t.add(new BlockTask(x + dx, y + dy, z - 2, p.plank, kind));
         }
      }

      for (int sx : new int[]{-2, 2}) {
         t.add(new BlockTask(x + sx, y + 1, z - 1, p.plank, kind));
         t.add(new BlockTask(x + sx, y + 2, z - 1, p.plank, kind));
         t.add(new BlockTask(x + sx, y + 1, z, p.plank, kind));
         t.add(new BlockTask(x + sx, y + 2, z, p.plank, kind));
         t.add(new BlockTask(x + sx, y + 1, z + 1, p.plank, kind));
      }

      for (int dx = -1; dx <= 1; dx++) {
         t.add(new BlockTask(x + dx, y + 3, z + 2, (dx & 1) == 0 ? woolPrimary : Material.WHITE_WOOL, kind));
      }

      Material roofStair = matchingStairFor(p.darkSlab, p.plank);
      int[] roofRows = new int[]{6, 6, 5, 5, 4, 4};

      for (int dz = -3; dz <= 2; dz++) {
         int rowY = y + roofRows[dz + 3];

         for (int dx = -3; dx <= 3; dx++) {
            t.add(new BlockTask(x + dx, rowY, z + dz, roofStair, "facing=north,half=bottom", kind));
         }
      }

      for (int dx = -2; dx <= 2; dx++) {
         t.add(new BlockTask(x + dx, y + 4, z, p.log, kind));
      }

      t.add(new BlockTask(x - 1, y + 1, z + 1, p.plank, kind));
      t.add(new BlockTask(x - 1, y + 2, z + 1, Material.FLOWER_POT, kind));
      t.add(new BlockTask(x + 1, y + 1, z + 1, Material.CRAFTING_TABLE, kind));
      t.add(new BlockTask(x + 1, y + 2, z + 1, variant == 2 ? Material.HAY_BLOCK : Material.MELON, kind));
      t.add(new BlockTask(x - 1, y + 1, z - 1, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.MARKET));
      t.add(new BlockTask(x, y + 1, z - 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.MARKET));
      t.add(new BlockTask(x + 1, y + 1, z - 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.MARKET));
      t.add(new BlockTask(x, y + 2, z - 1, p.wallSign, "facing=south", kind));
      t.add(new BlockTask(x, y + 3, z, Material.LANTERN, "hanging=true", kind));
   }

   private static void buildTradeHall(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind kind = StructureKind.HALL;
      int hx = 5;
      int hz = 4;

      for (int dx = -hx; dx <= hx; dx++) {
         for (int dz = -hz; dz <= hz; dz++) {
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, p.stone);
            boolean rim = Math.abs(dx) == hx || Math.abs(dz) == hz;
            boolean aisle = dx == 0 || dz == 0;
            Material floor = rim || !aisle ? p.polishedStone : p.stoneBrick;
            t.add(new BlockTask(x + dx, y, z + dz, floor, kind));
         }
      }

      for (int dy = 1; dy <= 5; dy++) {
         for (int dx = -hx; dx <= hx; dx++) {
            for (int dz = -hz; dz <= hz; dz++) {
               boolean edge = Math.abs(dx) == hx || Math.abs(dz) == hz;
               if (!edge) {
                  continue;
               }

               boolean front = dz == hz;
               boolean doorCol = front && dx == 0;
               if (doorCol && dy <= 3) {
                  continue;
               }

               boolean corner = Math.abs(dx) == hx && Math.abs(dz) == hz;
               boolean pilaster = front && Math.abs(dx) == 1;
               Material mat;
               if (corner || dy == 5 || pilaster) {
                  mat = p.polishedStone;
               } else if (dy == 1) {
                  mat = p.stone;
               } else {
                  mat = p.stoneBrick;
               }

               boolean frontWin = front && (Math.abs(dx) == 3 || Math.abs(dx) == 4) && dy >= 2 && dy <= 4;
               boolean backWin = dz == -hz && (Math.abs(dx) == 3 || Math.abs(dx) == 4) && dy >= 2 && dy <= 4;
               boolean sideWin = Math.abs(dx) == hx && (Math.abs(dz) == 1 || Math.abs(dz) == 2) && dy >= 2 && dy <= 4;
               if (frontWin || backWin || sideWin) {
                  mat = Material.GLASS;
               }

               if (doorCol && dy == 3) {
                  mat = Material.GLASS;
               }

               if (doorCol && dy == 4) {
                  mat = p.log;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      addDoor(t, x, y + 1, z + hz, p.door, BlockFace.SOUTH, kind);

      for (int dx = -1; dx <= 1; dx++) {
         addFoundation(world, t, x + dx, y - 1, z + hz + 1, p.stone);
         t.add(new BlockTask(x + dx, y, z + hz + 1, p.polishedStone, kind));
      }

      Material roofStair = matchingStairFor(p.darkSlab, p.stoneBrick);
      addStairHipRoof(t, x, y + 6, z, hx, hz, roofStair, p.darkSlab, p.log, kind, 4);

      for (int dy = 10; dy <= 11; dy++) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               boolean ring = Math.abs(dx) == 1 || Math.abs(dz) == 1;
               if (!ring) {
                  continue;
               }

               boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
               t.add(new BlockTask(x + dx, y + dy, z + dz, corner ? p.log : p.fence, kind));
            }
         }
      }

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            t.add(new BlockTask(x + dx, y + 12, z + dz, p.darkSlab, kind));
         }
      }

      t.add(new BlockTask(x, y + 11, z, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x, y + 13, z, p.polishedStone, kind));
      t.add(new BlockTask(x, y + 14, z, bannerMat, StructureKind.BANNER));

      int[] bayX = new int[]{-4, -3, 3, 4};
      ContainerRole[] bayRole = new ContainerRole[]{
         ContainerRole.MARKET_FOOD, ContainerRole.MARKET_WOOD, ContainerRole.MARKET_STONE, ContainerRole.MARKET_IRON
      };

      for (int i = 0; i < bayX.length; i++) {
         t.add(new BlockTask(x + bayX[i], y + 1, z - 2, Material.CHEST, null, StructureKind.STORAGE, bayRole[i]));
         t.add(new BlockTask(x + bayX[i], y + 2, z - 2, p.wallSign, "facing=south", kind, null, SignRole.MARKET_PRICE));
      }

      t.add(new BlockTask(x - 2, y + 1, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.MARKET));
      t.add(new BlockTask(x + 2, y + 1, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.MARKET));
      t.add(new BlockTask(x, y + 1, z - 2, p.plank, kind));
      t.add(new BlockTask(x, y + 2, z - 2, Material.LECTERN, kind));

      for (int sx : new int[]{-4, 4}) {
         for (int dz = -1; dz <= 1; dz++) {
            t.add(new BlockTask(x + sx, y + 1, z + dz, p.darkSlab, kind));
         }
      }

      t.add(new BlockTask(x - 2, y + 1, z + 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.MARKET));
      t.add(new BlockTask(x + 2, y + 1, z + 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.MARKET));
      t.add(new BlockTask(x - 4, y + 1, z + 3, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x + 4, y + 1, z + 3, Material.CRAFTING_TABLE, kind));

      for (int dx = -4; dx <= 4; dx++) {
         t.add(new BlockTask(x + dx, y + 5, z, p.log, kind));
      }

      t.add(new BlockTask(x - 2, y + 4, z, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x + 2, y + 4, z, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x + 1, y + 3, z + 3, p.wallSign, "facing=north", kind, null, SignRole.NOTICE_DIPLOMACY));
   }

   private static void buildWarehouse(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      StructureKind kind = StructureKind.STORAGE;
      int hx = 4;
      int hz = 3;

      for (int dx = -hx; dx <= hx; dx++) {
         for (int dz = -hz; dz <= hz; dz++) {
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, p.stone);
            boolean rim = Math.abs(dx) == hx || Math.abs(dz) == hz;
            t.add(new BlockTask(x + dx, y, z + dz, rim ? p.stoneBrick : p.stone, kind));
         }
      }

      for (int dy = 1; dy <= 4; dy++) {
         for (int dx = -hx; dx <= hx; dx++) {
            for (int dz = -hz; dz <= hz; dz++) {
               boolean edge = Math.abs(dx) == hx || Math.abs(dz) == hz;
               if (!edge) {
                  continue;
               }

               boolean front = dz == hz;
               if (front && Math.abs(dx) <= 1 && dy <= 3) {
                  continue;
               }

               boolean corner = Math.abs(dx) == hx && Math.abs(dz) == hz;
               Material mat;
               if (corner) {
                  mat = p.log;
               } else if (dy == 1) {
                  mat = p.stoneBrick;
               } else {
                  mat = p.plank;
               }

               if (front && Math.abs(dx) == 3 && (dy == 2 || dy == 3)) {
                  mat = Material.GLASS;
               }

               if (front && Math.abs(dx) <= 2 && dy == 4) {
                  mat = p.log;
               }

               if (Math.abs(dx) == hx && dy == 3 && Math.abs(dz) <= 2) {
                  mat = Material.GLASS;
               }

               if (dz == -hz && dy == 3 && Math.abs(dx) <= 3) {
                  mat = Material.GLASS;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      Material roofStair = matchingStairFor(p.darkSlab, p.plank);

      for (int tooth = -1; tooth <= 1; tooth++) {
         int a = tooth * 3 - 1;

         for (int k = 0; k <= 2; k++) {
            int col = a + k;
            int rowY = y + 7 - k;

            for (int dz = -hz - 1; dz <= hz + 1; dz++) {
               t.add(new BlockTask(x + col, rowY, z + dz, roofStair, "facing=west,half=bottom", kind));
            }
         }

         for (int dy = 5; dy <= 6; dy++) {
            for (int dz = -hz - 1; dz <= hz + 1; dz++) {
               t.add(new BlockTask(x + a, y + dy, z + dz, Material.GLASS, kind));
            }
         }
      }

      for (int gz : new int[]{-hz, hz}) {
         for (int dx = -hx; dx <= hx; dx++) {
            int k = (dx + 4) % 3;

            if (k == 1) {
               t.add(new BlockTask(x + dx, y + 5, z + gz, p.plank, kind));
            }
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         Material store = Math.floorMod(dx, 2) == 0 ? Material.BARREL : Material.CHEST;
         t.add(new BlockTask(x + dx, y + 1, z - 2, store, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      }

      t.add(new BlockTask(x - 3, y + 1, z, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 3, y + 1, z + 1, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x - 3, y + 2, z + 1, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x + 3, y + 1, z, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 3, y + 1, z + 1, Material.CRAFTING_TABLE, kind));

      for (int dx = -3; dx <= 3; dx++) {
         t.add(new BlockTask(x + dx, y + 4, z, p.log, kind));
      }

      t.add(new BlockTask(x - 1, y + 3, z, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x + 1, y + 3, z, Material.LANTERN, "hanging=true", kind));
   }

   private static void buildGranary(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      StructureKind kind = StructureKind.STORAGE;

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, p.stone);
            boolean rim = Math.abs(dx) == 2 || Math.abs(dz) == 2;
            t.add(new BlockTask(x + dx, y, z + dz, rim ? p.stoneBrick : p.plank, kind));
         }
      }

      for (int dy = 1; dy <= 4; dy++) {
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
               if (!edge) {
                  continue;
               }

               boolean doorCol = dz == 2 && dx == 0;
               if (doorCol && dy <= 2) {
                  continue;
               }

               boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
               Material mat;
               if (corner) {
                  mat = p.log;
               } else if (dy == 1) {
                  mat = p.stoneBrick;
               } else if (dy == 4) {
                  mat = p.fence;
               } else {
                  mat = p.plank;
               }

               if (Math.abs(dx) == 2 && dz == 0 && (dy == 2 || dy == 3)) {
                  mat = Material.GLASS;
               }

               if (dz == -2 && dx == 0 && dy == 2) {
                  mat = Material.GLASS;
               }

               if (dz == -2 && dx == 0 && dy == 3) {
                  mat = p.fence;
               }

               if (doorCol && dy == 3) {
                  mat = p.log;
               }

               if (doorCol && dy == 4) {
                  mat = p.log;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      addDoor(t, x, y + 1, z + 2, p.door, BlockFace.SOUTH, kind);
      addFoundation(world, t, x, y - 1, z + 3, p.stone);
      t.add(new BlockTask(x, y, z + 3, p.polishedStone, kind));

      Material roofStair = matchingStairFor(p.darkSlab, p.plank);
      addStairHipRoof(t, x, y + 5, z, 2, 2, roofStair, p.darkSlab, p.log, kind, 3);
      t.add(new BlockTask(x, y + 8, z, bannerMat, StructureKind.BANNER));

      t.add(new BlockTask(x - 1, y + 1, z - 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.GRANARY));
      t.add(new BlockTask(x, y + 1, z - 1, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.GRANARY));
      t.add(new BlockTask(x + 1, y + 1, z - 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.GRANARY));
      t.add(new BlockTask(x - 1, y + 1, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.GRANARY));
      t.add(new BlockTask(x + 1, y + 1, z + 1, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x + 1, y + 2, z + 1, Material.HAY_BLOCK, kind));

      for (int dx = -1; dx <= 1; dx++) {
         t.add(new BlockTask(x + dx, y + 4, z, p.log, kind));
      }

      t.add(new BlockTask(x, y + 3, z, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x, y + 3, z + 1, p.wallSign, "facing=north", kind));
   }

   private static void buildBathhouse(World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p) {
      StructureKind kind = StructureKind.BUILDING;
      int hx = 4;
      int hz = 4;

      for (int dx = -hx; dx <= hx; dx++) {
         for (int dz = -hz; dz <= hz; dz++) {
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, p.stone);
            boolean rim = Math.abs(dx) == hx || Math.abs(dz) == hz;
            boolean centre = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
            t.add(new BlockTask(x + dx, y, z + dz, rim || centre ? p.polishedStone : p.stoneBrick, kind));
         }
      }

      for (int dy = 1; dy <= 5; dy++) {
         for (int dx = -hx; dx <= hx; dx++) {
            for (int dz = -hz; dz <= hz; dz++) {
               boolean edge = Math.abs(dx) == hx || Math.abs(dz) == hz;
               if (!edge) {
                  continue;
               }

               boolean front = dz == hz;
               boolean doorCol = front && dx == 0;
               if (doorCol && dy <= 3) {
                  continue;
               }

               boolean corner = Math.abs(dx) == hx && Math.abs(dz) == hz;
               boolean pilaster = front && Math.abs(dx) == 1;
               Material mat;
               if (corner || pilaster || dy == 5) {
                  mat = p.polishedStone;
               } else if (dy == 1) {
                  mat = p.stone;
               } else {
                  mat = p.stoneBrick;
               }

               boolean frontWin = front && (Math.abs(dx) == 2 || Math.abs(dx) == 3) && dy >= 2 && dy <= 4;
               boolean backWin = dz == -hz && (Math.abs(dx) == 2 || Math.abs(dx) == 3) && dy >= 2 && dy <= 4;
               boolean sideWin = Math.abs(dx) == hx && (Math.abs(dz) == 2 || Math.abs(dz) == 3) && dy >= 2 && dy <= 4;
               if (frontWin || backWin || sideWin) {
                  mat = Material.GLASS;
               }

               if (doorCol && dy == 3) {
                  mat = Material.GLASS;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      addDoor(t, x, y + 1, z + hz, p.door, BlockFace.SOUTH, kind);

      for (int dx = -hx; dx <= hx; dx++) {
         for (int dz = -hz; dz <= hz; dz++) {
            if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
               continue;
            }

            boolean rim = Math.abs(dx) == hx || Math.abs(dz) == hz;
            t.add(new BlockTask(x + dx, y + 6, z + dz, rim ? p.polishedStone : p.stoneBrick, kind));
            if (rim) {
               t.add(new BlockTask(x + dx, y + 7, z + dz, p.polishedStone, kind));
            }
         }
      }

      for (int dy = 7; dy <= 8; dy++) {
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               boolean ring = Math.abs(dx) == 2 || Math.abs(dz) == 2;
               if (!ring) {
                  continue;
               }

               boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
               boolean mid = dx == 0 || dz == 0;
               Material mat = corner ? p.polishedStone : (mid ? Material.GLASS : p.stoneBrick);
               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      Material domeStair = matchingStairFor(p.darkSlab, p.stoneBrick);
      addStairHipRoof(t, x, y + 9, z, 2, 2, domeStair, p.darkSlab, p.polishedStone, kind, 3);

      for (int sx : new int[]{-3, 3}) {
         for (int dy = 7; dy <= 9; dy++) {
            t.add(new BlockTask(x + sx, y + dy, z - 3, Material.BRICKS, kind));
         }

         t.add(new BlockTask(x + sx, y + 10, z - 3, Material.CAMPFIRE, kind));
      }

      for (int dx = -hx; dx <= hx; dx++) {
         addFoundation(world, t, x + dx, y - 1, z + hz + 1, p.stone);
         t.add(new BlockTask(x + dx, y, z + hz + 1, p.polishedStone, kind));
      }

      for (int cx : new int[]{-3, -1, 1, 3}) {
         for (int dy = 1; dy <= 4; dy++) {
            t.add(new BlockTask(x + cx, y + dy, z + hz + 1, p.polishedStone, kind));
         }
      }

      for (int dx = -hx; dx <= hx; dx++) {
         t.add(new BlockTask(x + dx, y + 5, z + hz + 1, p.polishedStone, kind));
      }

      addPediment(t, x, y + 6, z + hz + 1, 3, p.polishedStone, p.stoneBrick, kind);
      t.add(new BlockTask(x - 2, y + 4, z + hz + 1, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x + 2, y + 4, z + hz + 1, Material.LANTERN, "hanging=true", kind));

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            setTask(t, x + dx, y, z + dz, Material.WATER, kind);
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         t.add(new BlockTask(x + dx, y + 1, z - 3, p.slab, kind));
      }

      for (int sx : new int[]{-3, 3}) {
         for (int dz = -1; dz <= 1; dz++) {
            t.add(new BlockTask(x + sx, y + 1, z + dz, p.darkSlab, kind));
         }
      }

      t.add(new BlockTask(x + 3, y + 1, z + 3, Material.WATER_CAULDRON, "level=3", kind));
      t.add(new BlockTask(x - 3, y + 1, z + 3, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 2, y + 5, z, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x + 2, y + 5, z, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x, y + 8, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x, y + 7, z, Material.LANTERN, "hanging=true", kind));
   }

   private static void buildApothecary(World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p) {
      StructureKind kind = StructureKind.WORKSHOP;
      int hx = 2;
      int hz = 3;

      for (int dx = -hx; dx <= hx; dx++) {
         for (int dz = -hz; dz <= hz; dz++) {
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, p.stone);
            boolean rim = Math.abs(dx) == hx || Math.abs(dz) == hz;
            t.add(new BlockTask(x + dx, y, z + dz, rim ? p.stoneBrick : p.polishedStone, kind));
         }
      }

      for (int dy = 1; dy <= 4; dy++) {
         for (int dx = -hx; dx <= hx; dx++) {
            for (int dz = -hz; dz <= hz; dz++) {
               boolean edge = Math.abs(dx) == hx || Math.abs(dz) == hz;
               if (!edge) {
                  continue;
               }

               boolean front = dz == hz;
               boolean doorCol = front && dx == 0;
               if (doorCol && dy <= 2) {
                  continue;
               }

               boolean corner = Math.abs(dx) == hx && Math.abs(dz) == hz;
               Material mat;
               if (corner) {
                  mat = p.log;
               } else if (dy == 1) {
                  mat = p.strippedLog;
               } else {
                  mat = p.plank;
               }

               boolean frontWin = front && Math.abs(dx) == 1 && (dy == 2 || dy == 3);
               boolean sideWin = Math.abs(dx) == hx && (dz == -1 || dz == 0) && (dy == 2 || dy == 3);
               boolean backWin = dz == -hz && dx == 0 && dy == 3;
               if (frontWin || sideWin || backWin) {
                  mat = Material.GLASS;
               }

               if (doorCol && dy == 3) {
                  mat = Material.GLASS;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      addDoor(t, x, y + 1, z + hz, p.door, BlockFace.SOUTH, kind);
      Material roofStair = matchingStairFor(p.darkSlab, p.plank);
      buildGableRoofAlongZ(t, x, y + 5, z, hx, hz, roofStair, p.darkSlab, p.plank, p.log, kind);
      setTask(t, x, y + 6, z + hz, Material.GLASS, kind);
      setTask(t, x, y + 6, z - hz, Material.GLASS, kind);

      for (int dy = 5; dy <= 7; dy++) {
         setTask(t, x - 2, y + dy, z - 2, Material.BRICKS, kind);
      }

      setTask(t, x - 2, y + 8, z - 2, p.darkSlab, kind);

      t.add(new BlockTask(x - 1, y + 1, z - 2, Material.BREWING_STAND, kind));
      t.add(new BlockTask(x, y + 1, z - 2, Material.WATER_CAULDRON, "level=3", kind));
      t.add(new BlockTask(x + 1, y + 1, z - 2, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));

      for (int dz = 0; dz <= 1; dz++) {
         t.add(new BlockTask(x - 1, y + 1, z + dz, p.plank, kind));
         t.add(new BlockTask(x + 1, y + 1, z + dz, p.plank, kind));
         t.add(new BlockTask(x - 1, y + 2, z + dz, Material.FLOWER_POT, kind));
      }

      t.add(new BlockTask(x + 1, y + 2, z, Material.FLOWER_POT, kind));
      t.add(new BlockTask(x + 1, y + 2, z + 1, Material.LECTERN, kind));
      t.add(new BlockTask(x - 1, y + 3, z - 2, p.darkSlab, kind));
      t.add(new BlockTask(x + 1, y + 3, z - 2, p.darkSlab, kind));
      t.add(new BlockTask(x - 1, y + 4, z - 2, Material.FLOWER_POT, kind));
      t.add(new BlockTask(x + 1, y + 4, z - 2, Material.FLOWER_POT, kind));

      t.add(new BlockTask(x, y + 6, z - 1, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x, y + 6, z + 1, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x, y + 4, z + 4, p.wallSign, "facing=south", kind));
   }

   private static void buildHerbalConservatory(World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p) {
      StructureKind kind = StructureKind.WORKSHOP;
      int hx = 4;
      int hz = 3;

      for (int dx = -hx; dx <= hx; dx++) {
         for (int dz = -hz; dz <= hz; dz++) {
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, p.stone);
            boolean rim = Math.abs(dx) == hx || Math.abs(dz) == hz;
            t.add(new BlockTask(x + dx, y, z + dz, rim ? p.stoneBrick : p.polishedStone, kind));
         }
      }

      for (int dx = -hx; dx <= hx; dx++) {
         for (int dz = -hz; dz <= hz; dz++) {
            boolean edge = Math.abs(dx) == hx || Math.abs(dz) == hz;
            if (!edge) {
               continue;
            }

            boolean doorCol = dz == hz && dx == 0;
            boolean post = Math.abs(dz) == hz && (Math.abs(dx) == hx || Math.abs(dx) == 2) || Math.abs(dx) == hx && dz == 0;
            if (post) {
               for (int dy = 1; dy <= 4; dy++) {
                  t.add(new BlockTask(x + dx, y + dy, z + dz, p.log, kind));
               }
            } else if (doorCol) {
               t.add(new BlockTask(x + dx, y + 3, z + dz, Material.GLASS, kind));
               t.add(new BlockTask(x + dx, y + 4, z + dz, p.log, kind));
            } else {
               t.add(new BlockTask(x + dx, y + 1, z + dz, p.stoneBrick, kind));
               t.add(new BlockTask(x + dx, y + 2, z + dz, Material.GLASS, kind));
               t.add(new BlockTask(x + dx, y + 3, z + dz, Material.GLASS, kind));
               t.add(new BlockTask(x + dx, y + 4, z + dz, p.log, kind));
            }
         }
      }

      addDoor(t, x, y + 1, z + hz, p.door, BlockFace.SOUTH, kind);

      for (int dz = -hz; dz <= hz; dz++) {
         int roofY = y + 5 + (dz == 0 ? 2 : (Math.abs(dz) == hz ? 0 : 1));

         for (int dx = -hx - 1; dx <= hx + 1; dx++) {
            t.add(new BlockTask(x + dx, roofY, z + dz, Material.GLASS, kind));
         }
      }

      for (int dx = -hx - 1; dx <= hx + 1; dx++) {
         t.add(new BlockTask(x + dx, y + 5, z - hz - 1, p.darkSlab, kind));
         t.add(new BlockTask(x + dx, y + 5, z + hz + 1, p.darkSlab, kind));
      }

      for (int gx : new int[]{-hx, hx}) {
         for (int dz = -hz + 1; dz <= hz - 1; dz++) {
            int roofY = y + 5 + (dz == 0 ? 2 : 1);

            for (int gy = y + 5; gy < roofY; gy++) {
               t.add(new BlockTask(x + gx, gy, z + dz, dz == 0 ? p.log : p.plank, kind));
            }
         }
      }

      for (int dx = -hx - 1; dx <= hx + 1; dx++) {
         t.add(new BlockTask(x + dx, y + 8, z, p.log, kind));
      }

      for (int dx = -3; dx <= 3; dx++) {
         t.add(new BlockTask(x + dx, y + 1, z - 2, Material.MOSS_BLOCK, kind));
         t.add(new BlockTask(x + dx, y + 2, z - 2, Material.FLOWERING_AZALEA, kind));
      }

      t.add(new BlockTask(x - 3, y + 1, z - 1, Material.WATER_CAULDRON, "level=3", kind));
      t.add(new BlockTask(x + 3, y + 1, z - 1, Material.BARREL, null, kind, ContainerRole.GRANARY));

      for (int dx = -2; dx <= 2; dx++) {
         t.add(new BlockTask(x + dx, y + 1, z - 1, p.plank, kind));
      }

      t.add(new BlockTask(x - 2, y + 2, z - 1, Material.FLOWER_POT, kind));
      t.add(new BlockTask(x - 1, y + 2, z - 1, Material.FLOWER_POT, kind));
      t.add(new BlockTask(x, y + 2, z - 1, Material.LECTERN, kind));
      t.add(new BlockTask(x + 1, y + 2, z - 1, Material.FLOWER_POT, kind));
      t.add(new BlockTask(x + 2, y + 2, z - 1, Material.FLOWER_POT, kind));

      t.add(new BlockTask(x - 3, y + 1, z + 1, Material.COMPOSTER, kind));

      for (int dx : new int[]{-2, -1, 1, 2, 3}) {
         t.add(new BlockTask(x + dx, y + 1, z + 1, Material.MOSS_BLOCK, kind));
         t.add(new BlockTask(x + dx, y + 1, z + 2, Material.MOSS_BLOCK, kind));
      }

      t.add(new BlockTask(x - 2, y + 2, z + 1, Material.FLOWERING_AZALEA, kind));
      t.add(new BlockTask(x + 2, y + 2, z + 1, Material.FLOWERING_AZALEA, kind));

      for (int dx = -3; dx <= 3; dx++) {
         t.add(new BlockTask(x + dx, y + 4, z, p.log, kind));
      }

      t.add(new BlockTask(x - 2, y + 3, z, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x, y + 3, z, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x + 2, y + 3, z, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x, y + 4, z + 4, p.wallSign, "facing=south", kind));
   }

   private static void addGableRoofZ(
      List<BlockTask> t, int x, int wallTopY, int z, int halfX, int zLo, int zHi,
      Material stairMat, Material ridgeMat, Material trimMat, StructureKind kind
   ) {
      int spanX = halfX + 1;
      for (int dx = -spanX; dx <= spanX; dx++) {
         int layerY = wallTopY + (spanX - Math.abs(dx));
         for (int dz = zLo; dz <= zHi; dz++) {
            boolean eaveEnd = dz == zLo || dz == zHi;
            if (dx == 0) {
               t.add(new BlockTask(x, wallTopY + spanX - 1, z + dz, trimMat, kind));
               t.add(new BlockTask(x, wallTopY + spanX, z + dz, ridgeMat, kind));
            } else {
               String face = dx < 0 ? "east" : "west";
               t.add(new BlockTask(x + dx, layerY, z + dz, stairMat, "facing=" + face + ",half=bottom", kind));
               if (eaveEnd && Math.abs(dx) < spanX) {
                  String inv = dx < 0 ? "west" : "east";
                  t.add(new BlockTask(x + dx, layerY - 1, z + dz, stairMat, "facing=" + inv + ",half=top", kind));
               }
            }
         }
      }
   }

   private static void addGableRoofX(
      List<BlockTask> t, int x, int wallTopY, int z, int halfZ, int xLo, int xHi,
      Material stairMat, Material ridgeMat, Material trimMat, StructureKind kind
   ) {
      int spanZ = halfZ + 1;
      for (int dz = -spanZ; dz <= spanZ; dz++) {
         int layerY = wallTopY + (spanZ - Math.abs(dz));
         for (int dx = xLo; dx <= xHi; dx++) {
            boolean eaveEnd = dx == xLo || dx == xHi;
            if (dz == 0) {
               t.add(new BlockTask(x + dx, wallTopY + spanZ - 1, z, trimMat, kind));
               t.add(new BlockTask(x + dx, wallTopY + spanZ, z, ridgeMat, kind));
            } else {
               String face = dz < 0 ? "south" : "north";
               t.add(new BlockTask(x + dx, layerY, z + dz, stairMat, "facing=" + face + ",half=bottom", kind));
               if (eaveEnd && Math.abs(dz) < spanZ) {
                  String inv = dz < 0 ? "north" : "south";
                  t.add(new BlockTask(x + dx, layerY - 1, z + dz, stairMat, "facing=" + inv + ",half=top", kind));
               }
            }
         }
      }
   }

   private static void fillGableZ(List<BlockTask> t, int x, int wallTopY, int z, int halfX, int gableZ, Material mat, StructureKind kind) {
      int spanX = halfX + 1;
      for (int dx = -halfX; dx <= halfX; dx++) {
         int topY = wallTopY + (spanX - Math.abs(dx)) - 1;
         for (int gy = wallTopY + 1; gy <= topY; gy++) {
            t.add(new BlockTask(x + dx, gy, z + gableZ, mat, kind));
         }
      }
   }

   private static void fillGableX(List<BlockTask> t, int x, int wallTopY, int z, int halfZ, int gableX, Material mat, StructureKind kind) {
      int spanZ = halfZ + 1;
      for (int dz = -halfZ; dz <= halfZ; dz++) {
         int topY = wallTopY + (spanZ - Math.abs(dz)) - 1;
         for (int gy = wallTopY + 1; gy <= topY; gy++) {
            t.add(new BlockTask(x + gableX, gy, z + dz, mat, kind));
         }
      }
   }

   private static void addStep(List<BlockTask> t, World world, int bx, int y, int bz, Material mat, StructureKind kind, Material fill) {
      addFoundation(world, t, bx, y - 1, bz, fill);
      t.add(new BlockTask(bx, y, bz, mat, kind));
   }

   private static void hwClear(List<BlockTask> t, int bx, int by, int bz) {
      t.removeIf(task -> task.x() == bx && task.y() == by && task.z() == bz);
   }

   private static void hwGlass(List<BlockTask> t, int bx, int by, int bz, StructureKind kind) {
      setTask(t, bx, by, bz, Material.GLASS, kind);
   }

   private static void hwHangLantern(List<BlockTask> t, int bx, int by, int bz, StructureKind kind) {
      hwClear(t, bx, by, bz);
      t.add(new BlockTask(bx, by, bz, Material.LANTERN, "hanging=true", kind));
   }

   private static void hwSign(List<BlockTask> t, int bx, int by, int bz, Material sign, String data, StructureKind kind) {
      hwClear(t, bx, by, bz);
      t.add(new BlockTask(bx, by, bz, sign, data, kind));
   }

   private static void hwDoor(List<BlockTask> t, int bx, int by, int bz, Material door, StructureKind kind) {
      hwClear(t, bx, by, bz);
      hwClear(t, bx, by + 1, bz);
      addDoor(t, bx, by, bz, door, BlockFace.SOUTH, kind);
   }

   private static void hwBox(
      List<BlockTask> t, int x, int baseY, int z, int dx0, int dx1, int dz0, int dz1,
      int height, Material wall, Material pillar, Material band, StructureKind kind
   ) {
      for (int dy = 0; dy < height; dy++) {
         int yy = baseY + dy;
         for (int dx = dx0; dx <= dx1; dx++) {
            for (int dz = dz0; dz <= dz1; dz++) {
               boolean edgeX = dx == dx0 || dx == dx1;
               boolean edgeZ = dz == dz0 || dz == dz1;
               if (!edgeX && !edgeZ) {
                  continue;
               }
               Material mat = edgeX && edgeZ ? pillar : (dy == 0 ? band : wall);
               t.add(new BlockTask(x + dx, yy, z + dz, mat, kind));
            }
         }
      }
   }

   private static void hwBoxSym(
      List<BlockTask> t, int x, int baseY, int z, int halfX, int halfZ, int height,
      Material wall, Material pillar, Material band, StructureKind kind
   ) {
      hwBox(t, x, baseY, z, -halfX, halfX, -halfZ, halfZ, height, wall, pillar, band, kind);
   }

   private static void hwFill(
      List<BlockTask> t, int x, int yy, int z, int dx0, int dx1, int dz0, int dz1, Material mat, StructureKind kind
   ) {
      for (int dx = dx0; dx <= dx1; dx++) {
         for (int dz = dz0; dz <= dz1; dz++) {
            setTask(t, x + dx, yy, z + dz, mat, kind);
         }
      }
   }

   private static void hwHipRoof(
      List<BlockTask> t, int x, int baseY, int z, int halfX, int halfZ, Material base, Material layer, Material cap, StructureKind kind
   ) {
      int layers = Math.min(halfX, halfZ);
      for (int k = 0; k <= layers; k++) {
         int hx = halfX - k;
         int hz = halfZ - k;
         int yy = baseY + k;
         for (int dx = -hx; dx <= hx; dx++) {
            for (int dz = -hz; dz <= hz; dz++) {
               setTask(t, x + dx, yy, z + dz, k == 0 ? base : (k == layers ? cap : layer), kind);
            }
         }
      }
   }

   private static void hwChimney(
      List<BlockTask> t, int bx, int yFrom, int yTo, int bz, Material body, Material cap, StructureKind kind
   ) {
      for (int yy = yFrom; yy <= yTo; yy++) {
         setTask(t, bx, yy, bz, body, kind);
      }
      setTask(t, bx, yTo + 1, bz, cap, kind);
   }

   private static void hwStairRun(List<BlockTask> t, int bx, int y, int bz, int run, Material stair, StructureKind kind) {
      for (int i = 0; i < run; i++) {
         hwClear(t, bx, y + 1 + i, bz - i);
         t.add(new BlockTask(bx, y + 1 + i, bz - i, stair, "facing=north,half=bottom", kind));
      }
   }

   private static void buildCottageVariant(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary, int variant
   ) {
      StructureKind kind = StructureKind.HOUSE;
      int design = Math.floorMod(variant + Math.abs(x * 3 + z * 7), 4);
      if (design == 1) {
         padFloor(world, t, x, y, z, 3, 2, p.plank, p.stone, kind);
         hwBoxSym(t, x, y + 1, z, 3, 2, 4, p.stoneBrick, p.log, p.stone, kind);
         hwDoor(t, x, y + 1, z + 2, p.door, kind);
         hwGlass(t, x - 2, y + 2, z + 2, kind);
         hwGlass(t, x + 2, y + 2, z + 2, kind);
         hwGlass(t, x - 3, y + 2, z, kind);
         hwGlass(t, x + 3, y + 2, z, kind);
         hwGlass(t, x - 2, y + 2, z - 2, kind);
         hwGlass(t, x + 2, y + 2, z - 2, kind);
         hwFill(t, x, y + 4, z, -2, 2, -1, 1, p.plank, kind);
         fillGableX(t, x, y + 4, z, 2, 3, p.stoneBrick, kind);
         fillGableX(t, x, y + 4, z, 2, -3, p.stoneBrick, kind);
         addGableRoofX(t, x, y + 4, z, 2, -4, 4, p.woodStair, p.darkSlab, p.log, kind);
         hwGlass(t, x - 3, y + 5, z, kind);
         hwGlass(t, x + 3, y + 5, z, kind);
         for (int dx = -1; dx <= 1; dx++) {
            setTask(t, x + dx, y + 5, z + 3, p.plank, kind);
            setTask(t, x + dx, y + 6, z + 3, p.plank, kind);
            setTask(t, x + dx, y + 7, z + 3, p.darkSlab, kind);
            setTask(t, x + dx, y + 7, z + 2, p.darkSlab, kind);
         }
         setTask(t, x, y + 6, z + 3, Material.GLASS, kind);
         hwChimney(t, x - 3, y + 1, y + 7, z - 1, Material.BRICKS, Material.BRICK_WALL, kind);
         addStep(t, world, x, y, z + 3, p.stoneBrick, kind, p.stone);
         hwHangLantern(t, x - 1, y + 3, z + 3, kind);
         hwHangLantern(t, x + 1, y + 3, z + 3, kind);
         hwHangLantern(t, x, y + 3, z + 3, kind);
      } else if (design == 2) {
         padFloor(world, t, x, y, z, 2, 3, p.plank, p.stone, kind);
         hwBoxSym(t, x, y + 1, z, 2, 3, 4, p.plank, p.strippedLog, p.stoneBrick, kind);
         hwDoor(t, x, y + 1, z + 3, p.door, kind);
         hwGlass(t, x - 2, y + 2, z - 1, kind);
         hwGlass(t, x - 2, y + 2, z + 1, kind);
         hwGlass(t, x + 2, y + 2, z - 1, kind);
         hwGlass(t, x + 2, y + 2, z + 1, kind);
         hwGlass(t, x - 1, y + 2, z - 3, kind);
         hwGlass(t, x + 1, y + 2, z - 3, kind);
         hwGlass(t, x - 1, y + 2, z + 3, kind);
         hwGlass(t, x + 1, y + 2, z + 3, kind);
         hwHipRoof(t, x, y + 4, z, 3, 4, p.plank, p.darkSlab, p.stoneBrick, kind);
         hwChimney(t, x + 2, y + 1, y + 8, z - 1, Material.BRICKS, Material.BRICK_WALL, kind);
         addStep(t, world, x, y, z + 4, p.stoneBrick, kind, p.stone);
      } else if (design == 3) {
         padFloor(world, t, x, y, z, 3, 2, p.stoneBrick, p.stone, kind);
         hwBoxSym(t, x, y + 1, z, 3, 2, 4, p.polishedStone, p.log, p.stoneBrick, kind);
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = 3; dz <= 4; dz++) {
               setTask(t, x + dx, y, z + dz, p.stoneBrick, kind);
               addFoundation(world, t, x + dx, y - 1, z + dz, p.stone);
            }
         }
         for (int dy = 0; dy < 4; dy++) {
            for (int dz = 2; dz <= 4; dz++) {
               for (int dx : new int[]{-1, 1}) {
                  t.add(new BlockTask(x + dx, y + 1 + dy, z + dz, dy == 0 ? p.stoneBrick : p.polishedStone, kind));
               }
            }
            for (int dx : new int[]{-1, 1}) {
               t.add(new BlockTask(x + dx, y + 1 + dy, z + 4, p.log, kind));
            }
         }
         for (int dy = 2; dy < 4; dy++) {
            setTask(t, x, y + 1 + dy, z + 4, p.polishedStone, kind);
         }
         hwDoor(t, x, y + 1, z + 4, p.door, kind);
         hwClear(t, x, y + 1, z + 2);
         hwClear(t, x, y + 2, z + 2);
         hwClear(t, x, y + 3, z + 2);
         hwGlass(t, x - 1, y + 2, z + 3, kind);
         hwGlass(t, x + 1, y + 2, z + 3, kind);
         hwGlass(t, x - 2, y + 2, z - 2, kind);
         hwGlass(t, x + 2, y + 2, z - 2, kind);
         hwGlass(t, x - 3, y + 2, z - 1, kind);
         hwGlass(t, x - 3, y + 2, z + 1, kind);
         hwGlass(t, x + 3, y + 2, z - 1, kind);
         hwGlass(t, x + 3, y + 2, z + 1, kind);
         hwGlass(t, x - 2, y + 2, z + 2, kind);
         hwGlass(t, x + 2, y + 2, z + 2, kind);
         hwFill(t, x, y + 4, z, -2, 2, -1, 1, p.plank, kind);
         setTask(t, x, y + 4, z + 2, p.plank, kind);
         setTask(t, x, y + 4, z + 3, p.plank, kind);
         setTask(t, x, y + 4, z + 4, p.plank, kind);
         fillGableX(t, x, y + 4, z, 2, 3, p.polishedStone, kind);
         fillGableX(t, x, y + 4, z, 2, -3, p.polishedStone, kind);
         addGableRoofX(t, x, y + 4, z, 2, -4, 4, p.woodStair, p.darkSlab, p.log, kind);
         hwGlass(t, x + 3, y + 5, z, kind);
         hwGlass(t, x - 3, y + 5, z, kind);
         fillGableZ(t, x, y + 4, z, 1, 4, p.polishedStone, kind);
         addGableRoofZ(t, x, y + 4, z, 1, 2, 4, p.woodStair, p.darkSlab, p.log, kind);
         setTask(t, x, y + 5, z + 4, Material.GLASS, kind);
         hwChimney(t, x + 2, y + 1, y + 7, z - 2, Material.BRICKS, Material.BRICK_WALL, kind);
      } else {
         padFloor(world, t, x, y, z, 3, 3, p.plank, p.stone, kind);
         hwBoxSym(t, x, y + 1, z, 3, 3, 4, p.plank, p.log, p.stoneBrick, kind);
         hwDoor(t, x, y + 1, z + 3, p.door, kind);
         hwGlass(t, x - 3, y + 2, z - 1, kind);
         hwGlass(t, x - 3, y + 2, z + 1, kind);
         hwGlass(t, x + 3, y + 2, z - 1, kind);
         hwGlass(t, x + 3, y + 2, z + 1, kind);
         hwGlass(t, x - 2, y + 2, z - 3, kind);
         hwGlass(t, x + 2, y + 2, z - 3, kind);
         hwGlass(t, x - 2, y + 2, z + 3, kind);
         hwGlass(t, x + 2, y + 2, z + 3, kind);
         hwFill(t, x, y + 4, z, -2, 2, -2, 2, p.plank, kind);
         fillGableZ(t, x, y + 4, z, 3, 3, p.plank, kind);
         fillGableZ(t, x, y + 4, z, 3, -3, p.plank, kind);
         addGableRoofZ(t, x, y + 4, z, 3, -4, 4, p.woodStair, p.darkSlab, p.log, kind);
         hwGlass(t, x, y + 6, z + 3, kind);
         hwGlass(t, x, y + 6, z - 3, kind);
         hwChimney(t, x + 3, y + 1, y + 9, z - 2, Material.BRICKS, Material.BRICK_WALL, kind);
         for (int dx = -1; dx <= 1; dx++) {
            addStep(t, world, x + dx, y, z + 4, p.stoneBrick, kind, p.stone);
         }
         for (int px : new int[]{-2, 2}) {
            for (int dy = 1; dy <= 3; dy++) {
               t.add(new BlockTask(x + px, y + dy, z + 4, p.log, kind));
            }
         }
         for (int dx = -2; dx <= 2; dx++) {
            setTask(t, x + dx, y + 4, z + 4, p.darkSlab, kind);
         }
         hwHangLantern(t, x - 1, y + 3, z + 4, kind);
         hwHangLantern(t, x + 1, y + 3, z + 4, kind);
      }
      hwFurnishCottage(t, x, y, z, p, woolPrimary, design, kind);
   }

   private static void buildHouse(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary, int variant
   ) {
      StructureKind kind = StructureKind.HOUSE;
      padFloor(world, t, x, y, z, 4, 3, p.polishedStone, p.stone, kind);
      hwBoxSym(t, x, y + 1, z, 4, 3, 4, p.plank, p.log, p.stoneBrick, kind);
      hwDoor(t, x, y + 1, z + 3, p.door, kind);
      hwGlass(t, x - 2, y + 2, z + 3, kind);
      hwGlass(t, x + 2, y + 2, z + 3, kind);
      hwGlass(t, x - 4, y + 2, z - 1, kind);
      hwGlass(t, x - 4, y + 2, z + 1, kind);
      hwGlass(t, x + 4, y + 2, z - 1, kind);
      hwGlass(t, x + 4, y + 2, z + 1, kind);
      hwGlass(t, x - 2, y + 2, z - 3, kind);
      hwGlass(t, x + 2, y + 2, z - 3, kind);
      hwFill(t, x, y + 4, z, -3, 3, -2, 2, p.plank, kind);
      for (int dz = -1; dz <= 2; dz++) {
         hwClear(t, x - 3, y + 4, z + dz);
      }
      hwStairRun(t, x - 3, y, z + 2, 4, p.woodStair, kind);
      hwBoxSym(t, x, y + 5, z, 4, 3, 4, p.plank, p.log, p.stoneBrick, kind);
      for (int dx : new int[]{-2, 0, 2}) {
         hwGlass(t, x + dx, y + 6, z + 3, kind);
         hwGlass(t, x + dx, y + 7, z + 3, kind);
         hwGlass(t, x + dx, y + 6, z - 3, kind);
         hwGlass(t, x + dx, y + 7, z - 3, kind);
      }
      for (int dz : new int[]{-1, 1}) {
         hwGlass(t, x - 4, y + 6, z + dz, kind);
         hwGlass(t, x - 4, y + 7, z + dz, kind);
         hwGlass(t, x + 4, y + 6, z + dz, kind);
         hwGlass(t, x + 4, y + 7, z + dz, kind);
      }
      hwFill(t, x, y + 8, z, -3, 3, -2, 2, p.plank, kind);
      fillGableX(t, x, y + 8, z, 3, 4, p.plank, kind);
      fillGableX(t, x, y + 8, z, 3, -4, p.plank, kind);
      addGableRoofX(t, x, y + 8, z, 3, -5, 5, p.woodStair, p.darkSlab, p.log, kind);
      hwGlass(t, x + 4, y + 10, z, kind);
      hwGlass(t, x - 4, y + 10, z, kind);
      hwChimney(t, x - 4, y + 1, y + 11, z - 2, Material.BRICKS, Material.BRICK_WALL, kind);
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = 4; dz <= 5; dz++) {
            setTask(t, x + dx, y, z + dz, p.plank, kind);
            addFoundation(world, t, x + dx, y - 1, z + dz, p.stone);
         }
      }
      for (int px : new int[]{-2, 2}) {
         for (int dy = 1; dy <= 4; dy++) {
            t.add(new BlockTask(x + px, y + dy, z + 5, p.log, kind));
         }
      }
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = 4; dz <= 5; dz++) {
            setTask(t, x + dx, y + 5, z + dz, p.darkSlab, kind);
         }
      }
      hwHangLantern(t, x - 1, y + 4, z + 5, kind);
      hwHangLantern(t, x + 1, y + 4, z + 5, kind);
      hwFurnishHouse(t, x, y, z, p, woolPrimary, kind);
   }

   private static void buildLonghouse(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary, int variant
   ) {
      StructureKind kind = StructureKind.HOUSE;
      padFloor(world, t, x, y, z, 6, 3, p.plank, p.stone, kind);
      hwBoxSym(t, x, y + 1, z, 6, 3, 4, p.plank, p.log, p.stoneBrick, kind);
      hwDoor(t, x, y + 1, z + 3, p.door, kind);
      for (int dx : new int[]{-4, -2, 2, 4}) {
         hwGlass(t, x + dx, y + 2, z + 3, kind);
         hwGlass(t, x + dx, y + 2, z - 3, kind);
      }
      for (int dz : new int[]{-1, 1}) {
         hwGlass(t, x - 6, y + 2, z + dz, kind);
         hwGlass(t, x + 6, y + 2, z + dz, kind);
      }
      hwFill(t, x, y + 4, z, -5, 5, -2, 2, p.plank, kind);
      fillGableX(t, x, y + 4, z, 3, 6, p.plank, kind);
      fillGableX(t, x, y + 4, z, 3, -6, p.plank, kind);
      addGableRoofX(t, x, y + 4, z, 3, -7, 7, p.woodStair, p.darkSlab, p.log, kind);
      hwGlass(t, x + 6, y + 6, z, kind);
      hwGlass(t, x - 6, y + 6, z, kind);
      setTask(t, x, y + 9, z, Material.CAMPFIRE, kind);
      setTask(t, x - 1, y + 9, z, p.darkSlab, kind);
      setTask(t, x + 1, y + 9, z, p.darkSlab, kind);
      for (int dx = -1; dx <= 1; dx++) {
         setTask(t, x + dx, y + 10, z, p.darkSlab, kind);
      }
      for (int px : new int[]{-2, 2}) {
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + px, y + dy, z + 4, p.log, kind));
         }
      }
      for (int dx = -2; dx <= 2; dx++) {
         setTask(t, x + dx, y + 4, z + 4, p.darkSlab, kind);
      }
      hwHangLantern(t, x - 1, y + 3, z + 4, kind);
      hwHangLantern(t, x + 1, y + 3, z + 4, kind);
      for (int dx = -1; dx <= 1; dx++) {
         addStep(t, world, x + dx, y, z + 4, p.stoneBrick, kind, p.stone);
      }
      hwFurnishLonghouse(t, x, y, z, p, woolPrimary, kind);
   }

   private static void buildTownhouse(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary, int variant
   ) {
      StructureKind kind = StructureKind.HOUSE;
      padFloor(world, t, x, y, z, 3, 4, p.stoneBrick, p.stone, kind);
      hwBoxSym(t, x, y + 1, z, 3, 4, 4, p.stoneBrick, p.strippedLog, p.polishedStone, kind);
      hwDoor(t, x, y + 1, z + 4, p.door, kind);
      hwGlass(t, x - 2, y + 2, z + 4, kind);
      hwGlass(t, x + 2, y + 2, z + 4, kind);
      for (int dz : new int[]{-2, 0, 2}) {
         hwGlass(t, x - 3, y + 2, z + dz, kind);
         hwGlass(t, x + 3, y + 2, z + dz, kind);
      }
      hwGlass(t, x - 2, y + 2, z - 4, kind);
      hwGlass(t, x + 2, y + 2, z - 4, kind);
      hwFill(t, x, y + 4, z, -2, 2, -3, 3, p.plank, kind);
      for (int dz = 0; dz <= 3; dz++) {
         hwClear(t, x - 2, y + 4, z + dz);
      }
      hwStairRun(t, x - 2, y, z + 3, 4, p.woodStair, kind);
      hwBoxSym(t, x, y + 5, z, 3, 4, 4, p.plank, p.strippedLog, p.stoneBrick, kind);
      for (int dx : new int[]{-2, 2}) {
         hwGlass(t, x + dx, y + 6, z + 4, kind);
         hwGlass(t, x + dx, y + 7, z + 4, kind);
      }
      for (int dz : new int[]{-2, 0, 2}) {
         hwGlass(t, x - 3, y + 6, z + dz, kind);
         hwGlass(t, x - 3, y + 7, z + dz, kind);
         hwGlass(t, x + 3, y + 6, z + dz, kind);
         hwGlass(t, x + 3, y + 7, z + dz, kind);
      }
      hwGlass(t, x - 2, y + 6, z - 4, kind);
      hwGlass(t, x + 2, y + 6, z - 4, kind);
      hwFill(t, x, y + 8, z, -2, 2, -3, 3, p.plank, kind);
      fillGableZ(t, x, y + 8, z, 3, 4, p.plank, kind);
      fillGableZ(t, x, y + 8, z, 3, -4, p.plank, kind);
      addGableRoofZ(t, x, y + 8, z, 3, -5, 4, p.woodStair, p.darkSlab, p.log, kind);
      hwGlass(t, x, y + 10, z + 4, kind);
      for (int k = 0; k <= 3; k++) {
         int w = 3 - k;
         for (int dx = -w; dx <= w; dx++) {
            setTask(t, x + dx, y + 9 + k, z + 5, p.polishedStone, kind);
         }
      }
      setTask(t, x, y + 13, z + 5, p.strippedLog, kind);
      setTask(t, x, y + 14, z + 5, bannerMat, kind);
      for (int dx = -3; dx <= 3; dx++) {
         Material awning = Math.floorMod(dx, 2) == 0 ? woolPrimary : Material.WHITE_WOOL;
         setTask(t, x + dx, y + 4, z + 5, awning, kind);
      }
      for (int px : new int[]{-3, 3}) {
         addStep(t, world, x + px, y, z + 5, p.stoneBrick, kind, p.stone);
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + px, y + dy, z + 5, p.log, kind));
         }
      }
      addStep(t, world, x, y, z + 5, p.stoneBrick, kind, p.stone);
      hwHangLantern(t, x - 1, y + 3, z + 5, kind);
      hwHangLantern(t, x + 1, y + 3, z + 5, kind);
      hwChimney(t, x - 3, y + 1, y + 9, z - 4, Material.BRICKS, Material.BRICK_WALL, kind);
      hwChimney(t, x + 3, y + 1, y + 9, z - 4, Material.BRICKS, Material.BRICK_WALL, kind);
      hwFurnishTownhouse(t, x, y, z, p, woolPrimary, kind);
   }

   private static void buildManor(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary, int variant
   ) {
      StructureKind kind = StructureKind.HOUSE;
      padFloor(world, t, x, y, z, 5, 5, p.polishedStone, p.stone, kind);
      hwBoxSym(t, x, y + 1, z, 5, 5, 4, p.stoneBrick, p.polishedStone, p.stone, kind);
      hwGlass(t, x - 2, y + 2, z + 5, kind);
      hwGlass(t, x + 2, y + 2, z + 5, kind);
      for (int dz : new int[]{-4, -2, 2}) {
         hwGlass(t, x - 5, y + 2, z + dz, kind);
      }
      for (int dz : new int[]{-4, -2, 0}) {
         hwGlass(t, x + 5, y + 2, z + dz, kind);
      }
      for (int dx : new int[]{-4, -2, 2, 4}) {
         hwGlass(t, x + dx, y + 2, z - 5, kind);
      }
      hwFill(t, x, y + 4, z, -4, 4, -4, 4, p.plank, kind);
      for (int dz = 0; dz <= 3; dz++) {
         hwClear(t, x - 4, y + 4, z + dz);
      }
      hwStairRun(t, x - 4, y, z + 3, 4, p.woodStair, kind);
      hwBoxSym(t, x, y + 5, z, 5, 5, 4, p.polishedStone, p.stoneBrick, p.stoneBrick, kind);
      for (int dx : new int[]{-2, 2}) {
         for (int yy = 6; yy <= 7; yy++) {
            hwGlass(t, x + dx, y + yy, z + 5, kind);
         }
      }
      for (int dz : new int[]{-4, -2, 0, 2}) {
         for (int yy = 6; yy <= 7; yy++) {
            hwGlass(t, x - 5, y + yy, z + dz, kind);
         }
      }
      for (int dz : new int[]{-4, -2, 0}) {
         for (int yy = 6; yy <= 7; yy++) {
            hwGlass(t, x + 5, y + yy, z + dz, kind);
         }
      }
      for (int dx : new int[]{-4, -2, 2, 4}) {
         for (int yy = 6; yy <= 7; yy++) {
            hwGlass(t, x + dx, y + yy, z - 5, kind);
         }
      }
      hwFill(t, x, y + 8, z, -4, 4, -4, 4, p.plank, kind);
      hwHipRoof(t, x, y + 8, z, 6, 6, p.plank, p.darkSlab, p.stoneBrick, kind);
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            setTask(t, x + dx, y + 14, z + dz, p.stoneBrick, kind);
         }
      }
      addLanternCupola(t, x, y + 15, z, p.stoneBrick, p.darkSlab, Material.IRON_BLOCK, kind);
      setTask(t, x, y + 15, z, Material.LANTERN, kind);
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = 0; dz <= 1; dz++) {
            setTask(t, x + dx, y, z + 5 + dz, p.polishedStone, kind);
            addFoundation(world, t, x + dx, y - 1, z + 5 + dz, p.stone);
         }
      }
      hwClear(t, x, y + 1, z + 5);
      hwClear(t, x, y + 2, z + 5);
      for (int dx : new int[]{-1, 1}) {
         for (int yy = 1; yy <= 7; yy++) {
            setTask(t, x + dx, y + yy, z + 6, p.polishedStone, kind);
         }
         hwGlass(t, x + dx, y + 2, z + 6, kind);
         hwGlass(t, x + dx, y + 5, z + 6, kind);
      }
      hwDoor(t, x, y + 1, z + 6, p.door, kind);
      for (int yy = 3; yy <= 7; yy++) {
         setTask(t, x, y + yy, z + 6, p.polishedStone, kind);
      }
      hwGlass(t, x, y + 5, z + 6, kind);
      addPediment(t, x, y + 8, z + 6, 1, p.polishedStone, p.stoneBrick, kind);
      setTask(t, x, y + 10, z + 6, p.darkSlab, kind);
      for (int dx = 3; dx <= 5; dx++) {
         for (int dz = 3; dz <= 5; dz++) {
            for (int yy = y + 1; yy <= y + 13; yy++) {
               boolean corner = (dx == 3 || dx == 5) && (dz == 3 || dz == 5);
               setTask(t, x + dx, yy, z + dz, corner ? p.polishedStone : p.stoneBrick, kind);
            }
         }
      }
      hwGlass(t, x + 4, y + 6, z + 5, kind);
      hwGlass(t, x + 4, y + 10, z + 5, kind);
      hwGlass(t, x + 5, y + 6, z + 4, kind);
      hwGlass(t, x + 5, y + 10, z + 4, kind);
      addSteppedSpire(t, x + 4, y + 14, z + 4, 1, p.darkSlab, Material.IRON_BLOCK, kind);
      hwChimney(t, x + 4, y + 1, y + 12, z - 4, Material.BRICKS, Material.BRICK_WALL, kind);
      hwFurnishManor(t, x, y, z, p, woolPrimary, kind);
   }

   private static void buildFisherHut(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary, int variant
   ) {
      StructureKind kind = StructureKind.WORKSHOP;
      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            t.add(new BlockTask(x + dx, y, z + dz, p.plank, kind));
            if (Math.abs(dx) == 3 || Math.abs(dz) == 3) {
               addDeepFoundation(world, t, x + dx, y - 1, z + dz, p.log);
            }
         }
      }
      hwBox(t, x, y + 1, z, -3, 3, -3, 0, 4, p.plank, p.log, p.stoneBrick, kind);
      hwDoor(t, x, y + 1, z, p.door, kind);
      hwGlass(t, x - 2, y + 2, z, kind);
      hwGlass(t, x + 2, y + 2, z, kind);
      hwGlass(t, x - 3, y + 2, z - 1, kind);
      hwGlass(t, x + 3, y + 2, z - 1, kind);
      hwGlass(t, x - 1, y + 2, z - 3, kind);
      hwGlass(t, x + 1, y + 2, z - 3, kind);
      hwFill(t, x, y + 4, z, -2, 2, -2, -1, p.plank, kind);
      int[] roofY = {8, 8, 7, 7, 6, 6, 5, 4, 4};
      for (int dz = -3; dz <= 0; dz++) {
         int ry = roofY[dz + 4];
         for (int yy = y + 5; yy < y + ry; yy++) {
            setTask(t, x - 3, yy, z + dz, p.plank, kind);
            setTask(t, x + 3, yy, z + dz, p.plank, kind);
         }
         int gy = Math.min(y + 6, y + ry - 1);
         if (gy > y + 5) {
            setTask(t, x - 3, gy, z + dz, Material.GLASS, kind);
            setTask(t, x + 3, gy, z + dz, Material.GLASS, kind);
         }
      }
      for (int yy = y + 5; yy <= y + 7; yy++) {
         for (int dx = -3; dx <= 3; dx++) {
            setTask(t, x + dx, yy, z - 3, p.plank, kind);
         }
      }
      setTask(t, x, y + 7, z - 3, Material.GLASS, kind);
      for (int i = 0; i < roofY.length; i++) {
         int dz = -4 + i;
         for (int dx = -4; dx <= 4; dx++) {
            setTask(t, x + dx, y + roofY[i], z + dz, p.plank, kind);
         }
      }
      for (int px : new int[]{-3, 3}) {
         for (int dy = 1; dy <= 5; dy++) {
            t.add(new BlockTask(x + px, y + dy, z + 1, p.log, kind));
         }
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + px, y + dy, z + 3, p.log, kind));
         }
         addDeepFoundation(world, t, x + px, y + 1, z + 1, p.log);
         addDeepFoundation(world, t, x + px, y - 1, z + 3, p.log);
      }
      for (int dx : new int[]{-2, -1, 1, 2}) {
         t.add(new BlockTask(x + dx, y + 1, z + 3, p.fence, kind));
      }
      for (int dz : new int[]{2}) {
         t.add(new BlockTask(x - 3, y + 1, z + dz, p.fence, kind));
         t.add(new BlockTask(x + 3, y + 1, z + dz, p.fence, kind));
      }
      hwHangLantern(t, x - 2, y + 5, z + 1, kind);
      hwHangLantern(t, x + 2, y + 5, z + 1, kind);
      hwHangLantern(t, x, y + 3, z + 3, kind);
      t.add(new BlockTask(x - 2, y + 1, z + 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.GRANARY));
      t.add(new BlockTask(x + 2, y + 1, z + 2, Material.CRAFTING_TABLE, kind));
      hwFurnishFisherHut(t, x, y, z, p, woolPrimary, kind);
   }

   private static void buildTavernInn(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary, int variant
   ) {
      StructureKind kind = StructureKind.HOUSE;
      padFloor(world, t, x, y, z, 5, 4, p.polishedStone, p.stone, kind);
      hwBoxSym(t, x, y + 1, z, 5, 4, 4, p.stoneBrick, p.log, p.stone, kind);
      hwDoor(t, x, y + 1, z + 4, p.door, kind);
      for (int dx : new int[]{-2, 2}) {
         hwGlass(t, x + dx, y + 2, z + 4, kind);
      }
      for (int dz : new int[]{-2, 0, 2}) {
         hwGlass(t, x - 5, y + 2, z + dz, kind);
         hwGlass(t, x + 5, y + 2, z + dz, kind);
      }
      for (int dx : new int[]{-2, 2}) {
         hwGlass(t, x + dx, y + 2, z - 4, kind);
      }
      hwFill(t, x, y + 4, z, -4, 4, -3, 3, p.plank, kind);
      for (int dz = 0; dz <= 3; dz++) {
         hwClear(t, x - 4, y + 4, z + dz);
      }
      hwStairRun(t, x - 4, y, z + 3, 4, p.woodStair, kind);
      hwBoxSym(t, x, y + 5, z, 5, 4, 4, p.plank, p.log, p.stoneBrick, kind);
      for (int dx : new int[]{-4, -2, 2, 4}) {
         hwGlass(t, x + dx, y + 6, z + 4, kind);
         hwGlass(t, x + dx, y + 7, z + 4, kind);
         hwGlass(t, x + dx, y + 6, z - 4, kind);
      }
      for (int dz : new int[]{-2, 0, 2}) {
         for (int yy = 6; yy <= 7; yy++) {
            hwGlass(t, x - 5, y + yy, z + dz, kind);
            hwGlass(t, x + 5, y + yy, z + dz, kind);
         }
      }
      hwFill(t, x, y + 8, z, -4, 4, -3, 3, p.plank, kind);
      fillGableX(t, x, y + 8, z, 4, 5, p.plank, kind);
      fillGableX(t, x, y + 8, z, 4, -5, p.plank, kind);
      addGableRoofX(t, x, y + 8, z, 4, -6, 6, p.woodStair, p.darkSlab, p.log, kind);
      hwGlass(t, x + 5, y + 10, z, kind);
      hwGlass(t, x + 5, y + 11, z, kind);
      hwGlass(t, x - 5, y + 10, z, kind);
      hwGlass(t, x - 5, y + 11, z, kind);
      for (int dx = -4; dx <= 4; dx++) {
         for (int dz = 5; dz <= 6; dz++) {
            setTask(t, x + dx, y + 4, z + dz, p.plank, kind);
         }
      }
      for (int px : new int[]{-4, -2, 2, 4}) {
         addStep(t, world, x + px, y, z + 6, p.stoneBrick, kind, p.stone);
         for (int dy = 1; dy <= 8; dy++) {
            t.add(new BlockTask(x + px, y + dy, z + 6, p.log, kind));
         }
      }
      for (int dx = -4; dx <= 4; dx++) {
         setTask(t, x + dx, y + 9, z + 6, p.plank, kind);
      }
      for (int dx = -3; dx <= 3; dx++) {
         t.add(new BlockTask(x + dx, y + 5, z + 6, p.fence, kind));
      }
      hwDoor(t, x + 1, y + 5, z + 4, p.door, kind);
      hwHangLantern(t, x - 3, y + 8, z + 6, kind);
      hwHangLantern(t, x + 3, y + 8, z + 6, kind);
      hwSign(t, x - 2, y + 3, z + 4, p.wallSign, "facing=south", kind);
      hwSign(t, x + 2, y + 3, z + 4, p.wallSign, "facing=south", kind);
      hwChimney(t, x - 5, y + 1, y + 12, z - 2, Material.BRICKS, Material.BRICK_WALL, kind);
      hwFurnishTavernInn(t, x, y, z, p, woolPrimary, kind);
   }

   private static void inHang(List<BlockTask> t, int bx, int ceilY, int bz, StructureKind kind) {
      t.removeIf(task -> task.x() == bx && task.y() == ceilY - 1 && task.z() == bz);
      t.add(new BlockTask(bx, ceilY - 1, bz, Material.LANTERN, "hanging=true", kind));
   }

   private static void inTable(List<BlockTask> t, int bx, int by, int bz, BlueprintPlanner.Palette p, StructureKind kind) {
      t.removeIf(task -> task.x() == bx && task.y() == by && task.z() == bz);
      t.add(new BlockTask(bx, by, bz, p.fence, kind));
      t.removeIf(task -> task.x() == bx && task.y() == by + 1 && task.z() == bz);
      t.add(new BlockTask(bx, by + 1, bz, p.darkSlab, kind));
   }

   private static void inChair(List<BlockTask> t, int bx, int by, int bz, String seatFaces, BlueprintPlanner.Palette p, StructureKind kind) {
      String blockFacing = switch (seatFaces) {
         case "north" -> "south";
         case "south" -> "north";
         case "east" -> "west";
         default -> "east";
      };
      t.removeIf(task -> task.x() == bx && task.y() == by && task.z() == bz);
      t.add(new BlockTask(bx, by, bz, p.woodStair, "facing=" + blockFacing + ",half=bottom", kind));
   }

   private static void inRug(List<BlockTask> t, int bx, int by, int bz, Material carpet, StructureKind kind) {
      t.removeIf(task -> task.x() == bx && task.y() == by && task.z() == bz);
      t.add(new BlockTask(bx, by, bz, carpet, kind));
   }

   private static void inPut(List<BlockTask> t, int bx, int by, int bz, Material mat, StructureKind kind) {
      t.removeIf(task -> task.x() == bx && task.y() == by && task.z() == bz);
      t.add(new BlockTask(bx, by, bz, mat, kind));
   }

   private static void inStore(List<BlockTask> t, int bx, int by, int bz, Material mat) {
      t.removeIf(task -> task.x() == bx && task.y() == by && task.z() == bz);
      t.add(new BlockTask(bx, by, bz, mat, null, StructureKind.STORAGE, ContainerRole.GRANARY));
   }

   private static void hwFurnishCottage(
      List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material woolPrimary, int design, StructureKind kind
   ) {
      Material accent = woolPrimary == Material.WHITE_WOOL ? Material.LIGHT_BLUE_BED : Material.RED_BED;
      Material rug = woolCarpetFor(woolPrimary);
      if (design == 1) {
         addBed(t, x - 1, y + 1, z, Material.WHITE_BED, BlockFace.NORTH, kind);
         addBed(t, x + 1, y + 1, z, accent, BlockFace.NORTH, kind);
         inPut(t, x - 2, y + 1, z - 1, Material.FURNACE, kind);
         inStore(t, x + 2, y + 1, z - 1, Material.CHEST);
         inPut(t, x + 2, y + 1, z + 1, Material.CRAFTING_TABLE, kind);
         inRug(t, x, y + 1, z, rug, kind);
         inRug(t, x, y + 1, z + 1, rug, kind);
         inHang(t, x - 1, y + 4, z + 1, kind);
         inHang(t, x + 1, y + 4, z + 1, kind);
      } else if (design == 2) {
         addBed(t, x - 1, y + 1, z - 1, Material.WHITE_BED, BlockFace.NORTH, kind);
         addBed(t, x, y + 1, z - 1, accent, BlockFace.NORTH, kind);
         inPut(t, x + 1, y + 1, z - 2, Material.CRAFTING_TABLE, kind);
         inPut(t, x + 1, y + 1, z - 1, Material.FURNACE, kind);
         inPut(t, x - 1, y + 1, z, Material.BOOKSHELF, kind);
         inRug(t, x, y + 1, z, rug, kind);
         inRug(t, x, y + 1, z + 1, rug, kind);
         inHang(t, x, y + 4, z, kind);
         inHang(t, x, y + 4, z + 1, kind);
      } else if (design == 3) {
         addBed(t, x - 1, y + 1, z, Material.WHITE_BED, BlockFace.NORTH, kind);
         addBed(t, x + 1, y + 1, z, accent, BlockFace.NORTH, kind);
         inPut(t, x + 2, y + 1, z, Material.FURNACE, kind);
         inPut(t, x - 2, y + 1, z, Material.CRAFTING_TABLE, kind);
         inStore(t, x + 1, y + 1, z + 1, Material.CHEST);
         inStore(t, x - 1, y + 1, z + 1, Material.BARREL);
         inRug(t, x, y + 1, z, rug, kind);
         inRug(t, x, y + 1, z + 1, rug, kind);
         inRug(t, x, y + 1, z + 2, rug, kind);
         inRug(t, x, y + 1, z + 3, rug, kind);
         inHang(t, x, y + 4, z + 1, kind);
         inHang(t, x, y + 4, z + 3, kind);
      } else {
         addBed(t, x - 1, y + 1, z - 1, Material.WHITE_BED, BlockFace.NORTH, kind);
         addBed(t, x, y + 1, z - 1, accent, BlockFace.NORTH, kind);
         addBed(t, x + 1, y + 1, z - 1, Material.YELLOW_BED, BlockFace.NORTH, kind);
         inTable(t, x - 1, y + 1, z, p, kind);
         inChair(t, x - 2, y + 1, z, "east", p, kind);
         inChair(t, x - 1, y + 1, z + 1, "north", p, kind);
         inPut(t, x + 2, y + 1, z, Material.FURNACE, kind);
         inPut(t, x + 2, y + 1, z + 2, Material.CRAFTING_TABLE, kind);
         inStore(t, x + 2, y + 1, z - 2, Material.BARREL);
         inStore(t, x - 2, y + 1, z - 2, Material.CHEST);
         inPut(t, x - 2, y + 1, z + 2, Material.BOOKSHELF, kind);
         inRug(t, x, y + 1, z, rug, kind);
         inRug(t, x, y + 1, z + 1, rug, kind);
         inHang(t, x - 1, y + 4, z, kind);
         inHang(t, x + 1, y + 4, z + 1, kind);
      }
   }

   private static void hwFurnishHouse(
      List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material woolPrimary, StructureKind kind
   ) {
      Material accent = woolPrimary == Material.WHITE_WOOL ? Material.BLUE_BED : Material.RED_BED;
      Material rug = woolCarpetFor(woolPrimary);
      inPut(t, x - 1, y + 1, z - 2, Material.SMOKER, kind);
      inPut(t, x, y + 1, z - 2, Material.FURNACE, kind);
      inPut(t, x + 1, y + 1, z - 2, Material.CRAFTING_TABLE, kind);
      inStore(t, x + 3, y + 1, z - 2, Material.BARREL);
      inStore(t, x + 3, y + 1, z, Material.CHEST);
      inTable(t, x + 1, y + 1, z, p, kind);
      inTable(t, x + 2, y + 1, z, p, kind);
      inChair(t, x + 1, y + 1, z + 1, "north", p, kind);
      inChair(t, x + 2, y + 1, z + 1, "north", p, kind);
      inChair(t, x + 1, y + 1, z - 1, "south", p, kind);
      inChair(t, x + 2, y + 1, z - 1, "south", p, kind);
      inPut(t, x - 2, y + 1, z - 1, Material.BOOKSHELF, kind);
      inPut(t, x - 2, y + 1, z, Material.BOOKSHELF, kind);
      inStore(t, x - 1, y + 1, z + 2, Material.CHEST);
      inRug(t, x, y + 1, z, rug, kind);
      inRug(t, x, y + 1, z - 1, rug, kind);
      inHang(t, x, y + 4, z, kind);
      inHang(t, x - 1, y + 4, z + 1, kind);
      addBed(t, x - 1, y + 5, z - 1, Material.WHITE_BED, BlockFace.NORTH, kind);
      addBed(t, x + 1, y + 5, z - 1, accent, BlockFace.NORTH, kind);
      addBed(t, x - 1, y + 5, z + 1, Material.YELLOW_BED, BlockFace.SOUTH, kind);
      addBed(t, x + 1, y + 5, z + 1, Material.LIME_BED, BlockFace.SOUTH, kind);
      inStore(t, x + 3, y + 5, z - 2, Material.CHEST);
      inStore(t, x + 3, y + 5, z + 2, Material.BARREL);
      inPut(t, x + 3, y + 5, z, Material.BOOKSHELF, kind);
      inPut(t, x - 2, y + 5, z + 1, Material.LECTERN, kind);
      inRug(t, x, y + 5, z, rug, kind);
      inRug(t, x, y + 5, z - 1, rug, kind);
      inRug(t, x, y + 5, z + 1, rug, kind);
      inHang(t, x, y + 8, z - 1, kind);
      inHang(t, x, y + 8, z + 1, kind);
   }

   private static void hwFurnishLonghouse(
      List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material woolPrimary, StructureKind kind
   ) {
      Material accent = woolPrimary == Material.WHITE_WOOL ? Material.CYAN_BED : Material.BLUE_BED;
      Material rug = woolCarpetFor(woolPrimary);
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            setTask(t, x + dx, y, z + dz, dx == 0 && dz == 0 ? p.polishedStone : p.stoneBrick, kind);
         }
      }
      inPut(t, x, y + 1, z, Material.CAMPFIRE, kind);
      addBed(t, x - 5, y + 1, z - 1, Material.WHITE_BED, BlockFace.NORTH, kind);
      addBed(t, x - 4, y + 1, z - 1, accent, BlockFace.NORTH, kind);
      addBed(t, x - 3, y + 1, z - 1, Material.YELLOW_BED, BlockFace.NORTH, kind);
      addBed(t, x + 3, y + 1, z - 1, Material.LIME_BED, BlockFace.NORTH, kind);
      addBed(t, x + 4, y + 1, z - 1, Material.WHITE_BED, BlockFace.NORTH, kind);
      addBed(t, x + 5, y + 1, z - 1, Material.LIGHT_GRAY_BED, BlockFace.NORTH, kind);
      inStore(t, x - 1, y + 1, z - 2, Material.CHEST);
      inPut(t, x, y + 1, z - 2, Material.CRAFTING_TABLE, kind);
      inStore(t, x + 1, y + 1, z - 2, Material.BARREL);
      for (int dx : new int[]{-4, -3, -2, 2, 3, 4}) {
         inTable(t, x + dx, y + 1, z + 1, p, kind);
         inChair(t, x + dx, y + 1, z + 2, "north", p, kind);
         inChair(t, x + dx, y + 1, z, "south", p, kind);
      }
      inPut(t, x - 5, y + 1, z + 2, Material.BOOKSHELF, kind);
      inPut(t, x + 5, y + 1, z + 2, Material.BOOKSHELF, kind);
      inPut(t, x - 4, y + 3, z + 1, Material.LANTERN, kind);
      inPut(t, x + 4, y + 3, z + 1, Material.LANTERN, kind);
      inRug(t, x - 1, y + 1, z + 1, rug, kind);
      inRug(t, x + 1, y + 1, z + 1, rug, kind);
      inHang(t, x - 3, y + 4, z + 1, kind);
      inHang(t, x + 3, y + 4, z + 1, kind);
      inHang(t, x - 2, y + 4, z - 1, kind);
      inHang(t, x + 2, y + 4, z - 1, kind);
   }

   private static void hwFurnishTownhouse(
      List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material woolPrimary, StructureKind kind
   ) {
      Material accent = woolPrimary == Material.WHITE_WOOL ? Material.BLUE_BED : Material.RED_BED;
      Material rug = woolCarpetFor(woolPrimary);
      inStore(t, x - 1, y + 1, z - 3, Material.CHEST);
      inPut(t, x, y + 1, z - 3, Material.CRAFTING_TABLE, kind);
      inPut(t, x + 1, y + 1, z - 3, Material.LOOM, kind);
      inStore(t, x - 2, y + 1, z - 1, Material.BARREL);
      inTable(t, x + 1, y + 1, z + 1, p, kind);
      inTable(t, x + 2, y + 1, z + 1, p, kind);
      inStore(t, x + 1, y + 1, z, Material.CHEST);
      inRug(t, x, y + 1, z + 1, rug, kind);
      inRug(t, x, y + 1, z, rug, kind);
      inHang(t, x, y + 4, z, kind);
      inHang(t, x + 1, y + 4, z - 1, kind);
      addBed(t, x - 1, y + 5, z - 2, Material.WHITE_BED, BlockFace.NORTH, kind);
      addBed(t, x, y + 5, z - 2, accent, BlockFace.NORTH, kind);
      addBed(t, x + 1, y + 5, z - 2, Material.YELLOW_BED, BlockFace.NORTH, kind);
      inStore(t, x - 1, y + 5, z + 3, Material.CHEST);
      inPut(t, x + 1, y + 5, z + 3, Material.LECTERN, kind);
      inPut(t, x + 2, y + 5, z + 1, Material.BOOKSHELF, kind);
      inRug(t, x, y + 5, z - 1, rug, kind);
      inRug(t, x, y + 5, z, rug, kind);
      inRug(t, x, y + 5, z + 1, rug, kind);
      inHang(t, x, y + 8, z, kind);
      inHang(t, x, y + 8, z + 2, kind);
   }

   private static void hwFurnishManor(
      List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material woolPrimary, StructureKind kind
   ) {
      Material accent = woolPrimary == Material.WHITE_WOOL ? Material.PURPLE_BED : Material.RED_BED;
      Material rug = woolCarpetFor(woolPrimary);
      for (int dz = -1; dz <= 3; dz++) {
         inRug(t, x, y + 1, z + dz, rug, kind);
      }
      inTable(t, x + 1, y + 1, z - 1, p, kind);
      inTable(t, x + 2, y + 1, z - 1, p, kind);
      inTable(t, x + 3, y + 1, z - 1, p, kind);
      for (int dx = 1; dx <= 3; dx++) {
         inChair(t, x + dx, y + 1, z, "north", p, kind);
         inChair(t, x + dx, y + 1, z - 2, "south", p, kind);
      }
      inChair(t, x + 4, y + 1, z - 1, "west", p, kind);
      inStore(t, x + 1, y + 1, z - 4, Material.BARREL);
      inPut(t, x - 3, y + 1, z - 4, Material.BOOKSHELF, kind);
      inPut(t, x - 1, y + 1, z - 4, Material.BOOKSHELF, kind);
      inPut(t, x - 3, y + 1, z - 3, Material.LECTERN, kind);
      inChair(t, x - 1, y + 1, z - 3, "south", p, kind);
      inStore(t, x - 1, y + 1, z + 3, Material.CHEST);
      inPut(t, x - 1, y + 2, z + 3, Material.FLOWER_POT, kind);
      inHang(t, x, y + 4, z + 2, kind);
      inHang(t, x + 2, y + 4, z - 1, kind);
      inHang(t, x - 2, y + 4, z - 1, kind);
      addBed(t, x - 3, y + 5, z - 3, Material.WHITE_BED, BlockFace.NORTH, kind);
      addBed(t, x - 1, y + 5, z - 3, accent, BlockFace.NORTH, kind);
      addBed(t, x + 1, y + 5, z - 3, Material.YELLOW_BED, BlockFace.NORTH, kind);
      addBed(t, x + 3, y + 5, z - 3, Material.LIME_BED, BlockFace.NORTH, kind);
      inStore(t, x + 4, y + 5, z + 1, Material.CHEST);
      inStore(t, x + 4, y + 5, z - 1, Material.BARREL);
      inPut(t, x + 4, y + 5, z + 2, Material.BOOKSHELF, kind);
      inPut(t, x - 3, y + 5, z + 4, Material.BOOKSHELF, kind);
      inPut(t, x - 1, y + 5, z + 4, Material.LECTERN, kind);
      for (int dz = -2; dz <= 2; dz++) {
         inRug(t, x, y + 5, z + dz, rug, kind);
      }
      inHang(t, x, y + 8, z - 1, kind);
      inHang(t, x, y + 8, z + 1, kind);
      inHang(t, x - 2, y + 8, z, kind);
      inHang(t, x + 2, y + 8, z, kind);
   }

   private static void hwFurnishFisherHut(
      List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material woolPrimary, StructureKind kind
   ) {
      Material accent = woolPrimary == Material.WHITE_WOOL ? Material.LIGHT_BLUE_BED : Material.RED_BED;
      addBed(t, x - 1, y + 1, z - 1, Material.WHITE_BED, BlockFace.NORTH, kind);
      addBed(t, x + 1, y + 1, z - 1, accent, BlockFace.NORTH, kind);
      inStore(t, x - 2, y + 1, z - 2, Material.BARREL);
      inStore(t, x + 2, y + 1, z - 2, Material.CHEST);
      inPut(t, x + 2, y + 1, z - 1, Material.SMOKER, kind);
      inPut(t, x - 2, y + 2, z - 2, Material.FLOWER_POT, kind);
      inHang(t, x, y + 4, z - 1, kind);
   }

   private static void hwFurnishTavernInn(
      List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material woolPrimary, StructureKind kind
   ) {
      Material accent = woolPrimary == Material.WHITE_WOOL ? Material.BLUE_BED : Material.RED_BED;
      Material rug = woolCarpetFor(woolPrimary);
      for (int dx = 1; dx <= 3; dx++) {
         inTable(t, x + dx, y + 1, z - 2, p, kind);
         inChair(t, x + dx, y + 1, z - 1, "north", p, kind);
      }
      inStore(t, x + 1, y + 1, z - 3, Material.BARREL);
      inPut(t, x + 3, y + 1, z - 3, Material.BREWING_STAND, kind);
      inPut(t, x + 4, y + 1, z - 3, Material.FURNACE, kind);
      for (int dx : new int[]{-2, -1}) {
         inTable(t, x + dx, y + 1, z + 1, p, kind);
         inChair(t, x + dx, y + 1, z + 2, "north", p, kind);
         inChair(t, x + dx, y + 1, z, "south", p, kind);
      }
      for (int dx : new int[]{2, 3}) {
         inTable(t, x + dx, y + 1, z + 1, p, kind);
         inChair(t, x + dx, y + 1, z + 2, "north", p, kind);
         inChair(t, x + dx, y + 1, z, "south", p, kind);
      }
      inStore(t, x - 3, y + 1, z - 3, Material.CHEST);
      inStore(t, x - 3, y + 1, z - 2, Material.BARREL);
      for (int dz = -1; dz <= 1; dz++) {
         inRug(t, x, y + 1, z + dz, rug, kind);
      }
      inHang(t, x, y + 4, z, kind);
      inHang(t, x - 2, y + 4, z + 1, kind);
      inHang(t, x + 2, y + 4, z + 1, kind);
      inHang(t, x + 1, y + 4, z - 2, kind);
      addBed(t, x - 3, y + 5, z - 2, Material.WHITE_BED, BlockFace.NORTH, kind);
      addBed(t, x - 1, y + 5, z - 2, accent, BlockFace.NORTH, kind);
      addBed(t, x + 1, y + 5, z - 2, Material.YELLOW_BED, BlockFace.NORTH, kind);
      addBed(t, x + 3, y + 5, z - 2, Material.LIME_BED, BlockFace.NORTH, kind);
      inStore(t, x + 4, y + 5, z - 1, Material.CHEST);
      inStore(t, x + 4, y + 5, z + 1, Material.BARREL);
      inPut(t, x - 3, y + 5, z + 1, Material.LECTERN, kind);
      inPut(t, x - 3, y + 5, z + 2, Material.BOOKSHELF, kind);
      inRug(t, x, y + 5, z - 1, rug, kind);
      inRug(t, x, y + 5, z, rug, kind);
      inHang(t, x, y + 8, z, kind);
      inHang(t, x - 2, y + 8, z, kind);
      inHang(t, x + 2, y + 8, z, kind);
   }

   private static void civicLantern(List<BlockTask> t, int x, int ceilingY, int z, int chain, StructureKind kind) {
      for (int i = 1; i <= chain; i++) {
         t.add(new BlockTask(x, ceilingY - i, z, Material.IRON_CHAIN, kind));
      }

      t.add(new BlockTask(x, ceilingY - chain - 1, z, Material.LANTERN, "hanging=true", kind));
   }

   private static void buildPalaceKeep(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind k = StructureKind.HALL;
      padFloor(world, t, x, y, z, 6, 6, p.polishedStone, p.stone, k);

      for (int dx = -6; dx <= 6; dx++) {
         for (int dz = -6; dz <= 6; dz++) {
            if (Math.abs(dx) == 6 || Math.abs(dz) == 6) {
               setTask(t, x + dx, y, z + dz, p.stoneBrick, k);
            }
         }
      }

      for (int dy = 1; dy <= 8; dy++) {
         for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
               boolean edge = Math.abs(dx) == 5 || Math.abs(dz) == 5;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 5 && Math.abs(dz) == 5;
               if (dz == 5 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean window = dy >= 3 && dy <= 6
                  && (Math.abs(dx) == 5 && Math.abs(dz) == 2 || dz == -5 && Math.abs(dx) == 2 || dz == 5 && Math.abs(dx) == 3);
               Material mat;
               if (corner || dy == 8 || dz == 5 && dx == 0 && dy == 3) {
                  mat = p.polishedStone;
               } else if (window) {
                  mat = Material.GLASS;
               } else {
                  mat = p.stoneBrick;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, k));
            }
         }
      }
      addDoor(t, x, y + 1, z + 5, p.door, BlockFace.SOUTH, k);

      for (int dx = -6; dx <= 6; dx++) {
         for (int dz = -6; dz <= 6; dz++) {
            boolean rim = Math.abs(dx) == 6 || Math.abs(dz) == 6;
            setTask(t, x + dx, y + 9, z + dz, rim ? p.stoneBrick : p.polishedStone, k);
         }
      }
      addBattlementRing(t, x, y + 10, z, 5, p.stoneBrick, p.polishedStone, k);

      for (int tx : new int[]{-5, 5}) {
         for (int tz : new int[]{-5, 5}) {
            for (int dy = 1; dy <= 14; dy++) {
               for (int ox = -1; ox <= 1; ox++) {
                  for (int oz = -1; oz <= 1; oz++) {
                     boolean edge = Math.abs(ox) == 1 || Math.abs(oz) == 1;
                     if (!edge) {
                        continue;
                     }
                     boolean corner = Math.abs(ox) == 1 && Math.abs(oz) == 1;
                     boolean slit = Math.abs(ox) + Math.abs(oz) == 1 && (dy == 6 || dy == 11 || dy == 13);
                     Material mat = corner ? p.polishedStone : slit ? Material.IRON_BARS : p.stoneBrick;
                     t.add(new BlockTask(x + tx + ox, y + dy, z + tz + oz, mat, k));
                  }
               }
            }
            for (int ox = -1; ox <= 1; ox++) {
               for (int oz = -1; oz <= 1; oz++) {
                  setTask(t, x + tx + ox, y + 14, z + tz + oz, p.polishedStone, k);
               }
            }
            addSteppedSpire(t, x + tx, y + 15, z + tz, 1, p.darkSlab, p.polishedStone, k);
            t.add(new BlockTask(x + tx, y + 17, z + tz, bannerMat, k));
         }
      }

      for (int dy = 10; dy <= 19; dy++) {
         for (int ox = -2; ox <= 2; ox++) {
            for (int oz = -2; oz <= 2; oz++) {
               boolean edge = Math.abs(ox) == 2 || Math.abs(oz) == 2;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(ox) == 2 && Math.abs(oz) == 2;
               boolean face = ox == 0 && Math.abs(oz) == 2 || oz == 0 && Math.abs(ox) == 2;
               Material mat;
               if (corner || dy == 19) {
                  mat = p.polishedStone;
               } else if (face && dy >= 12 && dy <= 15) {
                  mat = Material.GLASS;
               } else if (face && dy >= 17 && dy <= 18) {
                  mat = Material.IRON_BARS;
               } else {
                  mat = p.stoneBrick;
               }
               t.add(new BlockTask(x + ox, y + dy, z + oz, mat, k));
            }
         }
      }
      for (int ox = -2; ox <= 2; ox++) {
         for (int oz = -2; oz <= 2; oz++) {
            setTask(t, x + ox, y + 19, z + oz, p.polishedStone, k);
         }
      }
      addBattlementRing(t, x, y + 20, z, 2, p.stoneBrick, p.polishedStone, k);
      addSteppedSpire(t, x, y + 21, z, 1, p.darkSlab, Material.GOLD_BLOCK, k);
      t.add(new BlockTask(x, y + 23, z, bannerMat, k));

      for (int side : new int[]{-3, 3}) {
         for (int dy = 1; dy <= 5; dy++) {
            t.add(new BlockTask(x + side, y + dy, z + 6, p.polishedStone, k));
         }
      }
      for (int dx = -3; dx <= 3; dx++) {
         t.add(new BlockTask(x + dx, y + 6, z + 6, p.polishedStone, k));
      }
      addPediment(t, x, y + 7, z + 6, 3, p.stoneBrick, p.polishedStone, k);
      setTask(t, x, y + 10, z + 6, Material.GOLD_BLOCK, k);
      t.add(new BlockTask(x, y + 11, z + 6, bannerMat, k));
      // ---- INTERIOR (owner: interior agent) ----
      Material carpet = woolCarpetFor(woolPrimary);

      // Dais: raised polished platform at the north end with stone steps up to it.
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -4; dz <= -3; dz++) {
            setTask(t, x + dx, y + 1, z + dz, dz == -4 ? p.stoneBrick : p.polishedStone, k);
         }

         t.add(new BlockTask(x + dx, y + 1, z - 2, p.stoneStair, "facing=north,half=bottom", k));
      }

      // Throne on the dais (back to the north wall, facing down the hall to the door), gold pedestals.
      t.add(new BlockTask(x, y + 2, z - 4, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x + 0, y + 2, z - 3, carpet, k));
      for (int side : new int[]{-1, 1}) {
         t.add(new BlockTask(x + side, y + 2, z - 4, Material.GOLD_BLOCK, k));
         t.add(new BlockTask(x + side, y + 3, z - 4, Material.LANTERN, k));
      }

      // Banner standards flanking the dais.
      for (int side : new int[]{-2, 2}) {
         t.add(new BlockTask(x + side, y + 1, z - 1, bannerMat, k));
      }

      // Carpet runner from the door to the dais.
      for (int dz = -1; dz <= 4; dz++) {
         t.add(new BlockTask(x, y + 1, z + dz, carpet, k));
      }

      // Royal bedchamber: plank screen wall with an opening at x=-2, bed, chest, barrel.
      // The shell's corner turrets make (±4,±4) a solid corner pillar inside the hall — keep clear.
      for (int dx = -4; dx <= -3; dx++) {
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + dx, y + dy, z - 2, p.plank, k));
         }
      }

      addBed(t, x - 3, y + 1, z - 3, Material.PURPLE_BED, BlockFace.NORTH, k);
      t.add(new BlockTask(x - 2, y + 1, z - 4, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 4, y + 1, z - 3, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      civicLantern(t, x - 3, y + 9, z - 3, 3, k);

      // Royal study: plank screen wall with an opening at x=2, bookshelves, lectern, chest.
      for (int dx = 3; dx <= 4; dx++) {
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + dx, y + dy, z - 2, p.plank, k));
         }
      }

      t.add(new BlockTask(x + 2, y + 1, z - 4, Material.LECTERN, k));
      t.add(new BlockTask(x + 3, y + 1, z - 4, Material.BOOKSHELF, k));
      t.add(new BlockTask(x + 3, y + 2, z - 4, Material.BOOKSHELF, k));
      t.add(new BlockTask(x + 4, y + 1, z - 3, Material.BOOKSHELF, k));
      t.add(new BlockTask(x + 4, y + 2, z - 3, Material.BOOKSHELF, k));
      t.add(new BlockTask(x + 3, y + 1, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      civicLantern(t, x + 3, y + 9, z - 3, 2, k);

      // Guard armory on the west side, storage on the east, shelves flanking the screens.
      t.add(new BlockTask(x - 4, y + 1, z - 1, Material.BOOKSHELF, k));
      t.add(new BlockTask(x - 4, y + 2, z - 1, Material.BOOKSHELF, k));
      t.add(new BlockTask(x + 4, y + 1, z - 1, Material.BOOKSHELF, k));
      t.add(new BlockTask(x + 4, y + 2, z - 1, Material.BOOKSHELF, k));
      t.add(new BlockTask(x - 4, y + 1, z + 0, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 4, y + 1, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 4, y + 1, z + 2, Material.ANVIL, k));
      t.add(new BlockTask(x + 4, y + 1, z + 0, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 4, y + 1, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));

      // Chandelier row down the hall.
      civicLantern(t, x + 0, y + 9, z + 2, 2, k);
      civicLantern(t, x - 2, y + 9, z + 0, 2, k);
      civicLantern(t, x + 2, y + 9, z + 0, 2, k);
      civicLantern(t, x + 0, y + 9, z - 3, 2, k);

      // Notices on the inner front wall.
      t.add(new BlockTask(x - 3, y + 2, z + 4, p.wallSign, "facing=north", k, null, SignRole.NOTICE_POLITICS));
      t.add(new BlockTask(x + 3, y + 2, z + 4, p.wallSign, "facing=north", k, null, SignRole.NOTICE_DECREES));
   }

   private static void buildJailHouse(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind k = StructureKind.HALL;
      padFloor(world, t, x, y, z, 7, 7, Material.DEEPSLATE_TILES, p.stone, k);

      for (int dx = -7; dx <= 7; dx++) {
         for (int dz = -7; dz <= 7; dz++) {
            boolean rim = Math.abs(dx) == 7 || Math.abs(dz) == 7;
            if (rim) {
               setTask(t, x + dx, y, z + dz, Material.POLISHED_DEEPSLATE, k);
               continue;
            }
            boolean checker = Math.abs(dx) <= 5 && dz >= 3 && dz <= 5 && Math.floorMod(dx + dz, 2) == 0;
            if (checker) {
               setTask(t, x + dx, y, z + dz, p.polishedStone, k);
            }
            boolean gallery = Math.abs(dx) <= 1 && dz >= -5 && dz <= 1;
            if (gallery) {
               setTask(t, x + dx, y, z + dz, dx == 0 ? Material.POLISHED_DEEPSLATE : Material.DEEPSLATE_TILES, k);
            }
            boolean threshold = dz == -2 && Math.abs(dx) <= 5 || dz == 2 && Math.abs(dx) <= 5 || Math.abs(dx) == 2 && dz >= -5 && dz <= 1;
            if (threshold) {
               setTask(t, x + dx, y, z + dz, Material.POLISHED_DEEPSLATE, k);
            }
            boolean cellFloor = Math.abs(dx) >= 3 && Math.abs(dx) <= 5 && (dz >= -5 && dz <= -3 || dz >= -1 && dz <= 1);
            if (cellFloor) {
               setTask(t, x + dx, y, z + dz, Material.DEEPSLATE_TILES, k);
            }
            boolean drain = Math.abs(dx) == 4 && (dz == -4 || dz == 0);
            if (drain) {
               setTask(t, x + dx, y, z + dz, Material.COBBLED_DEEPSLATE, k);
            }
         }
      }

      for (int dy = 1; dy <= 5; dy++) {
         for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
               boolean edge = Math.abs(dx) == 6 || Math.abs(dz) == 6;
               if (!edge) {
                  continue;
               }
               if (dz == 6 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 6 && Math.abs(dz) == 6;
               boolean lintel = dz == 6 && dx == 0 && dy == 3;
               boolean jamb = dz == 6 && Math.abs(dx) == 1 && dy <= 3;
               boolean sideSlit = Math.abs(dx) == 6 && (dz == -4 || dz == 0) && (dy == 3 || dy == 4);
               boolean backWindow = dz == -6 && Math.abs(dx) <= 1 && (dy == 3 || dy == 4);
               boolean transom = dz == 6 && Math.abs(dx) <= 1 && dy == 4;
               boolean frontLight = dz == 6 && (dx == -4 || dx == 4) && dy == 3;
               Material mat;
               if (corner || lintel || jamb) {
                  mat = Material.POLISHED_DEEPSLATE;
               } else if (sideSlit || backWindow || transom || frontLight) {
                  mat = Material.IRON_BARS;
               } else if (dy == 5) {
                  mat = Material.POLISHED_DEEPSLATE;
               } else if (dy == 1) {
                  mat = Material.DEEPSLATE_TILES;
               } else {
                  mat = Material.DEEPSLATE_BRICKS;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, k));
            }
         }
      }
      addDoor(t, x, y + 1, z + 6, p.door, BlockFace.SOUTH, k);

      for (int dx = -6; dx <= 6; dx++) {
         for (int dz = -6; dz <= 6; dz++) {
            t.add(new BlockTask(x + dx, y + 6, z + dz, Material.DEEPSLATE_BRICKS, k));
            if (Math.abs(dx) == 6 || Math.abs(dz) == 6) {
               t.add(new BlockTask(x + dx, y + 7, z + dz, Material.POLISHED_DEEPSLATE, k));
            }
         }
      }
      addBattlementRing(t, x, y + 8, z, 6, Material.DEEPSLATE_BRICKS, Material.POLISHED_DEEPSLATE, k);

      // Cross-wall between booking room and cell gallery (dz = +2), arched passage on the centre line.
      for (int dx = -5; dx <= 5; dx++) {
         for (int dy = 1; dy <= 5; dy++) {
            if (dx == 0) {
               if (dy == 5) {
                  t.add(new BlockTask(x, y + dy, z + 2, Material.DEEPSLATE_BRICKS, k));
               }
            } else if (Math.abs(dx) == 1) {
               Material mat = dy == 1 ? Material.POLISHED_DEEPSLATE : dy == 5 ? Material.DEEPSLATE_BRICKS : Material.IRON_BARS;
               t.add(new BlockTask(x + dx, y + dy, z + 2, mat, k));
            } else {
               t.add(new BlockTask(x + dx, y + dy, z + 2, Material.DEEPSLATE_BRICKS, k));
            }
         }
      }

      // Cell fronts: connected iron-bar walls on dx = ±2 with the iron door in the middle row of each cell.
      int[] frontZ = new int[]{-5, -4, -3, -1, 0, 1};
      for (int side = -1; side <= 1; side += 2) {
         for (int fz : frontZ) {
            boolean middle = fz == -4 || fz == 0;
            for (int dy = 1; dy <= 5; dy++) {
               Material mat;
               String data = null;
               if (middle && dy <= 2) {
                  mat = Material.IRON_DOOR;
                  data = "facing=" + (side < 0 ? "east" : "west") + ",half=" + (dy == 1 ? "lower" : "upper") + ",open=false";
               } else if (dy == 5) {
                  mat = Material.DEEPSLATE_BRICKS;
               } else {
                  mat = Material.IRON_BARS;
               }
               t.add(new BlockTask(x + side * 2, y + dy, z + fz, mat, data, k));
            }
         }
         for (int ax = 2; ax <= 5; ax++) {
            for (int dy = 1; dy <= 5; dy++) {
               t.add(new BlockTask(x + side * ax, y + dy, z - 2, Material.DEEPSLATE_BRICKS, k));
            }
         }
      }

      // Four cells: bed, water cauldron, straw pallet, slab bench, floor drain, ceiling lantern.
      int[] cellMidZ = new int[]{-4, 0};
      for (int side = -1; side <= 1; side += 2) {
         for (int fz : cellMidZ) {
            addBed(t, x + side * 5, y + 1, z + fz, Material.GRAY_BED, BlockFace.NORTH, k);
            t.add(new BlockTask(x + side * 5, y + 1, z + fz + 1, Material.WATER_CAULDRON, "level=3", k));
            t.add(new BlockTask(x + side * 4, y + 1, z + fz - 1, Material.HAY_BLOCK, k));
            t.add(new BlockTask(x + side * 3, y + 1, z + fz + 1, p.darkSlab, k));
            setTask(t, x + side * 4, y, z + fz, Material.COBBLED_DEEPSLATE, k);
            civicLantern(t, x + side * 4, y + 6, z + fz, 1, k);
         }
      }

      // Gallery lanterns and the house-rules sign under the back window.
      civicLantern(t, x, y + 6, z - 1, 1, k);
      civicLantern(t, x, y + 6, z - 4, 1, k);
      t.add(new BlockTask(x, y + 2, z - 6, p.wallSign, "facing=south", k, null, SignRole.NOTICE_DECREES));

      // Notices flanking the street door.
      t.add(new BlockTask(x - 2, y + 2, z + 7, p.wallSign, "facing=south", k, null, SignRole.NOTICE_POLITICS));
      t.add(new BlockTask(x + 2, y + 2, z + 7, p.wallSign, "facing=south", k, null, SignRole.NOTICE_WANTED));

      // Booking room: duty desk and ledger along the west wall.
      t.add(new BlockTask(x - 5, y + 1, z + 3, p.strippedLog, k));
      t.add(new BlockTask(x - 5, y + 1, z + 4, p.strippedLog, k));
      t.add(new BlockTask(x - 4, y + 1, z + 4, p.strippedLog, k));
      t.add(new BlockTask(x - 4, y + 2, z + 4, Material.LECTERN, k));
      t.add(new BlockTask(x - 4, y + 1, z + 3, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x - 5, y + 1, z + 5, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 4, y + 1, z + 5, Material.BOOKSHELF, k));
      t.add(new BlockTask(x - 4, y + 2, z + 5, Material.BOOKSHELF, k));

      // Waiting bench, gear stores and wash water along the east wall.
      t.add(new BlockTask(x + 4, y + 1, z + 4, p.slab, k));
      t.add(new BlockTask(x + 4, y + 1, z + 5, p.slab, k));
      t.add(new BlockTask(x + 5, y + 1, z + 5, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x + 5, y + 1, z + 4, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x + 5, y + 1, z + 3, Material.WATER_CAULDRON, "level=3", k));

      // Inside notices on the front wall.
      t.add(new BlockTask(x - 3, y + 2, z + 5, p.wallSign, "facing=north", k, null, SignRole.NOTICE_WANTED));
      t.add(new BlockTask(x + 3, y + 2, z + 5, p.wallSign, "facing=north", k, null, SignRole.NOTICE_DECREES));

      // Booking-room ceiling lanterns.
      civicLantern(t, x - 3, y + 6, z + 4, 1, k);
      civicLantern(t, x + 3, y + 6, z + 4, 1, k);
   }

   private static void buildLeaderHouse(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind k = StructureKind.HALL;
      padFloor(world, t, x, y, z, 5, 4, p.plank, p.stone, k);

      for (int dx = -5; dx <= 5; dx++) {
         for (int dz = -4; dz <= 4; dz++) {
            if (Math.abs(dx) == 5 || Math.abs(dz) == 4) {
               setTask(t, x + dx, y, z + dz, p.stoneBrick, k);
            }
         }
      }
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = 3; dz <= 4; dz++) {
            setTask(t, x + dx, y, z + dz, p.stone, k);
         }
      }

      for (int dy = 1; dy <= 5; dy++) {
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
               boolean edge = Math.abs(dx) == 3 || Math.abs(dz) == 3;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
               if (dz == 3 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean win = dy == 3
                  && (Math.abs(dx) == 3 && (dz == -1 || dz == 1) || dz == -3 && Math.abs(dx) == 1 || dz == 3 && Math.abs(dx) == 2);
               Material mat;
               if (corner) {
                  mat = p.strippedLog;
               } else if (dy == 5 || dz == 3 && dx == 0 && dy == 3) {
                  mat = p.log;
               } else if (win) {
                  mat = Material.GLASS;
               } else if (dy == 1) {
                  mat = p.stoneBrick;
               } else {
                  mat = p.plank;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, k));
            }
         }
      }
      addDoor(t, x, y + 1, z + 3, p.door, BlockFace.SOUTH, k);

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            setTask(t, x + dx, y + 6, z + dz, p.plank, k);
         }
      }
      fillGableZ(t, x, y + 6, z, 3, 3, p.plank, k);
      fillGableZ(t, x, y + 6, z, 3, -3, p.plank, k);
      addGableRoofZ(t, x, y + 6, z, 3, -4, 4, p.woodStair, p.darkSlab, p.log, k);
      setTask(t, x, y + 8, z + 3, Material.GLASS, k);

      for (int dy = 1; dy <= 11; dy++) {
         setTask(t, x + 4, y + dy, z - 2, p.stoneBrick, k);
      }
      setTask(t, x + 4, y + 12, z - 2, p.polishedStone, k);

      for (int px : new int[]{-3, 3}) {
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + px, y + dy, z + 4, p.strippedLog, k));
         }
      }
      for (int dx = -3; dx <= 3; dx++) {
         t.add(new BlockTask(x + dx, y + 4, z + 4, p.log, k));
         t.add(new BlockTask(x + dx, y + 5, z + 4, p.darkSlab, k));
      }
      for (int side : new int[]{-4, 4}) {
         setTask(t, x + side, y, z + 4, Material.GRASS_BLOCK, k);
         t.add(new BlockTask(x + side, y + 1, z + 4, side < 0 ? Material.POPPY : Material.DANDELION, k));
      }
      // ---- INTERIOR (owner: interior agent) ----
      Material carpet = woolCarpetFor(woolPrimary);

      // Double bed against the back wall.
      addBed(t, x - 2, y + 1, z - 1, Material.RED_BED, BlockFace.NORTH, k);
      addBed(t, x - 1, y + 1, z - 1, Material.WHITE_BED, BlockFace.NORTH, k);

      // Hearth under the chimney line, then chest / crafting / barrel down the east wall.
      t.add(new BlockTask(x + 2, y + 1, z - 2, Material.FURNACE, "facing=west", k));
      t.add(new BlockTask(x + 2, y + 1, z - 1, Material.SMOKER, "facing=west", k));
      t.add(new BlockTask(x + 2, y + 1, z + 0, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 2, y + 1, z + 1, Material.CRAFTING_TABLE, k));
      t.add(new BlockTask(x + 2, y + 1, z + 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));

      // Shelf and lectern on the west wall; small table with a seat facing it.
      t.add(new BlockTask(x - 2, y + 1, z + 0, Material.BOOKSHELF, k));
      t.add(new BlockTask(x - 2, y + 2, z + 0, Material.BOOKSHELF, k));
      t.add(new BlockTask(x - 2, y + 1, z + 1, Material.LECTERN, k));
      t.add(new BlockTask(x - 1, y + 1, z + 1, p.darkSlab, k));
      t.add(new BlockTask(x - 1, y + 1, z + 0, p.woodStair, "facing=north,half=bottom", k));

      // Carpet runner from the door.
      for (int dz = 0; dz <= 2; dz++) {
         t.add(new BlockTask(x, y + 1, z + dz, carpet, k));
      }

      // Notices flanking the door on the outside jambs.
      t.add(new BlockTask(x - 2, y + 2, z + 4, p.wallSign, "facing=south", k, null, SignRole.NOTICE_DECREES));
      t.add(new BlockTask(x + 2, y + 2, z + 4, p.wallSign, "facing=south", k, null, SignRole.NOTICE_POLITICS));

      civicLantern(t, x + 0, y + 6, z + 0, 1, k);
      civicLantern(t, x - 1, y + 6, z - 1, 1, k);
   }

   private static void buildLeaderVilla(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind k = StructureKind.HALL;
      padFloor(world, t, x, y, z, 5, 5, p.polishedStone, p.stone, k);

      for (int dx = -5; dx <= 5; dx++) {
         for (int dz = -5; dz <= 5; dz++) {
            if (Math.abs(dx) == 5 || Math.abs(dz) == 5) {
               setTask(t, x + dx, y, z + dz, p.stoneBrick, k);
            } else if (Math.abs(dx) <= 1 && dz >= 3) {
               setTask(t, x + dx, y, z + dz, p.stone, k);
            }
         }
      }

      for (int dy = 1; dy <= 8; dy++) {
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -4; dz <= 2; dz++) {
               boolean edge = Math.abs(dx) == 3 || dz == -4 || dz == 2;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 3 && (dz == -4 || dz == 2);
               if (dz == 2 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean win = (dy == 2 || dy == 3 || dy == 6 || dy == 7)
                  && (Math.abs(dx) == 3 && (dz == -2 || dz == 0) || dz == -4 && Math.abs(dx) == 1 || dz == 2 && Math.abs(dx) == 2);
               Material mat;
               if (corner) {
                  mat = p.strippedLog;
               } else if (dy == 4 || dy == 8 || dz == 2 && dx == 0 && dy == 3) {
                  mat = p.polishedStone;
               } else if (win) {
                  mat = Material.GLASS;
               } else if (dy == 1) {
                  mat = p.stoneBrick;
               } else {
                  mat = p.plank;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, k));
            }
         }
      }
      addDoor(t, x, y + 1, z + 2, p.door, BlockFace.SOUTH, k);

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -3; dz <= 1; dz++) {
            if (dx == 2 && dz >= -2) {
               continue;
            }
            setTask(t, x + dx, y + 4, z + dz, p.plank, k);
         }
      }
      t.add(new BlockTask(x + 2, y + 1, z + 1, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x + 2, y + 2, z, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x + 2, y + 3, z - 1, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x + 2, y + 4, z - 2, p.woodStair, "facing=north,half=bottom", k));

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -4; dz <= 2; dz++) {
            setTask(t, x + dx, y + 9, z + dz, p.polishedStone, k);
         }
      }
      buildHipRoof(t, x, y + 10, z - 1, 4, 4, p.darkSlab, p.stoneBrick, k);
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            setTask(t, x + dx, y + 14, z - 1 + dz, p.polishedStone, k);
         }
      }
      addLanternCupola(t, x, y + 15, z - 1, p.polishedStone, p.darkSlab, p.stoneBrick, k);
      t.add(new BlockTask(x, y + 19, z - 1, bannerMat, k));

      int tx = -4;
      int tzc = -4;
      for (int dy = 1; dy <= 14; dy++) {
         for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
               boolean edge = Math.abs(ox) == 1 || Math.abs(oz) == 1;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(ox) == 1 && Math.abs(oz) == 1;
               boolean slit = Math.abs(ox) + Math.abs(oz) == 1 && (dy == 6 || dy == 10 || dy == 12);
               Material mat = corner || dy == 14 ? p.polishedStone : slit ? Material.IRON_BARS : p.stoneBrick;
               t.add(new BlockTask(x + tx + ox, y + dy, z + tzc + oz, mat, k));
            }
         }
      }
      for (int ox = -1; ox <= 1; ox++) {
         for (int oz = -1; oz <= 1; oz++) {
            setTask(t, x + tx + ox, y + 14, z + tzc + oz, p.polishedStone, k);
         }
      }
      addSteppedSpire(t, x + tx, y + 15, z + tzc, 1, p.darkSlab, p.polishedStone, k);
      t.add(new BlockTask(x + tx, y + 17, z + tzc, bannerMat, k));

      for (int side : new int[]{-2, 2}) {
         for (int dy = 1; dy <= 4; dy++) {
            t.add(new BlockTask(x + side, y + dy, z + 3, p.polishedStone, k));
         }
      }
      for (int dx = -2; dx <= 2; dx++) {
         t.add(new BlockTask(x + dx, y + 5, z + 3, p.polishedStone, k));
      }
      addPediment(t, x, y + 6, z + 3, 2, p.stoneBrick, p.polishedStone, k);
      t.add(new BlockTask(x, y + 9, z + 3, bannerMat, k));
      // ---- INTERIOR (owner: interior agent) ----
      Material carpet = woolCarpetFor(woolPrimary);

      // Ground floor: kitchen and study wall across the back.
      t.add(new BlockTask(x - 2, y + 1, z - 3, Material.FURNACE, "facing=east", k));
      t.add(new BlockTask(x - 1, y + 1, z - 3, Material.WATER_CAULDRON, "level=3", k));
      t.add(new BlockTask(x + 0, y + 1, z - 3, Material.LECTERN, k));
      t.add(new BlockTask(x + 1, y + 1, z - 3, Material.CARTOGRAPHY_TABLE, k));
      t.add(new BlockTask(x + 2, y + 1, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 2, y + 1, z - 2, Material.SMOKER, "facing=east", k));
      t.add(new BlockTask(x - 1, y + 1, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 2, y + 1, z - 1, Material.BOOKSHELF, k));
      t.add(new BlockTask(x - 2, y + 2, z - 1, Material.BOOKSHELF, k));

      // Dining table in the middle with seats facing it.
      t.add(new BlockTask(x - 1, y + 1, z + 0, p.darkSlab, k));
      t.add(new BlockTask(x - 2, y + 1, z + 0, p.woodStair, "facing=west,half=bottom", k));
      t.add(new BlockTask(x + 0, y + 1, z + 0, p.woodStair, "facing=east,half=bottom", k));
      t.add(new BlockTask(x - 1, y + 1, z + 1, p.woodStair, "facing=south,half=bottom", k));

      // Upper floor: bedroom gallery of four colour-coded beds, shelves, lectern, chest.
      addBed(t, x - 2, y + 5, z - 2, Material.PURPLE_BED, BlockFace.NORTH, k);
      addBed(t, x - 1, y + 5, z - 2, Material.WHITE_BED, BlockFace.NORTH, k);
      addBed(t, x + 0, y + 5, z - 2, Material.RED_BED, BlockFace.NORTH, k);
      addBed(t, x - 2, y + 5, z + 1, Material.YELLOW_BED, BlockFace.NORTH, k);
      t.add(new BlockTask(x + 0, y + 5, z + 1, Material.BOOKSHELF, k));
      t.add(new BlockTask(x + 0, y + 6, z + 1, Material.BOOKSHELF, k));
      t.add(new BlockTask(x + 1, y + 5, z + 1, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 0, y + 5, z + 0, Material.LECTERN, k));
      for (int dz = -2; dz <= -1; dz++) {
         t.add(new BlockTask(x + 1, y + 5, z + dz, carpet, k));
      }

      // Notices on the inner front wall.
      t.add(new BlockTask(x - 2, y + 2, z + 1, p.wallSign, "facing=north", k, null, SignRole.NOTICE_DECREES));
      t.add(new BlockTask(x - 2, y + 3, z + 1, p.wallSign, "facing=east", k, null, SignRole.NOTICE_POLITICS));

      // Ceiling lanterns: ground floor under the upper deck, gallery under the roof deck.
      civicLantern(t, x + 0, y + 4, z - 2, 0, k);
      civicLantern(t, x + 1, y + 4, z + 1, 0, k);
      civicLantern(t, x + 0, y + 9, z - 1, 0, k);
      civicLantern(t, x + 1, y + 9, z + 0, 0, k);
   }

   private static void buildLeaderEstate(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind k = StructureKind.HALL;
      padFloor(world, t, x, y, z, 8, 8, p.polishedStone, p.stone, k);

      for (int dx = -8; dx <= 8; dx++) {
         for (int dz = -8; dz <= 8; dz++) {
            boolean rim = Math.abs(dx) == 8 || Math.abs(dz) == 8;
            if (rim) {
               setTask(t, x + dx, y, z + dz, p.stoneBrick, k);
            }
            if (Math.abs(dx) <= 1 && dz >= 3) {
               setTask(t, x + dx, y, z + dz, p.stone, k);
            }
         }
      }

      for (int dy = 1; dy <= 8; dy++) {
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -6; dz <= 0; dz++) {
               boolean edge = Math.abs(dx) == 3 || dz == -6 || dz == 0;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 3 && (dz == -6 || dz == 0);
               if (dz == 0 && dx == 0 && dy <= 2) {
                  continue;
               }
               if (dx == -3 && dz == -2 && dy <= 2) {
                  continue;
               }
               boolean win = false;
               if (dy >= 2 && dy <= 3 && !corner) {
                  win = dz == -6 && Math.abs(dx) == 1 || dz == 0 && Math.abs(dx) == 2;
               }
               if (dy >= 6 && dy <= 7 && !corner) {
                  win = Math.abs(dx) == 3 && (dz == -4 || dz == -1)
                     || dz == -6 && (dx == 0 || Math.abs(dx) == 1)
                     || dz == 0 && (dx == 0 || Math.abs(dx) == 2);
               }
               Material mat;
               if (corner) {
                  mat = p.stoneBrick;
               } else if (dy == 4 || dy == 8) {
                  mat = p.polishedStone;
               } else if (win) {
                  mat = Material.GLASS;
               } else if (dy == 1) {
                  mat = p.stone;
               } else {
                  mat = p.polishedStone;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, k));
            }
         }
      }
      addDoor(t, x, y + 1, z, p.door, BlockFace.SOUTH, k);
      setTask(t, x, y + 3, z, Material.GLASS, k);
      setTask(t, x, y + 4, z, Material.GLASS, k);

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -5; dz <= -1; dz++) {
            if (dx == 2 && dz >= -4) {
               continue;
            }
            setTask(t, x + dx, y + 4, z + dz, p.plank, k);
         }
      }
      t.add(new BlockTask(x + 2, y + 1, z - 1, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x + 2, y + 2, z - 2, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x + 2, y + 3, z - 3, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x + 2, y + 4, z - 4, p.woodStair, "facing=north,half=bottom", k));

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -6; dz <= 0; dz++) {
            setTask(t, x + dx, y + 9, z + dz, p.polishedStone, k);
         }
      }
      buildHipRoof(t, x, y + 10, z - 3, 4, 4, p.darkSlab, p.stoneBrick, k);
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            setTask(t, x + dx, y + 14, z - 3 + dz, p.polishedStone, k);
         }
      }
      addLanternCupola(t, x, y + 15, z - 3, p.polishedStone, p.darkSlab, p.stoneBrick, k);
      t.add(new BlockTask(x, y + 19, z - 3, bannerMat, k));

      for (int s : new int[]{-1, 1}) {
         int wcx = x + 5 * s;
         int wcz = z - 2;
         for (int dy = 1; dy <= 4; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
               for (int dz = -4; dz <= 4; dz++) {
                  boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 4;
                  if (!edge) {
                     continue;
                  }
                  boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 4;
                  boolean inner = dx == -2 * s;
                  if (inner && dz <= 2) {
                     continue;
                  }
                  if (dz == 4 && dx == 0 && dy <= 2) {
                     continue;
                  }
                  boolean win = dy == 3
                     && (dx == 2 * s && (dz == -2 || dz == 0 || dz == 2) || dz == 4 && Math.abs(dx) == 1 || dz == -4 && dx == 0);
                  Material mat;
                  if (corner) {
                     mat = p.polishedStone;
                  } else if (win) {
                     mat = Material.GLASS;
                  } else if (dy == 1) {
                     mat = p.stone;
                  } else {
                     mat = p.stoneBrick;
                  }
                  t.add(new BlockTask(wcx + dx, y + dy, wcz + dz, mat, k));
               }
            }
         }
         addDoor(t, wcx, y + 1, wcz + 4, p.door, BlockFace.SOUTH, k);
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               setTask(t, wcx + dx, y + 5, wcz + dz, p.plank, k);
            }
         }
         fillGableZ(t, wcx, y + 5, wcz, 2, 4, p.stoneBrick, k);
         fillGableZ(t, wcx, y + 5, wcz, 2, -4, p.stoneBrick, k);
         addGableRoofZ(t, wcx, y + 5, wcz, 2, -5, 5, matchingStairFor(p.darkSlab, p.stoneBrick), p.darkSlab, p.stoneBrick, k);
         setTask(t, wcx, y + 7, wcz + 4, Material.GLASS, k);
      }

      for (int sx : new int[]{-4, 4}) {
         setTask(t, x + sx, y, z + 4, Material.GRASS_BLOCK, k);
         t.add(new BlockTask(x + sx, y + 1, z + 4, Material.OAK_LEAVES, k));
         t.add(new BlockTask(x + sx, y + 2, z + 4, Material.OAK_LEAVES, k));
      }

      for (int sx : new int[]{-2, 2}) {
         for (int sz : new int[]{2, 6}) {
            setTask(t, x + sx, y, z + sz, Material.GRASS_BLOCK, k);
            t.add(new BlockTask(x + sx, y + 1, z + sz, sz == 2 ? Material.POPPY : Material.CORNFLOWER, k));
         }
      }

      for (int side : new int[]{-2, 2}) {
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + side, y + dy, z + 8, p.stoneBrick, k));
         }
         t.add(new BlockTask(x + side, y + 4, z + 8, p.polishedStone, k));
         t.add(new BlockTask(x + side, y + 5, z + 8, Material.LANTERN, k));
      }
      // ---- INTERIOR (owner: interior agent) ----
      Material carpet = woolCarpetFor(woolPrimary);

      // Manor ground floor: kitchen and study wall across the back.
      t.add(new BlockTask(x - 2, y + 1, z - 5, Material.FURNACE, "facing=east", k));
      t.add(new BlockTask(x - 1, y + 1, z - 5, Material.WATER_CAULDRON, "level=3", k));
      t.add(new BlockTask(x + 0, y + 1, z - 5, Material.LECTERN, k));
      t.add(new BlockTask(x + 1, y + 1, z - 5, Material.CARTOGRAPHY_TABLE, k));
      t.add(new BlockTask(x + 2, y + 1, z - 5, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 2, y + 1, z - 4, Material.SMOKER, "facing=east", k));
      t.add(new BlockTask(x - 1, y + 1, z - 4, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));

      // Dining table in the centre with three seats facing it.
      t.add(new BlockTask(x + 0, y + 1, z - 3, p.darkSlab, k));
      t.add(new BlockTask(x - 1, y + 1, z - 3, p.woodStair, "facing=west,half=bottom", k));
      t.add(new BlockTask(x + 1, y + 1, z - 3, p.woodStair, "facing=east,half=bottom", k));
      t.add(new BlockTask(x + 0, y + 1, z - 4, p.woodStair, "facing=north,half=bottom", k));
      t.add(new BlockTask(x - 2, y + 1, z - 3, Material.BOOKSHELF, k));
      t.add(new BlockTask(x - 2, y + 2, z - 3, Material.BOOKSHELF, k));
      for (int dz = -2; dz <= -1; dz++) {
         t.add(new BlockTask(x, y + 1, z + dz, carpet, k));
      }

      // Manor upper floor: four bedrooms (beds x -2..0 at the back, fourth down the west wall).
      addBed(t, x - 2, y + 5, z - 4, Material.PURPLE_BED, BlockFace.NORTH, k);
      addBed(t, x - 1, y + 5, z - 4, Material.WHITE_BED, BlockFace.NORTH, k);
      addBed(t, x + 0, y + 5, z - 4, Material.RED_BED, BlockFace.NORTH, k);
      addBed(t, x - 2, y + 5, z - 2, Material.YELLOW_BED, BlockFace.NORTH, k);
      t.add(new BlockTask(x + 0, y + 5, z - 3, Material.BOOKSHELF, k));
      t.add(new BlockTask(x + 0, y + 6, z - 3, Material.BOOKSHELF, k));
      t.add(new BlockTask(x - 1, y + 5, z - 1, Material.LECTERN, k));
      t.add(new BlockTask(x + 1, y + 5, z - 1, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      for (int dz = -4; dz <= -2; dz++) {
         t.add(new BlockTask(x + 1, y + 5, z + dz, carpet, k));
      }

      // Notices on the inner front wall.
      t.add(new BlockTask(x - 2, y + 2, z - 1, p.wallSign, "facing=north", k, null, SignRole.NOTICE_DECREES));
      t.add(new BlockTask(x + 2, y + 2, z - 1, p.wallSign, "facing=north", k, null, SignRole.NOTICE_POLITICS));

      // Manor ceiling lanterns (ground under the upper deck, gallery under the roof deck).
      civicLantern(t, x + 0, y + 4, z - 2, 0, k);
      civicLantern(t, x - 1, y + 4, z - 4, 0, k);
      civicLantern(t, x + 0, y + 9, z - 2, 0, k);
      civicLantern(t, x + 1, y + 9, z - 4, 0, k);

      // West pavilion wing (guest bedroom). Local grid dx -1..1, dz -3..3 around (x-5, z-2).
      int lwx = x - 5;
      int lwz = z - 2;
      addBed(t, lwx - 1, y + 1, lwz - 1, Material.CYAN_BED, BlockFace.NORTH, k);
      t.add(new BlockTask(lwx + 0, y + 1, lwz - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(lwx + 1, y + 1, lwz - 3, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(lwx - 1, y + 1, lwz + 1, p.darkSlab, k));
      t.add(new BlockTask(lwx + 0, y + 1, lwz + 1, p.woodStair, "facing=east,half=bottom", k));
      t.add(new BlockTask(lwx - 1, y + 1, lwz + 2, Material.BOOKSHELF, k));
      t.add(new BlockTask(lwx - 1, y + 2, lwz + 2, Material.BOOKSHELF, k));
      civicLantern(t, lwx + 0, y + 5, lwz - 1, 0, k);
      civicLantern(t, lwx + 0, y + 5, lwz + 2, 0, k);

      // East pavilion wing (library / study). Local grid dx -1..1, dz -3..3 around (x+5, z-2).
      int rwx = x + 5;
      int rwz = z - 2;
      t.add(new BlockTask(rwx - 1, y + 1, rwz - 3, Material.BOOKSHELF, k));
      t.add(new BlockTask(rwx - 1, y + 2, rwz - 3, Material.BOOKSHELF, k));
      t.add(new BlockTask(rwx + 0, y + 1, rwz - 3, Material.LECTERN, k));
      t.add(new BlockTask(rwx + 1, y + 1, rwz - 3, Material.BOOKSHELF, k));
      t.add(new BlockTask(rwx + 1, y + 2, rwz - 3, Material.BOOKSHELF, k));
      t.add(new BlockTask(rwx - 1, y + 1, rwz - 2, Material.BOOKSHELF, k));
      t.add(new BlockTask(rwx - 1, y + 2, rwz - 2, Material.BOOKSHELF, k));
      t.add(new BlockTask(rwx + 1, y + 1, rwz - 2, Material.BOOKSHELF, k));
      t.add(new BlockTask(rwx + 1, y + 2, rwz - 2, Material.BOOKSHELF, k));
      t.add(new BlockTask(rwx + 0, y + 1, rwz - 2, Material.CARTOGRAPHY_TABLE, k));
      t.add(new BlockTask(rwx + 0, y + 1, rwz - 1, p.woodStair, "facing=south,half=bottom", k));
      t.add(new BlockTask(rwx - 1, y + 1, rwz + 1, p.darkSlab, k));
      t.add(new BlockTask(rwx + 0, y + 1, rwz + 1, p.woodStair, "facing=east,half=bottom", k));
      t.add(new BlockTask(rwx + 1, y + 1, rwz + 1, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(rwx - 1, y + 1, rwz + 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      civicLantern(t, rwx + 0, y + 5, rwz - 1, 0, k);
      civicLantern(t, rwx + 0, y + 5, rwz + 1, 0, k);

      // Forecourt benches facing the centre lane (off the lane, clear of the planters and wing paths).
      for (int dz : new int[]{3, 5}) {
         t.add(new BlockTask(x - 3, y + 1, z + dz, p.woodStair, "facing=west,half=bottom", k));
         t.add(new BlockTask(x + 3, y + 1, z + dz, p.woodStair, "facing=east,half=bottom", k));
      }
   }

   private static void sacredFloor(
      World world, List<BlockTask> t, int x, int y, int z, int x0, int x1, int z0, int z1,
      Material floor, Material fill, StructureKind kind
   ) {
      for (int dx = x0; dx <= x1; dx++) {
         for (int dz = z0; dz <= z1; dz++) {
            t.add(new BlockTask(x + dx, y - 1, z + dz, fill, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, fill);
            t.add(new BlockTask(x + dx, y, z + dz, floor, kind));
         }
      }
   }

   private static void sacredGableRoofZ(
      List<BlockTask> t, int x, int baseY, int zA, int zB, int halfX,
      Material stairMat, Material ridgeSlab, Material trim, StructureKind kind
   ) {
      int span = halfX + 1;
      for (int dx = -span; dx <= span; dx++) {
         int layerY = baseY + (span - Math.abs(dx));
         for (int dz = zA; dz <= zB; dz++) {
            if (dx == 0) {
               t.add(new BlockTask(x, layerY - 1, dz, trim, kind));
               t.add(new BlockTask(x, layerY, dz, ridgeSlab, kind));
            } else {
               String face = dx < 0 ? "east" : "west";
               t.add(new BlockTask(x + dx, layerY, dz, stairMat, "facing=" + face + ",half=bottom", kind));
            }
         }
      }
   }

   private static void sacredGableRoofX(
      List<BlockTask> t, int baseY, int zC, int xA, int xB, int halfZ,
      Material stairMat, Material ridgeSlab, Material trim, StructureKind kind
   ) {
      int span = halfZ + 1;
      for (int dz = -span; dz <= span; dz++) {
         int layerY = baseY + (span - Math.abs(dz));
         for (int dx = xA; dx <= xB; dx++) {
            if (dz == 0) {
               t.add(new BlockTask(dx, layerY - 1, zC, trim, kind));
               t.add(new BlockTask(dx, layerY, zC, ridgeSlab, kind));
            } else {
               String face = dz < 0 ? "south" : "north";
               t.add(new BlockTask(dx, layerY, zC + dz, stairMat, "facing=" + face + ",half=bottom", kind));
            }
         }
      }
   }

   private static void sacredHangingLantern(List<BlockTask> t, int cx, int ceilingY, int cz, int lanternY, StructureKind kind) {
      for (int cy = ceilingY - 1; cy > lanternY; cy--) {
         t.add(new BlockTask(cx, cy, cz, Material.IRON_CHAIN, kind));
      }
      t.add(new BlockTask(cx, lanternY, cz, Material.LANTERN, "hanging=true", kind));
   }

   private static void sacredChandelier(List<BlockTask> t, int cx, int ceilingY, int cz, int lanternY, StructureKind kind) {
      sacredHangingLantern(t, cx, ceilingY, cz, lanternY, kind);
   }

   private static void buildCathedral(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind K = StructureKind.HALL;
      Material stained = stainedGlassFor(woolPrimary);
      Material glow = Material.YELLOW_STAINED_GLASS;
      Material roofStair = matchingStairFor(p.darkSlab, p.stoneBrick);
      Material roofSlab = p.darkSlab;

      sacredFloor(world, t, x, y, z, -4, 4, -1, 9, p.polishedStone, p.stone, K);
      sacredFloor(world, t, x, y, z, -7, 7, -6, -2, p.stoneBrick, p.stone, K);
      sacredFloor(world, t, x, y, z, -3, 3, -11, -7, p.polishedStone, p.stone, K);
      sacredFloor(world, t, x, y, z, -7, -5, 6, 9, p.polishedStone, p.stone, K);
      sacredFloor(world, t, x, y, z, 5, 7, 6, 9, p.polishedStone, p.stone, K);

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -10; dz <= -8; dz++) {
            setTask(t, x + dx, y + 1, z + dz, p.polishedStone, K);
         }
      }

      for (int dx = -2; dx <= 2; dx++) {
         addFoundation(world, t, x + dx, y - 1, z + 10, p.stone);
         t.add(new BlockTask(x + dx, y, z + 10, p.polishedStone, K));
      }
      for (int side : new int[]{-1, 1}) {
         int lx = x + side * 2;
         addFoundation(world, t, lx, y - 1, z + 10, p.stone);
         t.add(new BlockTask(lx, y, z + 10, p.stoneBrick, K));
         t.add(new BlockTask(lx, y + 1, z + 10, p.wall, K));
         t.add(new BlockTask(lx, y + 2, z + 10, Material.LANTERN, K));
      }

      for (int side : new int[]{-1, 1}) {
         int wx = x + side * 4;
         for (int dz = -1; dz <= 9; dz++) {
            for (int dy = 1; dy <= 8; dy++) {
               Material m;
               if (dy == 1) {
                  m = p.stone;
               } else if (dy == 8) {
                  m = p.polishedStone;
               } else {
                  boolean window = (dz == 1 || dz == 3 || dz == 5) && dy >= 3 && dy <= 6;
                  m = window ? (dy == 5 ? glow : stained) : p.stoneBrick;
               }
               t.add(new BlockTask(wx, y + dy, z + dz, m, K));
            }
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dy = 1; dy <= 8; dy++) {
            Material m;
            if (dx == 0 && dy <= 2) {
               m = Material.AIR;
            } else if (dy == 1) {
               m = p.stone;
            } else if (dy == 8) {
               m = p.polishedStone;
            } else {
               m = p.stoneBrick;
            }
            t.add(new BlockTask(x + dx, y + dy, z + 9, m, K));
         }
      }
      addDoor(t, x, y + 1, z + 9, p.door, BlockFace.SOUTH, K);

      for (int dx = -4; dx <= 4; dx++) {
         int top = 13 - Math.abs(dx);
         for (int gy = 9; gy <= top; gy++) {
            t.add(new BlockTask(x + dx, y + gy, z + 9, p.stoneBrick, K));
         }
      }
      setTask(t, x, y + 11, z + 9, glow, K);
      setTask(t, x - 1, y + 11, z + 9, stained, K);
      setTask(t, x + 1, y + 11, z + 9, stained, K);
      setTask(t, x, y + 10, z + 9, stained, K);
      setTask(t, x, y + 12, z + 9, stained, K);
      t.add(new BlockTask(x, y + 15, z + 9, p.polishedStone, K));
      t.add(new BlockTask(x, y + 16, z + 9, Material.GOLD_BLOCK, K));
      t.add(new BlockTask(x, y + 17, z + 9, p.polishedStone, K));
      t.add(new BlockTask(x - 1, y + 16, z + 9, p.polishedStone, K));
      t.add(new BlockTask(x + 1, y + 16, z + 9, p.polishedStone, K));

      for (int side : new int[]{-1, 1}) {
         int mx = x + side * 6;
         for (int dy = 1; dy <= 15; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
               for (int dz = 6; dz <= 9; dz++) {
                  boolean ringCell = Math.abs(dx) == 1 || dz == 6 || dz == 9;
                  if (!ringCell) {
                     continue;
                  }
                  boolean corner = Math.abs(dx) == 1 && (dz == 6 || dz == 9);
                  boolean outerFace = dx == side;
                  boolean frontFace = dz == 9 && dx == 0;
                  boolean backFace = dz == 6 && dx == 0;
                  boolean innerFace = dx == -side;
                  Material m;
                  if (dy == 1) {
                     m = p.stone;
                  } else if (corner) {
                     m = p.polishedStone;
                  } else if (dy >= 13 && dy <= 15 && (outerFace || frontFace || backFace || innerFace)) {
                     m = Material.AIR;
                  } else if (outerFace && dz == 8 && dy >= 4 && dy <= 8) {
                     m = dy == 6 ? glow : stained;
                  } else if (frontFace && dy >= 4 && dy <= 8) {
                     m = dy == 6 ? glow : stained;
                  } else {
                     m = p.stoneBrick;
                  }
                  t.add(new BlockTask(mx + dx, y + dy, z + dz, m, K));
               }
            }
         }
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = 6; dz <= 9; dz++) {
               t.add(new BlockTask(mx + dx, y + 16, z + dz, p.polishedStone, K));
            }
         }
         for (int gx = -1; gx <= 1; gx++) {
            for (int gz = 6; gz <= 8; gz++) {
               t.add(new BlockTask(mx + gx, y + 17, z + gz, roofSlab, K));
               t.add(new BlockTask(mx + gx, y + 18, z + gz, roofSlab, K));
            }
         }
         t.add(new BlockTask(mx, y + 19, z + 7, roofSlab, K));
         t.add(new BlockTask(mx, y + 19, z + 6, roofSlab, K));
         t.add(new BlockTask(mx, y + 19, z + 8, roofSlab, K));
         t.add(new BlockTask(mx - 1, y + 19, z + 7, roofSlab, K));
         t.add(new BlockTask(mx + 1, y + 19, z + 7, roofSlab, K));
         t.add(new BlockTask(mx - 1, y + 20, z + 7, roofSlab, K));
         t.add(new BlockTask(mx + 1, y + 20, z + 7, roofSlab, K));
         t.add(new BlockTask(mx, y + 20, z + 6, roofSlab, K));
         t.add(new BlockTask(mx, y + 20, z + 8, roofSlab, K));
         t.add(new BlockTask(mx, y + 20, z + 7, roofSlab, K));
         for (int gy = 21; gy <= 24; gy++) {
            t.add(new BlockTask(mx, y + gy, z + 7, roofSlab, K));
         }
         t.add(new BlockTask(mx, y + 25, z + 7, Material.GOLD_BLOCK, K));
         t.add(new BlockTask(mx, y + 26, z + 7, bannerMat, StructureKind.BANNER));
         for (int dz = 7; dz <= 8; dz++) {
            for (int dy = 1; dy <= 3; dy++) {
               setTask(t, x + side * 5, y + dy, z + dz, Material.AIR, K);
               setTask(t, x + side * 4, y + dy, z + dz, Material.AIR, K);
            }
         }
      }
      t.add(new BlockTask(x - 6, y + 15, z + 7, Material.LANTERN, "hanging=true", K));

      for (int side : new int[]{-1, 1}) {
         int wx = x + side * 7;
         for (int dz = -6; dz <= -2; dz++) {
            for (int dy = 1; dy <= 8; dy++) {
               boolean corner = dz == -6 || dz == -2;
               boolean window = (dz == -5 || dz == -4 || dz == -3) && dy >= 3 && dy <= 7;
               Material m;
               if (dy == 1) {
                  m = p.stone;
               } else if (corner) {
                  m = p.polishedStone;
               } else if (window) {
                  m = dy == 5 ? glow : stained;
               } else if (dy == 8) {
                  m = p.polishedStone;
               } else {
                  m = p.stoneBrick;
               }
               t.add(new BlockTask(wx, y + dy, z + dz, m, K));
            }
         }
         for (int dz = -5; dz <= -3; dz++) {
            int top = 11 - Math.abs(dz + 4);
            for (int gy = 9; gy <= top; gy++) {
               t.add(new BlockTask(wx, y + gy, z + dz, p.stoneBrick, K));
            }
         }
         setTask(t, wx, y + 10, z - 4, glow, K);
      }
      for (int side : new int[]{-1, 1}) {
         for (int dx = 4; dx <= 7; dx++) {
            int wx = x + side * dx;
            for (int wdz : new int[]{-6, -2}) {
               for (int dy = 1; dy <= 8; dy++) {
                  boolean corner = dx == 7;
                  boolean window = dx == 6 && dy >= 3 && dy <= 5;
                  Material m;
                  if (dy == 1) {
                     m = p.stone;
                  } else if (corner) {
                     m = p.polishedStone;
                  } else if (window) {
                     m = dy == 4 ? glow : stained;
                  } else if (dy == 8) {
                     m = p.polishedStone;
                  } else {
                     m = p.stoneBrick;
                  }
                  t.add(new BlockTask(wx, y + dy, z + wdz, m, K));
               }
            }
         }
      }
      sacredGableRoofX(t, y + 9, z - 4, x - 8, x + 8, 2, roofStair, roofSlab, p.polishedStone, K);
      sacredGableRoofZ(t, x, y + 9, z - 2, z + 10, 4, roofStair, roofSlab, p.polishedStone, K);

      for (int side : new int[]{-1, 1}) {
         int wx = x + side * 3;
         for (int dz = -11; dz <= -7; dz++) {
            for (int dy = 1; dy <= 8; dy++) {
               boolean corner = dz == -11;
               boolean window = dz == -9 && dy >= 3 && dy <= 7;
               Material m;
               if (dy == 1) {
                  m = p.stone;
               } else if (corner) {
                  m = p.polishedStone;
               } else if (window) {
                  m = dy == 5 ? glow : stained;
               } else if (dy == 8) {
                  m = p.polishedStone;
               } else {
                  m = p.stoneBrick;
               }
               t.add(new BlockTask(wx, y + dy, z + dz, m, K));
            }
         }
      }
      for (int dx = -3; dx <= 3; dx++) {
         for (int dy = 1; dy <= 8; dy++) {
            boolean corner = Math.abs(dx) == 3;
            boolean window = Math.abs(dx) <= 1 && dy >= 3 && dy <= 7;
            Material m;
            if (dy == 1) {
               m = p.stone;
            } else if (corner) {
               m = p.polishedStone;
            } else if (window) {
               m = (dy == 5 && dx == 0) ? glow : stained;
            } else if (dy == 8) {
               m = p.polishedStone;
            } else {
               m = p.stoneBrick;
            }
            t.add(new BlockTask(x + dx, y + dy, z - 11, m, K));
         }
      }
      for (int dx = -3; dx <= 3; dx++) {
         int top = 12 - Math.abs(dx);
         for (int gy = 9; gy <= top; gy++) {
            t.add(new BlockTask(x + dx, y + gy, z - 11, p.stoneBrick, K));
         }
      }
      setTask(t, x, y + 10, z - 11, stained, K);
      setTask(t, x, y + 11, z - 11, glow, K);
      sacredGableRoofZ(t, x, y + 9, z - 11, z - 5, 3, roofStair, roofSlab, p.polishedStone, K);

      int fz = z - 4;
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            t.add(new BlockTask(x + dx, y + 13, fz + dz, p.stoneBrick, K));
         }
      }
      for (int dy = 14; dy <= 18; dy++) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               boolean ring = Math.abs(dx) == 1 || Math.abs(dz) == 1;
               if (!ring) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
               Material m;
               if (corner) {
                  m = p.polishedStone;
               } else if (dy >= 15 && dy <= 17) {
                  m = Material.AIR;
               } else if (dy == 18) {
                  m = p.polishedStone;
               } else {
                  m = p.stoneBrick;
               }
               t.add(new BlockTask(x + dx, y + dy, fz + dz, m, K));
            }
         }
      }
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            setTask(t, x + dx, y + 19, fz + dz, p.polishedStone, K);
            t.add(new BlockTask(x + dx, y + 20, fz + dz, roofSlab, K));
         }
      }
      t.add(new BlockTask(x, y + 21, fz, roofSlab, K));
      t.add(new BlockTask(x - 1, y + 21, fz, roofSlab, K));
      t.add(new BlockTask(x + 1, y + 21, fz, roofSlab, K));
      t.add(new BlockTask(x, y + 21, fz - 1, roofSlab, K));
      t.add(new BlockTask(x, y + 21, fz + 1, roofSlab, K));
      t.add(new BlockTask(x, y + 22, fz, roofSlab, K));
      t.add(new BlockTask(x - 1, y + 22, fz, roofSlab, K));
      t.add(new BlockTask(x + 1, y + 22, fz, roofSlab, K));
      t.add(new BlockTask(x, y + 22, fz - 1, roofSlab, K));
      t.add(new BlockTask(x, y + 22, fz + 1, roofSlab, K));
      for (int gy = 23; gy <= 25; gy++) {
         t.add(new BlockTask(x, y + gy, fz, roofSlab, K));
      }
      t.add(new BlockTask(x, y + 26, fz, p.polishedStone, K));
      t.add(new BlockTask(x, y + 27, fz, bannerMat, StructureKind.BANNER));

      for (int side : new int[]{-1, 1}) {
         for (int bz : new int[]{0, 2, 4}) {
            int bx = x + side * 5;
            addFoundation(world, t, bx, y - 1, z + bz, p.stone);
            t.add(new BlockTask(bx, y, z + bz, p.stone, K));
            for (int dy = 1; dy <= 6; dy++) {
               t.add(new BlockTask(bx, y + dy, z + bz, p.stoneBrick, K));
            }
            t.add(new BlockTask(bx, y + 7, z + bz, p.polishedStone, K));
            t.add(new BlockTask(bx, y + 8, z + bz, p.wall, K));
         }
      }
   
      Material carpet = woolCarpetFor(woolPrimary);
      for (int dz = -7; dz <= 8; dz++) {
         setTask(t, x, y + 1, z + dz, carpet, K);
      }
      Material pew = p.woodStair;
      for (int row : new int[]{1, 3, 5}) {
         for (int side = -1; side <= 1; side += 2) {
            for (int dx = 1; dx <= 3; dx++) {
               t.add(new BlockTask(x + side * dx, y + 1, z + row, pew, "facing=south,half=bottom", K));
            }
         }
      }
      t.add(new BlockTask(x, y + 2, z - 9, p.polishedStone, K));
      t.add(new BlockTask(x, y + 3, z - 9, Material.FLOWER_POT, K));
      for (int side = -1; side <= 1; side += 2) {
         t.add(new BlockTask(x + side, y + 2, z - 9, p.polishedStone, K));
         t.add(new BlockTask(x + side, y + 3, z - 9, Material.LANTERN, K));
         t.add(new BlockTask(x + side * 2, y + 1, z - 7, pew, "facing=south,half=bottom", K));
         t.add(new BlockTask(x + side * 4, y + 1, z - 5, pew, "facing=" + (side < 0 ? "east" : "west") + ",half=bottom", K));
         t.add(new BlockTask(x + side * 4, y + 1, z - 3, pew, "facing=" + (side < 0 ? "east" : "west") + ",half=bottom", K));
         t.add(new BlockTask(x + side * 6, y + 1, z - 5, Material.FLOWER_POT, K));
         t.add(new BlockTask(x + side * 6, y + 1, z - 3, Material.FLOWER_POT, K));
         t.add(new BlockTask(x + side * 3, y + 1, z + 8, Material.FLOWER_POT, K));
         t.add(new BlockTask(x + side * 2, y + 2, z + 8, p.wallSign, "facing=north", K, null, SignRole.NOTICE_DECREES));
         sacredHangingLantern(t, x + side * 4, y + 11, z - 4, y + 9, K);
      }
      t.add(new BlockTask(x - 5, y + 1, z - 4, p.polishedStone, K));
      t.add(new BlockTask(x - 5, y + 2, z - 4, Material.LANTERN, K));
      t.add(new BlockTask(x + 5, y + 1, z - 4, Material.LECTERN, "facing=west", K));
      t.add(new BlockTask(x + 1, y + 1, z - 6, Material.LECTERN, "facing=south", K));
      t.add(new BlockTask(x - 6, y + 1, z + 8, p.polishedStone, K));
      t.add(new BlockTask(x - 6, y + 2, z + 8, Material.LANTERN, K));
      t.add(new BlockTask(x + 6, y + 1, z + 8, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 6, y + 1, z + 7, Material.LECTERN, "facing=west", K));
      sacredChandelier(t, x, y + 13, z - 4, y + 9, K);
      sacredHangingLantern(t, x - 1, y + 13, z - 4, y + 10, K);
      sacredHangingLantern(t, x + 1, y + 13, z - 4, y + 10, K);
      sacredHangingLantern(t, x, y + 13, z + 5, y + 8, K);
      sacredHangingLantern(t, x, y + 13, z + 1, y + 8, K);
      sacredHangingLantern(t, x, y + 12, z - 9, y + 8, K);
}

   private static void buildGrandLibrary(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind K = StructureKind.HALL;
      Material stained = stainedGlassFor(woolPrimary);
      Material glow = Material.YELLOW_STAINED_GLASS;
      int[] bounds = {36, 25, 18, 12, 6, 2};
      int[][] windows = {{6, 0}, {5, 3}, {3, 5}, {-3, 5}, {-5, 3}, {-6, 0}, {-5, -3}, {-3, -5}, {0, -6}, {3, -5}, {5, -3}};

      for (int a = -6; a <= 6; a++) {
         for (int b = -6; b <= 6; b++) {
            int r2 = a * a + b * b;
            if (r2 > 36) {
               continue;
            }
            Material floor = r2 <= 16 ? p.polishedStone : p.stoneBrick;
            t.add(new BlockTask(x + a, y - 1, z + b, p.stone, K));
            addFoundation(world, t, x + a, y - 2, z + b, p.stone);
            t.add(new BlockTask(x + a, y, z + b, floor, K));
         }
      }
      for (int a = -6; a <= 6; a++) {
         addFoundation(world, t, x + a, y - 1, z + 7, p.stone);
         t.add(new BlockTask(x + a, y, z + 7, p.stoneBrick, K));
      }
      for (int a = -3; a <= 3; a++) {
         addFoundation(world, t, x + a, y - 1, z + 8, p.stone);
         t.add(new BlockTask(x + a, y, z + 8, p.polishedStone, K));
      }

      boolean[][] glassCell = new boolean[13][13];
      for (int[] wd : windows) {
         int wa = wd[0];
         int wb = wd[1];
         double denom = wa * wa + wb * wb;
         for (int a = -6; a <= 6; a++) {
            for (int b = -6; b <= 6; b++) {
               int r2 = a * a + b * b;
               if (r2 <= 16 || r2 > 36) {
                  continue;
               }
               double tt = (a * wa + b * wb) / denom;
               if (tt < 0.6 || tt > 1.2) {
                  continue;
               }
               double da = a - tt * wa;
               double db = b - tt * wb;
               if (da * da + db * db <= 0.36) {
                  glassCell[a + 6][b + 6] = true;
               }
            }
         }
      }
      for (int a = -6; a <= 6; a++) {
         for (int b = -6; b <= 6; b++) {
            int r2 = a * a + b * b;
            if (r2 <= 16 || r2 > 36) {
               continue;
            }
            boolean window = glassCell[a + 6][b + 6];
            boolean doorCell = a == 0 && (b == 6 || b == 5);
            for (int dy = 1; dy <= 10; dy++) {
               Material m;
               if (doorCell && dy <= 2) {
                  m = Material.AIR;
               } else if (dy == 1) {
                  m = p.stone;
               } else if (dy >= 9) {
                  m = p.polishedStone;
               } else if (window && dy >= 3 && dy <= 7) {
                  m = dy == 5 ? glow : stained;
               } else {
                  m = p.stoneBrick;
               }
               t.add(new BlockTask(x + a, y + dy, z + b, m, K));
            }
         }
      }
      addDoor(t, x, y + 1, z + 6, p.door, BlockFace.SOUTH, K);

      for (int k = 0; k <= 5; k++) {
         int outer = bounds[k];
         int inner = k == 0 ? 16 : -1;
         int dy = 11 + k;
         for (int a = -6; a <= 6; a++) {
            for (int b = -6; b <= 6; b++) {
               int r2 = a * a + b * b;
               if (r2 > outer || r2 <= inner) {
                  continue;
               }
               boolean rib = (a == 0 || b == 0) && k >= 1 && k <= 4;
               t.add(new BlockTask(x + a, y + dy, z + b, rib ? p.polishedStone : p.darkSlab, K));
            }
         }
      }
      t.add(new BlockTask(x, y + 17, z, p.polishedStone, K));
      t.add(new BlockTask(x, y + 18, z, p.darkSlab, K));

      for (int yy = 4; yy <= 6; yy++) {
         putTask(t, x, y + yy, z + 6, yy == 5 ? glow : stained, null, K);
      }
      for (int side : new int[]{-1, 1}) {
         putTask(t, x + side * 3, y + 1, z + 8, p.stoneBrick, null, K);
         putTask(t, x + side * 3, y + 2, z + 8, p.polishedStone, null, K);
         putTask(t, x + side * 3, y + 3, z + 8, p.polishedStone, null, K);
         t.add(new BlockTask(x + side * 3, y + 4, z + 8, Material.LANTERN, K));
         t.add(new BlockTask(x + side * 5, y + 1, z + 7, bannerMat, StructureKind.BANNER));
      }
   
      Material carpet = woolCarpetFor(woolPrimary);
      for (int dz = -1; dz <= 4; dz++) {
         setTask(t, x, y + 1, z + dz, carpet, K);
      }
      int[][] stackCells = {{-2, 3}, {2, 3}, {-3, 2}, {3, 2}, {-3, 1}, {3, 1}, {-4, 0}, {4, 0}, {-3, -1}, {3, -1}, {-3, -2}, {3, -2}, {-2, -3}, {2, -3}, {0, -4}};
      for (int[] c : stackCells) {
         t.add(new BlockTask(x + c[0], y + 1, z + c[1], Material.BOOKSHELF, K));
         t.add(new BlockTask(x + c[0], y + 2, z + c[1], Material.BOOKSHELF, K));
      }
      t.add(new BlockTask(x, y + 1, z - 1, Material.LECTERN, "facing=south", K));
      for (int side = -1; side <= 1; side += 2) {
         t.add(new BlockTask(x + side * 2, y + 1, z, p.strippedLog, K));
         t.add(new BlockTask(x + side * 2, y + 1, z - 1, p.strippedLog, K));
         t.add(new BlockTask(x + side * 2, y + 2, z, Material.FLOWER_POT, K));
         t.add(new BlockTask(x + side * 3, y + 1, z, p.woodStair, "facing=" + (side < 0 ? "west" : "east") + ",half=bottom", K));
         t.add(new BlockTask(x + side * 2, y + 1, z + 1, p.woodStair, "facing=south,half=bottom", K));
         t.add(new BlockTask(x + side, y + 1, z, p.polishedStone, K));
         t.add(new BlockTask(x + side, y + 2, z, Material.LANTERN, K));
         t.add(new BlockTask(x + side * 2, y + 3, z + 3, p.wallSign, "facing=south", K, null, SignRole.NOTICE_DECREES));
         sacredHangingLantern(t, x + side * 2, y + 12, z, y + 7, K);
      }
}

   private static void buildWarHq(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind k = StructureKind.HALL;
      padFloor(world, t, x, y, z, 5, 5, p.stoneBrick, p.stone, k);

      for (int dx = -5; dx <= 5; dx++) {
         for (int dz = -5; dz <= 5; dz++) {
            if (Math.abs(dx) == 5 || Math.abs(dz) == 5) {
               setTask(t, x + dx, y, z + dz, p.polishedStone, k);
            }
         }
      }

      for (int dy = 1; dy <= 6; dy++) {
         for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -2; dz <= 4; dz++) {
               boolean edge = Math.abs(dx) == 4 || dz == -2 || dz == 4;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 4 && (dz == -2 || dz == 4);
               if (dz == 4 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean slit = dy == 4
                  && (Math.abs(dx) == 4 && dz == 1 || dz == -2 && Math.abs(dx) == 2 || dz == 4 && Math.abs(dx) == 2);
               Material mat;
               if (corner || dy == 6 || dz == 4 && dx == 0 && dy == 3) {
                  mat = p.polishedStone;
               } else if (slit) {
                  mat = Material.IRON_BARS;
               } else {
                  mat = p.stoneBrick;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, k));
            }
         }
      }
      addDoor(t, x, y + 1, z + 4, p.door, BlockFace.SOUTH, k);

      for (int dx = -4; dx <= 4; dx++) {
         for (int dz = -2; dz <= 4; dz++) {
            t.add(new BlockTask(x + dx, y + 7, z + dz, p.polishedStone, k));
         }
      }
      fillGableZ(t, x, y + 7, z + 1, 4, -3, p.stoneBrick, k);
      fillGableZ(t, x, y + 7, z + 1, 4, 3, p.stoneBrick, k);
      addGableRoofZ(t, x, y + 7, z + 1, 4, -4, 4, matchingStairFor(p.darkSlab, p.stoneBrick), p.darkSlab, p.stoneBrick, k);
      setTask(t, x, y + 9, z + 4, Material.GLASS, k);
      t.add(new BlockTask(x, y + 13, z + 5, bannerMat, k));
      setTask(t, x, y + 13, z - 3, p.polishedStone, k);

      int tz = -4;
      for (int dy = 1; dy <= 14; dy++) {
         for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
               boolean edge = Math.abs(ox) == 1 || Math.abs(oz) == 1;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(ox) == 1 && Math.abs(oz) == 1;
               boolean belfry = dy >= 11 && dy <= 13;
               boolean slit = Math.abs(ox) + Math.abs(oz) == 1 && !belfry && (dy == 5 || dy == 8);
               Material mat;
               if (corner || dy == 14) {
                  mat = p.polishedStone;
               } else if (belfry || slit) {
                  mat = Material.IRON_BARS;
               } else {
                  mat = p.stoneBrick;
               }
               t.add(new BlockTask(x + ox, y + dy, z + tz + oz, mat, k));
            }
         }
      }
      for (int ox = -1; ox <= 1; ox++) {
         for (int oz = -1; oz <= 1; oz++) {
            setTask(t, x + ox, y + 14, z + tz + oz, p.polishedStone, k);
         }
      }
      addSteppedSpire(t, x, y + 15, z + tz, 1, p.darkSlab, p.polishedStone, k);
      t.add(new BlockTask(x, y + 17, z + tz, bannerMat, k));

      for (int side : new int[]{-2, 2}) {
         for (int dy = 1; dy <= 3; dy++) {
            t.add(new BlockTask(x + side, y + dy, z + 5, p.polishedStone, k));
         }
      }
      for (int dx = -2; dx <= 2; dx++) {
         t.add(new BlockTask(x + dx, y + 4, z + 5, p.stoneBrick, k));
      }
      setTask(t, x, y + 5, z + 5, p.polishedStone, k);
      t.add(new BlockTask(x, y + 6, z + 5, bannerMat, k));

      for (int side : new int[]{-5, 5}) {
         t.add(new BlockTask(x + side, y + 1, z + 5, p.stoneBrick, k));
         t.add(new BlockTask(x + side, y + 2, z + 5, p.fence, k));
         t.add(new BlockTask(x + side, y + 3, z + 5, p.fence, k));
         t.add(new BlockTask(x + side, y + 4, z + 5, bannerMat, k));
      }
      // ---- INTERIOR (owner: interior agent) ----
      // War table: three cartography tables with a row of seats facing them.
      for (int dx = -1; dx <= 1; dx++) {
         t.add(new BlockTask(x + dx, y + 1, z + 0, Material.CARTOGRAPHY_TABLE, k));
         t.add(new BlockTask(x + dx, y + 1, z + 1, p.woodStair, "facing=south,half=bottom", k));
      }

      // Command banner behind the table, against the back wall.
      t.add(new BlockTask(x, y + 1, z - 1, bannerMat, k));

      // Armory along the west wall.
      t.add(new BlockTask(x - 3, y + 1, z - 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 3, y + 1, z + 0, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 3, y + 1, z + 1, Material.ANVIL, k));
      t.add(new BlockTask(x - 3, y + 1, z + 2, Material.GRINDSTONE, "facing=east", k));
      t.add(new BlockTask(x - 3, y + 1, z + 3, Material.SMITHING_TABLE, k));

      // Officer bunks along the east wall.
      addBed(t, x + 3, y + 1, z + 0, Material.BLUE_BED, BlockFace.NORTH, k);
      addBed(t, x + 3, y + 1, z + 2, Material.GRAY_BED, BlockFace.NORTH, k);
      t.add(new BlockTask(x + 3, y + 1, z + 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));

      // Orders and notices.
      t.add(new BlockTask(x - 1, y + 2, z - 1, p.wallSign, "facing=south", k, null, SignRole.NOTICE_DIPLOMACY));
      t.add(new BlockTask(x + 1, y + 2, z - 1, p.wallSign, "facing=south", k, null, SignRole.NOTICE_POLITICS));
      t.add(new BlockTask(x - 2, y + 2, z + 3, p.wallSign, "facing=north", k, null, SignRole.NOTICE_WANTED));
      t.add(new BlockTask(x + 2, y + 2, z + 3, p.wallSign, "facing=north", k, null, SignRole.NOTICE_DECREES));

      civicLantern(t, x + 0, y + 7, z + 0, 1, k);
      civicLantern(t, x - 2, y + 7, z + 2, 1, k);
      civicLantern(t, x + 2, y + 7, z + 2, 1, k);
   }

   private static void buildBuildersHq(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind k = StructureKind.HALL;
      padFloor(world, t, x, y, z, 6, 5, p.plank, p.stone, k);

      for (int dx = -6; dx <= 6; dx++) {
         for (int dz = -5; dz <= 5; dz++) {
            if (Math.abs(dx) == 6 || Math.abs(dz) == 5) {
               setTask(t, x + dx, y, z + dz, p.stoneBrick, k);
            }
         }
      }

      for (int dy = 1; dy <= 5; dy++) {
         for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 2; dz++) {
               boolean edge = Math.abs(dx) == 4 || dz == -4 || dz == 2;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 4 && (dz == -4 || dz == 2);
               if (dz == 2 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean win = dy == 3
                  && (Math.abs(dx) == 4 && (dz == -2 || dz == 0) || dz == -4 && Math.abs(dx) == 2 || dz == 2 && Math.abs(dx) == 2);
               Material mat;
               if (corner || dy == 5 || dz == 2 && dx == 0 && dy == 3) {
                  mat = p.log;
               } else if (win) {
                  mat = Material.GLASS;
               } else if (dy == 1) {
                  mat = p.stoneBrick;
               } else {
                  mat = p.plank;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, k));
            }
         }
      }
      addDoor(t, x, y + 1, z + 2, p.door, BlockFace.SOUTH, k);

      for (int dx = -4; dx <= 4; dx++) {
         for (int dz = -4; dz <= 2; dz++) {
            setTask(t, x + dx, y + 6, z + dz, p.plank, k);
         }
      }
      fillGableX(t, x, y + 6, z - 1, 3, -4, p.plank, k);
      fillGableX(t, x, y + 6, z - 1, 3, 4, p.plank, k);
      addGableRoofX(t, x, y + 6, z - 1, 3, -5, 5, p.woodStair, p.darkSlab, p.log, k);
      setTask(t, x + 4, y + 8, z - 1, Material.GLASS, k);
      setTask(t, x - 4, y + 8, z - 1, Material.GLASS, k);

      int tx = 5;
      int tzc = -2;
      for (int dy = 1; dy <= 12; dy++) {
         for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
               boolean edge = Math.abs(ox) == 1 || Math.abs(oz) == 1;
               boolean corner = Math.abs(ox) == 1 && Math.abs(oz) == 1;
               boolean slit = edge && Math.abs(ox) + Math.abs(oz) == 1 && (dy == 7 || dy == 10);
               Material mat;
               if (!edge) {
                  mat = p.stoneBrick;
               } else if (corner) {
                  mat = p.log;
               } else if (slit) {
                  mat = Material.IRON_BARS;
               } else if (dy == 12) {
                  mat = p.polishedStone;
               } else {
                  mat = p.stoneBrick;
               }
               t.add(new BlockTask(x + tx + ox, y + dy, z + tzc + oz, mat, k));
            }
         }
      }
      for (int ox = -1; ox <= 1; ox++) {
         for (int oz = -1; oz <= 1; oz++) {
            setTask(t, x + tx + ox, y + 12, z + tzc + oz, p.polishedStone, k);
         }
      }
      addSteppedSpire(t, x + tx, y + 13, z + tzc, 1, p.darkSlab, p.polishedStone, k);
      t.add(new BlockTask(x + tx, y + 15, z + tzc, bannerMat, k));

      t.add(new BlockTask(x + tx, y + 11, z, p.log, k));
      t.add(new BlockTask(x + tx, y + 11, z + 1, p.log, k));
      t.add(new BlockTask(x + tx, y + 10, z + 1, Material.IRON_CHAIN, k));
      t.add(new BlockTask(x + tx, y + 9, z + 1, Material.IRON_CHAIN, k));
      t.add(new BlockTask(x + tx, y + 8, z + 1, p.log, k));

      for (int px : new int[]{-4, 4}) {
         for (int dy = 1; dy <= 4; dy++) {
            t.add(new BlockTask(x + px, y + dy, z + 5, p.log, k));
         }
      }
      for (int dx = -4; dx <= 4; dx++) {
         t.add(new BlockTask(x + dx, y + 4, z + 5, p.log, k));
         t.add(new BlockTask(x + dx, y + 5, z + 5, p.darkSlab, k));
      }

      setTask(t, x - 5, y + 1, z + 1, p.log, k);
      setTask(t, x - 5, y + 2, z + 1, p.log, k);
      setTask(t, x - 5, y + 1, z + 2, p.plank, k);
      setTask(t, x + 5, y + 1, z + 1, p.stoneBrick, k);
      setTask(t, x + 5, y + 2, z + 1, p.stoneBrick, k);
      setTask(t, x + 5, y + 1, z + 2, p.stone, k);
      // ---- INTERIOR (owner: interior agent) ----
      // Drafting hall: plan table across the back with stools facing it, reference shelving behind.
      for (int dx = -1; dx <= 1; dx++) {
         t.add(new BlockTask(x + dx, y + 1, z - 2, Material.CARTOGRAPHY_TABLE, k));
      }

      for (int dx = -2; dx <= 2; dx++) {
         if (dx == 0) {
            t.add(new BlockTask(x, y + 1, z - 3, Material.LECTERN, k));
         } else {
            t.add(new BlockTask(x + dx, y + 1, z - 3, Material.BOOKSHELF, k));
            t.add(new BlockTask(x + dx, y + 2, z - 3, Material.BOOKSHELF, k));
         }
      }

      t.add(new BlockTask(x + 3, y + 1, z - 3, p.log, k));
      t.add(new BlockTask(x + 3, y + 2, z - 3, p.log, k));

      // Stools at the drafting table (facing north, toward the plans).
      t.add(new BlockTask(x - 1, y + 1, z - 1, p.woodStair, "facing=south,half=bottom", k));
      t.add(new BlockTask(x + 1, y + 1, z - 1, p.woodStair, "facing=south,half=bottom", k));

      // Workshop bay along the east wall.
      t.add(new BlockTask(x + 2, y + 1, z - 2, Material.CRAFTING_TABLE, k));
      t.add(new BlockTask(x + 3, y + 1, z - 2, Material.STONECUTTER, k));
      t.add(new BlockTask(x + 2, y + 1, z - 1, Material.SMITHING_TABLE, k));
      t.add(new BlockTask(x + 3, y + 1, z - 1, Material.ANVIL, k));
      t.add(new BlockTask(x + 3, y + 1, z + 0, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 3, y + 1, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));

      // Store along the west wall and the foreman's bunk in the front corner.
      t.add(new BlockTask(x - 3, y + 1, z - 3, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 3, y + 1, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      addBed(t, x - 3, y + 1, z + 0, Material.BROWN_BED, BlockFace.NORTH, k);
      t.add(new BlockTask(x - 3, y + 1, z + 1, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 2, y + 1, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));

      // Build notices on the inner front wall.
      t.add(new BlockTask(x - 2, y + 2, z + 1, p.wallSign, "facing=north", k, null, SignRole.NOTICE_BUILDS));
      t.add(new BlockTask(x + 2, y + 2, z + 1, p.wallSign, "facing=north", k, null, SignRole.NOTICE_POLITICS));

      civicLantern(t, x + 0, y + 6, z + 0, 1, k);
      civicLantern(t, x - 2, y + 6, z - 1, 1, k);
      civicLantern(t, x + 2, y + 6, z - 1, 1, k);
   }

   private static void civicPad(
      World world, List<BlockTask> t, int x, int y, int z, int halfX, int halfZ, Material floor, Material border, Material foundation, StructureKind kind
   ) {
      for (int dx = -halfX - 1; dx <= halfX + 1; dx++) {
         for (int dz = -halfZ - 1; dz <= halfZ + 1; dz++) {
            boolean out = Math.abs(dx) > halfX || Math.abs(dz) > halfZ;
            t.add(new BlockTask(x + dx, y - 1, z + dz, foundation, StructureKind.BUILDING));
            addFoundation(world, t, x + dx, y - 2, z + dz, foundation);
            if (!out) {
               boolean rim = Math.abs(dx) == halfX || Math.abs(dz) == halfZ;
               t.add(new BlockTask(x + dx, y, z + dz, rim ? border : floor, kind));
            }
         }
      }
   }

   private static void putTask(List<BlockTask> t, int bx, int by, int bz, Material mat, String data, StructureKind kind) {
      t.removeIf(task -> task.x() == bx && task.y() == by && task.z() == bz);
      t.add(new BlockTask(bx, by, bz, mat, data, kind));
   }

   private static boolean inOct(int r, int dx, int dz) {
      int ax = Math.abs(dx);
      int az = Math.abs(dz);
      return Math.max(ax, az) <= r && ax + az <= r + Math.max(1, r / 2);
   }

   private static void hallRoofX(
      List<BlockTask> t, int x, int topY, int z, int hz, int xLo, int xHi,
      Material stair, Material ridge, Material gable, StructureKind kind
   ) {
      int span = hz + 1;
      for (int dz = -span; dz <= span; dz++) {
         int layerY = topY + (span - Math.abs(dz));
         for (int dx = xLo - 1; dx <= xHi + 1; dx++) {
            boolean eaveEnd = dx == xLo - 1 || dx == xHi + 1;
            if (dz == 0) {
               putTask(t, x + dx, layerY - 1, z, gable, null, kind);
               putTask(t, x + dx, layerY, z, ridge, null, kind);
            } else {
               String face = dz < 0 ? "south" : "north";
               putTask(t, x + dx, layerY, z + dz, stair, "facing=" + face + ",half=bottom", kind);
               if (eaveEnd && Math.abs(dz) < span) {
                  String inv = dz < 0 ? "north" : "south";
                  putTask(t, x + dx, layerY - 1, z + dz, stair, "facing=" + inv + ",half=top", kind);
               }
            }
         }
      }
      for (int gx : new int[]{xLo, xHi}) {
         for (int dz = -hz; dz <= hz; dz++) {
            int top = topY + (span - Math.abs(dz)) - 1;
            for (int yy = topY; yy <= top; yy++) {
               putTask(t, x + gx, yy, z + dz, gable, null, kind);
            }
         }
      }
   }

   private static void hallRoofZ(
      List<BlockTask> t, int x, int topY, int z, int hx, int zLo, int zHi,
      Material stair, Material ridge, Material gable, StructureKind kind
   ) {
      int span = hx + 1;
      for (int dx = -span; dx <= span; dx++) {
         int layerY = topY + (span - Math.abs(dx));
         for (int dz = zLo - 1; dz <= zHi + 1; dz++) {
            boolean eaveEnd = dz == zLo - 1 || dz == zHi + 1;
            if (dx == 0) {
               putTask(t, x, layerY - 1, z + dz, gable, null, kind);
               putTask(t, x, layerY, z + dz, ridge, null, kind);
            } else {
               String face = dx < 0 ? "east" : "west";
               putTask(t, x + dx, layerY, z + dz, stair, "facing=" + face + ",half=bottom", kind);
               if (eaveEnd && Math.abs(dx) < span) {
                  String inv = dx < 0 ? "west" : "east";
                  putTask(t, x + dx, layerY - 1, z + dz, stair, "facing=" + inv + ",half=top", kind);
               }
            }
         }
      }
      for (int gz : new int[]{zLo, zHi}) {
         for (int dx = -hx; dx <= hx; dx++) {
            int top = topY + (span - Math.abs(dx)) - 1;
            for (int yy = topY; yy <= top; yy++) {
               putTask(t, x + dx, yy, z + gz, gable, null, kind);
            }
         }
      }
   }

   private static void lampPost(World world, List<BlockTask> t, int bx, int by, int bz, Material base, Material post, Material lantern, StructureKind kind) {
      addFoundation(world, t, bx, by - 1, bz, base);
      t.add(new BlockTask(bx, by, bz, base, kind));
      t.add(new BlockTask(bx, by + 1, bz, post, kind));
      t.add(new BlockTask(bx, by + 2, bz, lantern, kind));
   }


   private static void buildMagistrateOffice(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      civicPad(world, t, x, y, z, 4, 4, p.polishedStone, p.stoneBrick, p.stone, kind);
      Material roofStair = matchingStairFor(p.darkSlab, p.plank);

      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
               boolean edge = Math.abs(dx) == 3 || Math.abs(dz) == 3;
               if (!edge || dz == 3 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
               boolean win = dy == 2
                  && (dz == 3 && Math.abs(dx) == 2 || dz == -3 && dx == 0 || Math.abs(dx) == 3 && dz == 0);
               Material mat;
               if (corner) {
                  mat = p.polishedStone;
               } else if (dy == 1) {
                  mat = p.stone;
               } else if (win) {
                  mat = Material.GLASS;
               } else {
                  mat = p.stoneBrick;
               }
               putTask(t, x + dx, y + dy, z + dz, mat, null, kind);
            }
         }
      }
      addDoor(t, x, y + 1, z + 3, p.door, BlockFace.SOUTH, kind);

      for (int dy = 4; dy <= 6; dy++) {
         for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               boolean edge = Math.abs(dx) == 4 || Math.abs(dz) == 4;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 4 && Math.abs(dz) == 4;
               boolean mid = Math.abs(dz) == 4 && dx == 0 || Math.abs(dx) == 4 && dz == 0;
               boolean win = dy == 5 && (Math.abs(dz) == 4 && Math.abs(dx) == 2 || Math.abs(dx) == 4 && Math.abs(dz) == 1);
               Material mat;
               if (corner || mid || dy == 6) {
                  mat = p.log;
               } else if (win) {
                  mat = Material.GLASS;
               } else {
                  mat = p.plank;
               }
               putTask(t, x + dx, y + dy, z + dz, mat, null, kind);
            }
         }
      }
      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            putTask(t, x + dx, y + 4, z + dz, p.plank, null, kind);
         }
      }

      for (int dx = -5; dx <= 5; dx++) {
         for (int dz = -5; dz <= 5; dz++) {
            int ad = Math.abs(dz);
            int ry = ad == 5 ? 7 : ad == 4 ? 8 : ad == 3 ? 9 : ad == 2 ? 10 : ad == 1 ? 11 : 12;
            if (ad == 2) {
               putTask(t, x + dx, y + ry, z + dz, p.darkSlab, null, kind);
            } else if (ad == 0) {
               putTask(t, x + dx, y + ry - 1, z, p.plank, null, kind);
               putTask(t, x + dx, y + ry, z, p.darkSlab, null, kind);
            } else {
               String face = dz < 0 ? "south" : "north";
               putTask(t, x + dx, y + ry, z + dz, roofStair, "facing=" + face + ",half=bottom", kind);
            }
         }
      }
      for (int gx : new int[]{-4, 4}) {
         for (int dz = -4; dz <= 4; dz++) {
            int ad = Math.abs(dz);
            int top = (ad == 4 ? 8 : ad == 3 ? 9 : ad == 2 ? 10 : ad == 1 ? 11 : 12) - 1;
            for (int yy = 7; yy <= top; yy++) {
               putTask(t, x + gx, y + yy, z + dz, p.plank, null, kind);
            }
         }
      }
      for (int yy = 7; yy <= 12; yy++) {
         putTask(t, x + 2, y + yy, z - 2, p.stone, null, kind);
      }
      putTask(t, x + 2, y + 13, z - 2, p.stoneBrick, null, kind);

      putTask(t, x - 1, y + 13, z, p.stoneBrick, null, kind);
      putTask(t, x + 1, y + 13, z, p.stoneBrick, null, kind);
      for (int dx = -1; dx <= 1; dx++) {
         putTask(t, x + dx, y + 14, z, p.darkSlab, null, kind);
      }
      putTask(t, x, y + 15, z, p.polishedStone, null, kind);
      t.add(new BlockTask(x, y + 16, z, bannerMat, StructureKind.BANNER));

      lampPost(world, t, x - 3, y, z + 4, p.stoneBrick, p.fence, Material.LANTERN, kind);
      lampPost(world, t, x + 3, y, z + 4, p.stoneBrick, p.fence, Material.LANTERN, kind);
      t.add(new BlockTask(x - 2, y + 1, z + 4, p.wallSign, "facing=south", kind, null, SignRole.NOTICE_POLITICS));
      t.add(new BlockTask(x + 2, y + 1, z + 4, p.wallSign, "facing=south", kind, null, SignRole.NOTICE_WANTED));
            // interior: ground-floor public office (5x5) and records attic above (7x7)
            for (int yy = 1; yy <= 4; yy++) {
               putTask(t, x - 2, y + yy, z - 2, Material.LADDER, "facing=west", kind);
            }
            putTask(t, x, y + 1, z - 2, Material.LECTERN, null, kind);
            putTask(t, x + 1, y + 1, z - 2, Material.BOOKSHELF, null, kind);
            putTask(t, x + 2, y + 1, z - 2, Material.BOOKSHELF, null, kind);
            t.add(new BlockTask(x + 2, y + 1, z - 1, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x - 2, y + 1, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            putTask(t, x + 2, y + 1, z, p.woodStair, "facing=south,half=bottom", kind);
            putTask(t, x + 2, y + 1, z + 1, p.woodStair, "facing=south,half=bottom", kind);
            putTask(t, x, y + 3, z, Material.LANTERN, "hanging=true", kind);
            putTask(t, x, y + 3, z + 1, Material.LANTERN, "hanging=true", kind);
            // upper room: records attic
            putTask(t, x - 1, y + 5, z - 3, Material.BOOKSHELF, null, kind);
            putTask(t, x, y + 5, z - 3, Material.BOOKSHELF, null, kind);
            putTask(t, x + 1, y + 5, z - 3, Material.BOOKSHELF, null, kind);
            putTask(t, x + 2, y + 5, z - 3, Material.BOOKSHELF, null, kind);
            t.add(new BlockTask(x + 3, y + 5, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x + 3, y + 5, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            putTask(t, x - 1, y + 5, z, p.slab, null, kind);
            putTask(t, x, y + 5, z, p.slab, null, kind);
            putTask(t, x + 1, y + 5, z, p.slab, null, kind);
            putTask(t, x - 1, y + 5, z + 1, p.woodStair, "facing=south,half=bottom", kind);
            putTask(t, x + 1, y + 5, z + 1, p.woodStair, "facing=south,half=bottom", kind);
            civicLantern(t, x, y + 11, z, 1, kind);
            civicLantern(t, x, y + 10, z - 2, 0, kind);
            civicLantern(t, x, y + 10, z + 2, 0, kind);
   }

   // hexastyle temple-front assize hall: columned portico, pediment, hipped slate roof, apse-like rear bay

   private static void buildCourthouse(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      civicPad(world, t, x, y, z, 5, 6, p.polishedStone, p.stoneBrick, p.stone, kind);

      for (int dy = 1; dy <= 6; dy++) {
         for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -5; dz <= 3; dz++) {
               boolean edge = Math.abs(dx) == 4 || dz == -5 || dz == 3;
               if (!edge || dz == 3 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 4 && (dz == -5 || dz == 3);
               boolean jamb = dz == 3 && Math.abs(dx) == 1 && dy <= 5;
               boolean pilaster = (Math.abs(dx) == 2 && (dz == 3 || dz == -5) || (dz == -1 && Math.abs(dx) == 4));
               boolean win = dy >= 2 && dy <= 4 && !jamb && !pilaster
                  && (dz == 3 && Math.abs(dx) == 2 || dz == -5 && (Math.abs(dx) == 2 || dx == 0)
                     || Math.abs(dx) == 4 && (dz == -3 || dz == -1 || dz == 1));
               Material mat;
               if (corner || pilaster || (jamb && dy >= 3)) {
                  mat = p.polishedStone;
               } else if (dy == 1) {
                  mat = p.stone;
               } else if (dy == 6) {
                  mat = p.polishedStone;
               } else if (win) {
                  mat = Material.GLASS;
               } else {
                  mat = p.stoneBrick;
               }
               if (Math.abs(dx) == 2 && (dz == 3 || dz == -5) && win) {
                  mat = Material.GLASS;
               }
               putTask(t, x + dx, y + dy, z + dz, mat, null, kind);
            }
         }
      }
      addDoor(t, x, y + 1, z + 3, p.door, BlockFace.SOUTH, kind);

      putTask(t, x, y + 3, z + 3, p.polishedStone, null, kind);
      putTask(t, x, y + 4, z + 3, Material.GLASS, null, kind);
      putTask(t, x, y + 5, z + 3, Material.GLASS, null, kind);
      for (int side : new int[]{-1, 1}) {
         putTask(t, x + side * 3, y + 1, z + 4, p.stoneBrick, null, kind);
         putTask(t, x + side * 3, y + 2, z + 4, p.polishedStone, null, kind);
         putTask(t, x + side * 3, y + 3, z + 4, p.polishedStone, null, kind);
         t.add(new BlockTask(x + side * 3, y + 4, z + 4, Material.LANTERN, kind));
         t.add(new BlockTask(x + side * 2, y + 1, z + 4, bannerMat, StructureKind.BANNER));
      }

      buildHipRoof(t, x, y + 7, z - 1, 5, 5, p.darkSlab, p.polishedStone, kind);

      t.add(new BlockTask(x - 3, y + 1, z + 4, p.wallSign, "facing=south", kind, null, SignRole.NOTICE_WANTED));
      t.add(new BlockTask(x + 3, y + 1, z + 4, p.wallSign, "facing=south", kind, null, SignRole.NOTICE_POLITICS));
            // interior: courtroom with a judge's dais at the north end and public benches facing it
            for (int dx = -2; dx <= 2; dx++) {
               putTask(t, x + dx, y + 1, z - 4, p.stoneBrick, null, kind);
            }
            putTask(t, x, y + 2, z - 4, p.woodStair, "facing=north,half=bottom", kind);
            putTask(t, x - 1, y + 2, z - 4, p.slab, null, kind);
            putTask(t, x + 1, y + 2, z - 4, p.slab, null, kind);
            putTask(t, x - 2, y + 2, z - 4, Material.BOOKSHELF, null, kind);
            putTask(t, x + 2, y + 2, z - 4, Material.BOOKSHELF, null, kind);
            putTask(t, x + 2, y + 1, z - 3, Material.LECTERN, null, kind);
            putTask(t, x - 2, y + 1, z - 3, p.slab, null, kind);
            for (int dz = -2; dz <= 0; dz++) {
               for (int dx : new int[]{-3, -2, -1, 1, 2, 3}) {
                  putTask(t, x + dx, y + 1, z + dz, p.woodStair, "facing=south,half=bottom", kind);
               }
            }
            putTask(t, x - 3, y + 1, z + 1, Material.BOOKSHELF, null, kind);
            putTask(t, x - 3, y + 1, z + 2, Material.BOOKSHELF, null, kind);
            t.add(new BlockTask(x + 3, y + 1, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x + 3, y + 1, z + 2, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            putTask(t, x, y + 6, z - 2, Material.LANTERN, "hanging=true", kind);
            putTask(t, x - 2, y + 6, z + 1, Material.LANTERN, "hanging=true", kind);
            putTask(t, x + 2, y + 6, z + 1, Material.LANTERN, "hanging=true", kind);
   }

   // Flemish civic hall: steep gabled roof with dormers and a tall corner clock tower with spire

   private static void buildTownHall(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      civicPad(world, t, x, y, z, 5, 8, p.polishedStone, p.stoneBrick, p.stone, kind);
      Material roofStair = matchingStairFor(p.darkSlab, p.stoneBrick);

      for (int dy = 1; dy <= 6; dy++) {
         for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               boolean edge = Math.abs(dx) == 5 || Math.abs(dz) == 4;
               if (!edge || dz == 4 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 5 && Math.abs(dz) == 4;
               boolean jamb = dz == 4 && Math.abs(dx) == 1 && dy <= 4;
               boolean win = dy >= 2 && dy <= 3 && !jamb
                  && (dz == 4 && Math.abs(dx) == 2 || dz == 4 && Math.abs(dx) == 4
                     || dz == -4 && (dx == -4 || dx == -2 || dx == 0 || dx == 2 || dx == 4)
                     || Math.abs(dx) == 5 && (dz == -2 || dz == 0 || dz == 2));
               Material mat;
               if (corner || jamb) {
                  mat = p.polishedStone;
               } else if (dy == 1) {
                  mat = p.stone;
               } else if (dy == 6) {
                  mat = p.polishedStone;
               } else if (win) {
                  mat = Material.GLASS;
               } else {
                  mat = p.stoneBrick;
               }
               putTask(t, x + dx, y + dy, z + dz, mat, null, kind);
            }
         }
      }
      addDoor(t, x, y + 1, z + 4, p.door, BlockFace.SOUTH, kind);

      hallRoofX(t, x, y + 6, z, 4, -5, 5, roofStair, p.darkSlab, p.stoneBrick, kind);
      putTask(t, x, y + 12, z, p.polishedStone, null, kind);
      t.add(new BlockTask(x, y + 13, z, bannerMat, StructureKind.BANNER));

      for (int dx : new int[]{-2, 2}) {
         for (int yy = y + 8; yy <= y + 9; yy++) {
            putTask(t, x + dx - 1, yy, z + 3, p.plank, null, kind);
            putTask(t, x + dx + 1, yy, z + 3, p.plank, null, kind);
            putTask(t, x + dx, yy, z + 3, Material.GLASS, null, kind);
            putTask(t, x + dx - 1, yy, z + 2, p.plank, null, kind);
            putTask(t, x + dx, yy, z + 2, p.plank, null, kind);
            putTask(t, x + dx + 1, yy, z + 2, p.plank, null, kind);
         }
         for (int ddx = -1; ddx <= 1; ddx++) {
            for (int dz = 2; dz <= 4; dz++) {
               putTask(t, x + dx + ddx, y + 10, z + dz, p.darkSlab, null, kind);
            }
         }
      }

      int tx = x - 3;
      int tz = z + 6;
      for (int dy = 1; dy <= 6; dy++) {
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
               Material mat = dy == 1 ? p.stone : (corner ? p.polishedStone : p.stoneBrick);
               putTask(t, tx + dx, y + dy, tz + dz, mat, null, kind);
            }
         }
      }
      for (int dy = 7; dy <= 14; dy++) {
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
               boolean faceMid = (dx == 0 && Math.abs(dz) == 2) || (dz == 0 && Math.abs(dx) == 2);
               Material mat;
               if (corner || dy == 14 || dy == 7) {
                  mat = p.polishedStone;
               } else if (faceMid && (dy == 8 || dy == 9)) {
                  mat = Material.GLASS;
               } else {
                  mat = p.stoneBrick;
               }
               putTask(t, tx + dx, y + dy, tz + dz, mat, null, kind);
            }
         }
      }
      putTask(t, tx, y + 11, tz + 2, Material.TARGET, null, kind);
      putTask(t, tx + 2, y + 11, tz, Material.TARGET, null, kind);
      putTask(t, tx - 2, y + 11, tz, Material.TARGET, null, kind);

      for (int dy = 15; dy <= 17; dy++) {
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
               Material mat = corner ? p.polishedStone : (Math.abs(dx) <= 1 && Math.abs(dz) <= 1 ? Material.IRON_BARS : p.stoneBrick);
               putTask(t, tx + dx, y + dy, tz + dz, mat, null, kind);
            }
         }
      }
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            putTask(t, tx + dx, y + 18, tz + dz, (Math.abs(dx) == 2 || Math.abs(dz) == 2) ? p.polishedStone : p.stoneBrick, null, kind);
         }
      }
      for (int[] layer : new int[][]{{2, 19}, {1, 20}, {0, 21}}) {
         int r = layer[0];
         for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
               putTask(t, tx + dx, y + layer[1], tz + dz, p.darkSlab, null, kind);
            }
         }
      }
      putTask(t, tx, y + 22, tz, p.polishedStone, null, kind);
      t.add(new BlockTask(tx, y + 23, tz, bannerMat, StructureKind.BANNER));

      for (int dx : new int[]{2, 4}) {
         t.add(new BlockTask(x + dx, y + 1, z + 5, p.wallSign, "facing=south", kind, null, dx == 2 ? SignRole.NOTICE_DECREES : SignRole.NOTICE_BUILDS));
      }
      lampPost(world, t, x + 5, y, z + 5, p.stoneBrick, p.fence, Material.LANTERN, kind);
            // interior: assembly hall with a speaker's dais at the north end, benches facing it
            for (int dx = -2; dx <= 2; dx++) {
               putTask(t, x + dx, y + 1, z - 3, p.stoneBrick, null, kind);
            }
            putTask(t, x, y + 2, z - 3, Material.LECTERN, null, kind);
            putTask(t, x - 2, y + 2, z - 3, p.woodStair, "facing=north,half=bottom", kind);
            putTask(t, x + 2, y + 2, z - 3, p.woodStair, "facing=north,half=bottom", kind);
            t.add(new BlockTask(x - 3, y + 1, z - 3, bannerMat, StructureKind.BANNER));
            t.add(new BlockTask(x + 3, y + 1, z - 3, bannerMat, StructureKind.BANNER));
            putTask(t, x + 3, y + 1, z - 2, Material.LECTERN, null, kind);
            for (int dz = 0; dz <= 2; dz++) {
               for (int dx : new int[]{-4, -3, -2, -1, 1, 2, 3, 4}) {
                  putTask(t, x + dx, y + 1, z + dz, p.woodStair, "facing=south,half=bottom", kind);
               }
            }
            t.add(new BlockTask(x - 4, y + 1, z - 2, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x + 4, y + 1, z - 2, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.GRANARY));
            putTask(t, x - 2, y + 9, z, Material.LANTERN, "hanging=true", kind);
            putTask(t, x + 2, y + 9, z, Material.LANTERN, "hanging=true", kind);
            putTask(t, x - 2, y + 8, z + 2, Material.LANTERN, "hanging=true", kind);
            putTask(t, x + 2, y + 8, z + 2, Material.LANTERN, "hanging=true", kind);
   }

   // octagonal council chamber with a steep eight-sided spire and corner pinnacles

   private static void buildCouncilHall(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      civicPad(world, t, x, y, z, 7, 7, p.polishedStone, p.stoneBrick, p.stone, kind);

      for (int dy = 1; dy <= 6; dy++) {
         for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
               if (!(inOct(6, dx, dz) && !inOct(5, dx, dz))) {
                  continue;
               }
               if (dz == 6 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean pier = Math.abs(dx) == Math.abs(dz) || dx == 0 || dz == 0;
               Material mat;
               if (dy == 1) {
                  mat = p.stone;
               } else if (dy == 6) {
                  mat = p.polishedStone;
               } else if (pier) {
                  mat = p.polishedStone;
               } else if (dy >= 2 && dy <= 4) {
                  mat = Material.GLASS;
               } else {
                  mat = p.stoneBrick;
               }
               putTask(t, x + dx, y + dy, z + dz, mat, null, kind);
            }
         }
      }
      putTask(t, x, y + 3, z + 6, p.polishedStone, null, kind);
      addDoor(t, x, y + 1, z + 6, p.door, BlockFace.SOUTH, kind);

      for (int k = 0; k <= 7; k++) {
         int r = 7 - k;
         for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
               if (inOct(r, dx, dz)) {
                  putTask(t, x + dx, y + 7 + k, z + dz, p.darkSlab, null, kind);
               }
            }
         }
      }
      putTask(t, x, y + 15, z, p.polishedStone, null, kind);
      t.add(new BlockTask(x, y + 16, z, bannerMat, StructureKind.BANNER));

      for (int sx : new int[]{-5, 5}) {
         for (int sz : new int[]{-5, 5}) {
            for (int yy = 8; yy <= 10; yy++) {
               putTask(t, x + sx, y + yy, z + sz, p.polishedStone, null, kind);
            }
            putTask(t, x + sx, y + 11, z + sz, p.darkSlab, null, kind);
         }
      }

      for (int side : new int[]{-3, 3}) {
         lampPost(world, t, x + side, y, z + 7, p.stoneBrick, p.fence, Material.LANTERN, kind);
      }
      t.add(new BlockTask(x - 2, y + 2, z + 7, p.wallSign, "facing=south", kind, null, SignRole.NOTICE_POLITICS));
      t.add(new BlockTask(x + 2, y + 2, z + 7, p.wallSign, "facing=south", kind, null, SignRole.NOTICE_DECREES));
            // interior: octagonal council chamber with a ring table, inward-facing chairs and a president's lectern
            for (int dx = -2; dx <= 2; dx++) {
               for (int dz = -2; dz <= 2; dz++) {
                  if (Math.max(Math.abs(dx), Math.abs(dz)) == 2) {
                     putTask(t, x + dx, y + 1, z + dz, p.slab, null, kind);
                  }
               }
            }
            putTask(t, x, y + 1, z, Material.LANTERN, null, kind);
            for (int dz : new int[]{-1, 0, 1}) {
               putTask(t, x - 3, y + 1, z + dz, p.woodStair, "facing=west,half=bottom", kind);
               putTask(t, x + 3, y + 1, z + dz, p.woodStair, "facing=east,half=bottom", kind);
            }
            for (int dx : new int[]{-1, 1}) {
               putTask(t, x + dx, y + 1, z - 3, p.woodStair, "facing=north,half=bottom", kind);
               putTask(t, x + dx, y + 1, z + 3, p.woodStair, "facing=south,half=bottom", kind);
            }
            putTask(t, x, y + 1, z - 3, Material.LECTERN, null, kind);
            t.add(new BlockTask(x, y + 1, z - 4, bannerMat, StructureKind.BANNER));
            int[][] shelfSpots = {{4, 3}, {-4, 3}, {4, -3}, {-4, -3}, {3, 4}, {-3, 4}};
            for (int[] spot : shelfSpots) {
               putTask(t, x + spot[0], y + 1, z + spot[1], Material.BOOKSHELF, null, kind);
            }
            t.add(new BlockTask(x + 2, y + 1, z + 5, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x - 2, y + 1, z + 5, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            putTask(t, x, y + 6, z, Material.LANTERN, "hanging=true", kind);
            putTask(t, x - 3, y + 6, z, Material.LANTERN, "hanging=true", kind);
            putTask(t, x + 3, y + 6, z, Material.LANTERN, "hanging=true", kind);
            putTask(t, x, y + 6, z - 3, Material.LANTERN, "hanging=true", kind);
            putTask(t, x, y + 6, z + 3, Material.LANTERN, "hanging=true", kind);
   }

   // domed senate house: wide basilica, hexastyle portico, octagonal lantern drum carrying a ribbed dome

   private static void buildSenateChamber(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      civicPad(world, t, x, y, z, 6, 6, p.polishedStone, p.stoneBrick, p.stone, kind);

      for (int dy = 1; dy <= 7; dy++) {
         for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               boolean edge = Math.abs(dx) == 6 || Math.abs(dz) == 4;
               if (!edge || dz == 4 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 6 && Math.abs(dz) == 4;
               boolean pilaster = Math.abs(dx) == 3 && Math.abs(dz) == 4 || Math.abs(dx) == 6 && dz == 0 || dz == 4 && Math.abs(dx) == 1 && dy <= 5;
               boolean win = dy >= 3 && dy <= 5 && !pilaster
                  && (Math.abs(dz) == 4 && Math.abs(dx) == 4 || Math.abs(dz) == 4 && Math.abs(dx) == 2
                     || Math.abs(dx) == 6 && Math.abs(dz) == 2);
               Material mat;
               if (corner || pilaster) {
                  mat = p.polishedStone;
               } else if (dy == 1) {
                  mat = p.stone;
               } else if (dy == 7) {
                  mat = p.polishedStone;
               } else if (win) {
                  mat = Material.GLASS;
               } else {
                  mat = p.stoneBrick;
               }
               putTask(t, x + dx, y + dy, z + dz, mat, null, kind);
            }
         }
      }
      putTask(t, x, y + 3, z + 4, p.polishedStone, null, kind);
      addDoor(t, x, y + 1, z + 4, p.door, BlockFace.SOUTH, kind);
      putTask(t, x, y + 4, z + 4, Material.GLASS, null, kind);
      putTask(t, x, y + 5, z + 4, Material.GLASS, null, kind);
      for (int side : new int[]{-1, 1}) {
         putTask(t, x + side * 4, y + 1, z + 5, p.stoneBrick, null, kind);
         putTask(t, x + side * 4, y + 2, z + 5, p.polishedStone, null, kind);
         putTask(t, x + side * 4, y + 3, z + 5, p.polishedStone, null, kind);
         t.add(new BlockTask(x + side * 4, y + 4, z + 5, Material.LANTERN, kind));
         t.add(new BlockTask(x + side * 2, y + 1, z + 5, bannerMat, StructureKind.BANNER));
      }

      buildHipRoof(t, x, y + 8, z, 7, 5, p.darkSlab, p.polishedStone, kind);

      for (int dy = 10; dy <= 13; dy++) {
         for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               if (!(inOct(4, dx, dz) && !inOct(3, dx, dz))) {
                  continue;
               }
               boolean pier = Math.abs(dx) == Math.abs(dz) || dx == 0 || dz == 0;
               Material mat = pier ? p.polishedStone : Material.GLASS;
               putTask(t, x + dx, y + dy, z + dz, mat, null, kind);
            }
         }
      }
      for (int k = 0; k <= 4; k++) {
         int r = 4 - k;
         for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
               if (inOct(r, dx, dz)) {
                  putTask(t, x + dx, y + 14 + k, z + dz, p.darkSlab, null, kind);
               }
            }
         }
      }
      putTask(t, x, y + 19, z, p.polishedStone, null, kind);
      putTask(t, x, y + 20, z, Material.GOLD_BLOCK, null, kind);
      t.add(new BlockTask(x, y + 21, z, bannerMat, StructureKind.BANNER));

      t.add(new BlockTask(x - 4, y + 2, z + 5, p.wallSign, "facing=south", kind, null, SignRole.NOTICE_POLITICS));
      t.add(new BlockTask(x + 4, y + 2, z + 5, p.wallSign, "facing=south", kind, null, SignRole.NOTICE_DECREES));
            // interior: tiered senate floor with a president's dais and benches flanking a central aisle
            for (int dx = -5; dx <= 5; dx++) {
               for (int dz = -3; dz <= -2; dz++) {
                  putTask(t, x + dx, y + 1, z + dz, p.stoneBrick, null, kind);
               }
            }
            putTask(t, x, y + 1, z - 2, Material.GOLD_BLOCK, null, kind);
            for (int dx = -2; dx <= 2; dx++) {
               putTask(t, x + dx, y + 2, z - 3, p.polishedStone, null, kind);
            }
            putTask(t, x, y + 3, z - 3, Material.LECTERN, null, kind);
            putTask(t, x - 2, y + 3, z - 3, p.woodStair, "facing=north,half=bottom", kind);
            putTask(t, x + 2, y + 3, z - 3, p.woodStair, "facing=north,half=bottom", kind);
            putTask(t, x - 4, y + 2, z - 3, p.slab, null, kind);
            putTask(t, x + 4, y + 2, z - 3, p.slab, null, kind);
            putTask(t, x - 5, y + 2, z - 3, Material.BOOKSHELF, null, kind);
            putTask(t, x + 5, y + 2, z - 3, Material.BOOKSHELF, null, kind);
            t.add(new BlockTask(x - 5, y + 2, z - 2, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x + 5, y + 2, z - 2, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.GRANARY));
            t.add(new BlockTask(x - 3, y + 2, z - 3, bannerMat, StructureKind.BANNER));
            t.add(new BlockTask(x + 3, y + 2, z - 3, bannerMat, StructureKind.BANNER));
            for (int dz = -1; dz <= 2; dz++) {
               for (int dx : new int[]{-4, -3, -2, -1, 1, 2, 3, 4}) {
                  putTask(t, x + dx, y + 1, z + dz, p.woodStair, "facing=south,half=bottom", kind);
               }
            }
            putTask(t, x - 2, y + 7, z, Material.LANTERN, "hanging=true", kind);
            putTask(t, x + 2, y + 7, z, Material.LANTERN, "hanging=true", kind);
            putTask(t, x - 2, y + 7, z + 2, Material.LANTERN, "hanging=true", kind);
            putTask(t, x + 2, y + 7, z + 2, Material.LANTERN, "hanging=true", kind);
            putTask(t, x, y + 7, z - 2, Material.LANTERN, "hanging=true", kind);
   }

   // castle palace: 13x13 great hall block, four corner towers, roof lantern tower and a twin-turreted gatehouse

   private static void buildGuildHall(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      civicPad(world, t, x, y, z, 6, 5, p.polishedStone, p.stoneBrick, p.stone, kind);
      Material roofStair = matchingStairFor(p.darkSlab, p.plank);

      for (int dy = 1; dy <= 4; dy++) {
         for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
               boolean edge = Math.abs(dx) == 4 || Math.abs(dz) == 3;
               if (!edge || dz == 3 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 4 && Math.abs(dz) == 3;
               boolean win = dy >= 2 && dy <= 3
                  && (Math.abs(dz) == 3 && Math.abs(dx) == 2 || Math.abs(dx) == 4 && Math.abs(dz) == 1);
               Material mat;
               if (corner) {
                  mat = p.polishedStone;
               } else if (dy == 1) {
                  mat = p.stone;
               } else if (win) {
                  mat = Material.GLASS;
               } else {
                  mat = p.stoneBrick;
               }
               putTask(t, x + dx, y + dy, z + dz, mat, null, kind);
            }
         }
      }
      addDoor(t, x, y + 1, z + 3, p.door, BlockFace.SOUTH, kind);

      for (int dx = -5; dx <= 5; dx++) {
         for (int dz = -4; dz <= 4; dz++) {
            boolean rim = Math.abs(dx) == 5 || Math.abs(dz) == 4;
            if (dx == 3 && (dz == 1 || dz == 2)) {
               continue;
            }
            putTask(t, x + dx, y + 5, z + dz, rim ? p.log : p.plank, null, kind);
         }
      }

      for (int dy = 6; dy <= 9; dy++) {
         for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               boolean edge = Math.abs(dx) == 5 || Math.abs(dz) == 4;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 5 && Math.abs(dz) == 4;
               boolean mid = Math.abs(dz) == 4 && dx == 0 || Math.abs(dx) == 5 && dz == 0;
               boolean win = dy >= 7 && dy <= 8 && Math.abs(dx) != 5
                  && (Math.abs(dz) == 4 && Math.abs(dx) == 2 || Math.abs(dz) == 4 && Math.abs(dx) == 4
                     || Math.abs(dx) == 5 && Math.abs(dz) == 2);
               Material mat;
               if (corner || mid || dy == 9) {
                  mat = p.log;
               } else if (win) {
                  mat = Material.GLASS;
               } else {
                  mat = p.plank;
               }
               putTask(t, x + dx, y + dy, z + dz, mat, null, kind);
            }
         }
      }
      putTask(t, x - 2, y + 5, z - 3, p.plank, null, kind);

      hallRoofZ(t, x, y + 9, z, 5, -4, 4, roofStair, p.darkSlab, p.plank, kind);
      putTask(t, x, y + 16, z + 4, p.log, null, kind);
      t.add(new BlockTask(x, y + 17, z + 4, bannerMat, StructureKind.BANNER));
      putTask(t, x, y + 13, z + 4, Material.GLASS, null, kind);

      int tx = x + 6;
      int tz = z + 4;
      for (int dy = 1; dy <= 9; dy++) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               boolean edge = Math.abs(dx) == 1 || Math.abs(dz) == 1;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
               boolean win = dy == 6 && (Math.abs(dx) == 1 && dz == 0 || Math.abs(dz) == 1 && dx == 0);
               Material mat;
               if (corner || dy == 9) {
                  mat = p.polishedStone;
               } else if (dy == 1) {
                  mat = p.stone;
               } else if (win) {
                  mat = Material.GLASS;
               } else {
                  mat = p.stoneBrick;
               }
               putTask(t, tx + dx, y + dy, tz + dz, mat, null, kind);
            }
         }
      }
      for (int dy = 10; dy <= 13; dy++) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               boolean edge = Math.abs(dx) == 1 || Math.abs(dz) == 1;
               if (!edge) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
               Material mat;
               if (corner) {
                  mat = p.log;
               } else if (dy == 11 && Math.abs(dx) == 1 && dz == 0) {
                  mat = Material.GLASS;
               } else {
                  mat = p.plank;
               }
               putTask(t, tx + dx, y + dy, tz + dz, mat, null, kind);
            }
         }
      }
      addPointedSpire(t, tx, y + 14, tz, p.darkSlab, p.polishedStone, bannerMat, kind);

      t.add(new BlockTask(x - 2, y + 1, z + 4, p.wallSign, "facing=south", kind, null, SignRole.NOTICE_BUILDS));
      t.add(new BlockTask(x + 2, y + 1, z + 4, p.wallSign, "facing=south", kind, null, SignRole.MARKET_PRICE));
      lampPost(world, t, x - 5, y, z + 4, p.stoneBrick, p.fence, Material.LANTERN, kind);
      t.add(new BlockTask(x, y + 4, z + 4, Material.LANTERN, "hanging=true", kind));
            // interior: ground-floor trading hall (7x5) and upper guild council room (9x7), joined by a ladder
            for (int yy = 1; yy <= 5; yy++) {
               putTask(t, x + 3, y + yy, z + 1, Material.LADDER, "facing=east", kind);
            }
            putTask(t, x + 3, y + 5, z + 2, p.plank, null, kind);
            putTask(t, x - 3, y + 1, z - 2, Material.CARTOGRAPHY_TABLE, null, kind);
            t.add(new BlockTask(x - 2, y + 1, z - 2, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.MARKET));
            putTask(t, x - 1, y + 1, z - 2, p.slab, null, kind);
            putTask(t, x, y + 1, z - 2, Material.LECTERN, null, kind);
            putTask(t, x + 1, y + 1, z - 2, p.slab, null, kind);
            t.add(new BlockTask(x + 2, y + 1, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            putTask(t, x + 3, y + 1, z - 2, Material.LOOM, null, kind);
            putTask(t, x - 3, y + 1, z, Material.CRAFTING_TABLE, null, kind);
            t.add(new BlockTask(x - 3, y + 1, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x + 3, y + 1, z, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.MARKET));
            t.add(new BlockTask(x - 1, y + 1, z + 2, bannerMat, StructureKind.BANNER));
            t.add(new BlockTask(x + 1, y + 1, z + 2, bannerMat, StructureKind.BANNER));
            putTask(t, x - 2, y + 4, z, Material.LANTERN, "hanging=true", kind);
            putTask(t, x + 2, y + 4, z, Material.LANTERN, "hanging=true", kind);
            putTask(t, x, y + 4, z - 1, Material.LANTERN, "hanging=true", kind);
            // upper floor: guild council chamber
            for (int dx = -2; dx <= 2; dx++) {
               putTask(t, x + dx, y + 6, z, p.slab, null, kind);
               putTask(t, x + dx, y + 6, z - 1, p.woodStair, "facing=north,half=bottom", kind);
               putTask(t, x + dx, y + 6, z + 1, p.woodStair, "facing=south,half=bottom", kind);
            }
            putTask(t, x - 3, y + 6, z, p.woodStair, "facing=west,half=bottom", kind);
            putTask(t, x - 4, y + 6, z - 3, Material.BOOKSHELF, null, kind);
            t.add(new BlockTask(x - 3, y + 6, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            putTask(t, x - 1, y + 6, z - 3, Material.LECTERN, null, kind);
            t.add(new BlockTask(x + 3, y + 6, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.GRANARY));
            t.add(new BlockTask(x + 4, y + 6, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x + 4, y + 6, z + 3, bannerMat, StructureKind.BANNER));
            civicLantern(t, x, y + 14, z, 1, kind);
            civicLantern(t, x - 2, y + 13, z, 0, kind);
            civicLantern(t, x + 2, y + 13, z, 0, kind);
   }

   // fortified treasury keep: batter-thick stone walls, crenellated deck, corner bartizans, gold-ribbed dome and a gatehouse

   private static void buildTreasuryHall(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind kind = StructureKind.HALL;
      civicPad(world, t, x, y, z, 7, 6, p.polishedStone, p.stoneBrick, p.stone, kind);

      for (int dy = 1; dy <= 6; dy++) {
         for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               boolean edge = Math.abs(dx) == 5 || Math.abs(dz) == 4;
               if (!edge || dz == 4 && dx == 0 && dy <= 2) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 5 && Math.abs(dz) == 4;
               boolean pilaster = Math.abs(dz) == 4 && Math.abs(dx) == 2 || Math.abs(dx) == 5 && Math.abs(dz) == 2;
               boolean jamb = dz == 4 && Math.abs(dx) == 1 && dy <= 4;
               boolean slit = dy >= 3 && dy <= 4 && (Math.abs(dz) == 4 && Math.abs(dx) == 4 || Math.abs(dx) == 5 && dz == 0);
               Material mat;
               if (corner || pilaster || jamb) {
                  mat = p.polishedStone;
               } else if (dy <= 2) {
                  mat = p.stone;
               } else if (dy == 6) {
                  mat = p.polishedStone;
               } else if (slit) {
                  mat = Material.IRON_BARS;
               } else {
                  mat = p.stoneBrick;
               }
               putTask(t, x + dx, y + dy, z + dz, mat, null, kind);
            }
         }
      }
      putTask(t, x, y + 3, z + 4, p.polishedStone, null, kind);
      addDoor(t, x, y + 1, z + 4, p.door, BlockFace.SOUTH, kind);

      for (int dx = -5; dx <= 5; dx++) {
         for (int dz = -4; dz <= 4; dz++) {
            putTask(t, x + dx, y + 7, z + dz, p.stoneBrick, null, kind);
         }
      }
      for (int dx = -5; dx <= 5; dx++) {
         for (int dz = -4; dz <= 4; dz++) {
            boolean rim = Math.abs(dx) == 5 || Math.abs(dz) == 4;
            if (rim) {
               putTask(t, x + dx, y + 8, z + dz, p.stoneBrick, null, kind);
               if (Math.floorMod(dx + dz, 2) == 0) {
                  putTask(t, x + dx, y + 9, z + dz, p.polishedStone, null, kind);
               }
            }
         }
      }

      for (int sx : new int[]{-6, 6}) {
         for (int sz : new int[]{-5, 5}) {
            for (int dy = 1; dy <= 9; dy++) {
               for (int dx = -1; dx <= 1; dx++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     boolean edge = Math.abs(dx) == 1 || Math.abs(dz) == 1;
                     if (!edge) {
                        continue;
                     }
                     boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
                     Material mat = corner || dy >= 8 ? p.polishedStone : (dy <= 2 ? p.stone : p.stoneBrick);
                     putTask(t, x + sx + dx, y + dy, z + sz + dz, mat, null, kind);
                  }
               }
            }
            addPointedSpire(t, x + sx, y + 10, z + sz, p.darkSlab, p.polishedStone, bannerMat, kind);
         }
      }

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            int r2 = dx * dx + dz * dz;
            if (r2 <= 5) {
               boolean rib = Math.abs(dx) == 2 && dz == 0 || dx == 0 && Math.abs(dz) == 2;
               putTask(t, x + dx, y + 8, z + dz, rib ? Material.GOLD_BLOCK : p.darkSlab, null, kind);
            }
            if (r2 <= 2) {
               putTask(t, x + dx, y + 9, z + dz, p.darkSlab, null, kind);
            }
            if (r2 <= 1) {
               putTask(t, x + dx, y + 10, z + dz, p.darkSlab, null, kind);
            }
         }
      }
      putTask(t, x, y + 11, z, Material.GOLD_BLOCK, null, kind);
      t.add(new BlockTask(x, y + 12, z, bannerMat, StructureKind.BANNER));

      for (int dy = 1; dy <= 5; dy++) {
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = 4; dz <= 6; dz++) {
               boolean edge = Math.abs(dx) == 2 || dz == 6;
               if (!edge || dz == 6 && dx == 0 && dy <= 2) {
                  continue;
               }
               if (dz == 4) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 2 && dz == 6;
               boolean win = dy >= 3 && dy <= 4 && (Math.abs(dx) == 2 && dz == 5 || dz == 6 && Math.abs(dx) == 1);
               Material mat;
               if (corner || dy == 5) {
                  mat = p.polishedStone;
               } else if (dy <= 2) {
                  mat = p.stone;
               } else if (win) {
                  mat = Material.IRON_BARS;
               } else {
                  mat = p.stoneBrick;
               }
               putTask(t, x + dx, y + dy, z + dz, mat, null, kind);
            }
         }
      }
      putTask(t, x, y + 3, z + 6, p.polishedStone, null, kind);
      addDoor(t, x, y + 1, z + 6, p.door, BlockFace.SOUTH, kind);
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = 4; dz <= 6; dz++) {
            boolean rim = Math.abs(dx) == 2 || dz == 6;
            putTask(t, x + dx, y + 6, z + dz, p.stoneBrick, null, kind);
            if (rim && Math.floorMod(dx + dz, 2) == 0) {
               putTask(t, x + dx, y + 7, z + dz, p.polishedStone, null, kind);
            }
         }
      }

      t.add(new BlockTask(x - 1, y + 2, z + 7, p.wallSign, "facing=south", kind, null, SignRole.NOTICE_DECREES));
      t.add(new BlockTask(x + 1, y + 2, z + 7, p.wallSign, "facing=south", kind, null, SignRole.NOTICE_POLITICS));
            // interior: paymaster's office at the front, iron-doored strongroom behind a partition
            for (int dx = -4; dx <= 4; dx++) {
               for (int dy = 1; dy <= 3; dy++) {
                  if (dx == 0 && dy <= 2) {
                     continue;
                  }
                  putTask(t, x + dx, y + dy, z, p.stoneBrick, null, kind);
               }
            }
            addDoor(t, x, y + 1, z, Material.IRON_DOOR, BlockFace.SOUTH, kind);
            t.add(new BlockTask(x - 3, y + 1, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x - 2, y + 1, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            putTask(t, x - 1, y + 1, z - 3, Material.GOLD_BLOCK, null, kind);
            putTask(t, x, y + 1, z - 3, Material.GOLD_BLOCK, null, kind);
            putTask(t, x + 1, y + 1, z - 3, Material.GOLD_BLOCK, null, kind);
            putTask(t, x, y + 2, z - 3, Material.GOLD_BLOCK, null, kind);
            t.add(new BlockTask(x + 2, y + 1, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x + 3, y + 1, z - 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x - 4, y + 1, z - 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            t.add(new BlockTask(x + 4, y + 1, z - 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            putTask(t, x - 2, y + 6, z - 2, Material.LANTERN, "hanging=true", kind);
            putTask(t, x + 2, y + 6, z - 2, Material.LANTERN, "hanging=true", kind);
            for (int dx = -3; dx <= 3; dx++) {
               if (dx >= -1 && dx <= 1) {
                  continue;
               }
               putTask(t, x + dx, y + 1, z + 2, p.slab, null, kind);
            }
            putTask(t, x - 2, y + 1, z + 1, Material.LECTERN, null, kind);
            t.add(new BlockTask(x + 2, y + 1, z + 1, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
            putTask(t, x - 4, y + 1, z + 1, Material.BOOKSHELF, null, kind);
            putTask(t, x + 4, y + 1, z + 1, Material.BOOKSHELF, null, kind);
            putTask(t, x + 2, y + 1, z + 3, p.woodStair, "facing=north,half=bottom", kind);
            t.add(new BlockTask(x - 4, y + 1, z + 3, bannerMat, StructureKind.BANNER));
            t.add(new BlockTask(x + 4, y + 1, z + 3, bannerMat, StructureKind.BANNER));
            putTask(t, x - 2, y + 6, z + 2, Material.LANTERN, "hanging=true", kind);
            putTask(t, x + 2, y + 6, z + 2, Material.LANTERN, "hanging=true", kind);
   }

   private static void addPointedSpire(
      List<BlockTask> t, int x, int baseY, int z, Material cap, Material finial, Material bannerMat, StructureKind kind
   ) {
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            t.add(new BlockTask(x + dx, baseY, z + dz, cap, kind));
         }
      }
      t.add(new BlockTask(x, baseY + 1, z, cap, kind));
      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         t.add(new BlockTask(x + d[0], baseY + 1, z + d[1], cap, kind));
      }
      t.add(new BlockTask(x, baseY + 2, z, cap, kind));
      t.add(new BlockTask(x, baseY + 3, z, finial, kind));
      t.add(new BlockTask(x, baseY + 4, z, bannerMat, StructureKind.BANNER));
   }

   private static void buildMemorialObelisk(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      StructureKind K = StructureKind.HALL;

      for (int dx = -4; dx <= 4; dx++) {
         for (int dz = -4; dz <= 4; dz++) {
            boolean ring = Math.abs(dx) == 4 || Math.abs(dz) == 4;
            boolean cross = dx == 0 || dz == 0;
            Material floor = ring ? p.stoneBrick : (cross ? p.polishedStone : p.stone);
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, K));
            addFoundation(world, t, x + dx, y - 2, z + dz, p.stone);
            t.add(new BlockTask(x + dx, y, z + dz, floor, K));
         }
      }
      for (int sx : new int[]{-1, 1}) {
         for (int sz : new int[]{-1, 1}) {
            int lx = x + sx * 4;
            int lz = z + sz * 4;
            t.add(new BlockTask(lx, y + 1, lz, p.polishedStone, K));
            t.add(new BlockTask(lx, y + 2, lz, p.wall, K));
            t.add(new BlockTask(lx, y + 3, lz, Material.LANTERN, K));
         }
      }
      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean border = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            t.add(new BlockTask(x + dx, y + 1, z + dz, border ? p.polishedStone : p.stoneBrick, K));
         }
      }
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            t.add(new BlockTask(x + dx, y + 2, z + dz, p.polishedStone, K));
         }
      }
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            t.add(new BlockTask(x + dx, y + 3, z + dz, p.stoneBrick, K));
            boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
            t.add(new BlockTask(x + dx, y + 4, z + dz, corner ? p.stoneBrick : p.polishedStone, K));
            t.add(new BlockTask(x + dx, y + 5, z + dz, corner ? p.polishedStone : p.polishedStone, K));
         }
      }
      Material deep = Material.DEEPSLATE_BRICKS;
      Material deepPolished = Material.POLISHED_DEEPSLATE;
      for (int gy = 6; gy <= 10; gy++) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
               t.add(new BlockTask(x + dx, y + gy, z + dz, corner ? deepPolished : deep, K));
            }
         }
      }
      t.add(new BlockTask(x, y + 11, z, deepPolished, K));
      t.add(new BlockTask(x - 1, y + 11, z, deepPolished, K));
      t.add(new BlockTask(x + 1, y + 11, z, deepPolished, K));
      t.add(new BlockTask(x, y + 11, z - 1, deepPolished, K));
      t.add(new BlockTask(x, y + 11, z + 1, deepPolished, K));
      for (int gy = 12; gy <= 15; gy++) {
         t.add(new BlockTask(x, y + gy, z, deep, K));
      }
      t.add(new BlockTask(x, y + 16, z, deepPolished, K));
      t.add(new BlockTask(x, y + 17, z, deepPolished, K));
      t.add(new BlockTask(x, y + 18, z, bannerMat, StructureKind.BANNER));
   
      t.add(new BlockTask(x, y + 3, z + 2, Material.LECTERN, "facing=south", K));
      t.add(new BlockTask(x, y + 5, z + 2, p.wallSign, "facing=south", K, null, SignRole.STRUCTURE_PLAQUE));
      for (int sx = -1; sx <= 1; sx += 2) {
         for (int sz = -1; sz <= 1; sz += 2) {
            t.add(new BlockTask(x + sx * 3, y + 2, z + sz * 3, Material.FLOWER_POT, K));
         }
         t.add(new BlockTask(x + sx * 2, y + 2, z + 3, p.woodStair, "facing=south,half=bottom", K));
         t.add(new BlockTask(x + sx * 2, y + 2, z - 3, p.woodStair, "facing=north,half=bottom", K));
         t.add(new BlockTask(x + sx * 2, y + 3, z, Material.LANTERN, K));
      }
}

   private static void buildClockTower(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      StructureKind K = StructureKind.TOWER;

      sacredFloor(world, t, x, y, z, -3, 3, -3, 3, p.polishedStone, p.stone, K);
      for (int dx = -1; dx <= 1; dx++) {
         addFoundation(world, t, x + dx, y - 1, z + 4, p.stone);
         t.add(new BlockTask(x + dx, y, z + 4, p.polishedStone, K));
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean ring = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            if (!ring) {
               continue;
            }
            boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
            for (int dy = 1; dy <= 5; dy++) {
               Material m;
               if (dz == 3 && dx == 0 && dy <= 2) {
                  m = Material.AIR;
               } else if (dy == 1) {
                  m = p.stone;
               } else if (corner) {
                  m = p.polishedStone;
               } else if (dy == 5) {
                  m = p.polishedStone;
               } else if ((Math.abs(dx) == 3 && dz == 0 || Math.abs(dz) == 3 && dx == 0) && (dy == 3 || dy == 4)) {
                  m = Material.GLASS;
               } else if (Math.abs(dx) == 2 && Math.abs(dz) == 3 && (dy == 3 || dy == 4)) {
                  m = Material.GLASS;
               } else {
                  m = p.stoneBrick;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, m, K));
            }
         }
      }
      addDoor(t, x, y + 1, z + 3, p.door, BlockFace.SOUTH, K);

      for (int dx = -4; dx <= 4; dx++) {
         for (int dz = -4; dz <= 4; dz++) {
            boolean outer = Math.abs(dx) == 4 || Math.abs(dz) == 4;
            boolean inner = Math.abs(dx) <= 3 && Math.abs(dz) <= 3;
            if (outer || inner) {
               t.add(new BlockTask(x + dx, y + 6, z + dz, p.polishedStone, K));
            }
         }
      }

      for (int dy = 7; dy <= 17; dy++) {
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
               boolean ring = Math.abs(dx) == 3 || Math.abs(dz) == 3;
               if (!ring) {
                  continue;
               }
               boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
               boolean faceCentre = (Math.abs(dx) == 3 && dz == 0) || (Math.abs(dz) == 3 && dx == 0);
               Material m;
               if (dy >= 15) {
                  if (!corner) {
                     continue;
                  }
                  m = dy == 16 ? p.stoneBrick : p.polishedStone;
               } else if (corner) {
                  m = p.polishedStone;
               } else if (dy == 10 || dy == 14) {
                  m = p.polishedStone;
               } else if (dy == 8 && faceCentre) {
                  m = Material.IRON_BARS;
               } else if (dy >= 11 && dy <= 13 && (Math.abs(dx) <= 1 && Math.abs(dz) == 3 || Math.abs(dz) <= 1 && Math.abs(dx) == 3)) {
                  m = Material.TARGET;
               } else {
                  m = p.stoneBrick;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, m, K));
            }
         }
      }

      for (int dx = -4; dx <= 4; dx++) {
         for (int dz = -4; dz <= 4; dz++) {
            if (Math.abs(dx) == 4 || Math.abs(dz) == 4) {
               t.add(new BlockTask(x + dx, y + 18, z + dz, p.polishedStone, K));
            } else {
               t.add(new BlockTask(x + dx, y + 18, z + dz, p.darkSlab, K));
            }
         }
      }
      t.add(new BlockTask(x, y + 17, z, Material.BELL, "attachment=ceiling,facing=north", K));

      int[] radii = {3, 2, 2, 1, 1, 0, 0};
      for (int k = 0; k < radii.length; k++) {
         int r = radii[k];
         int dy = 19 + k;
         for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
               t.add(new BlockTask(x + dx, y + dy, z + dz, p.darkSlab, K));
            }
         }
      }
      t.add(new BlockTask(x, y + 26, z, p.polishedStone, K));
      t.add(new BlockTask(x, y + 27, z, bannerMat, StructureKind.BANNER));
   
      t.add(new BlockTask(x - 2, y + 1, z - 2, Material.BOOKSHELF, K));
      t.add(new BlockTask(x - 2, y + 2, z - 2, Material.BOOKSHELF, K));
      t.add(new BlockTask(x + 2, y + 1, z - 2, Material.BOOKSHELF, K));
      t.add(new BlockTask(x + 2, y + 2, z - 2, Material.BOOKSHELF, K));
      t.add(new BlockTask(x - 1, y + 1, z - 2, p.polishedStone, K));
      t.add(new BlockTask(x - 1, y + 2, z - 2, Material.LANTERN, K));
      t.add(new BlockTask(x, y + 1, z - 2, Material.LECTERN, "facing=south", K));
      t.add(new BlockTask(x + 1, y + 1, z - 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 1, y + 2, z - 2, Material.NOTE_BLOCK, K));
      t.add(new BlockTask(x - 2, y + 1, z, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 2, y + 1, z, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 2, y + 1, z + 2, p.woodStair, "facing=south,half=bottom", K));
      t.add(new BlockTask(x + 2, y + 1, z + 2, p.woodStair, "facing=south,half=bottom", K));
      t.add(new BlockTask(x + 1, y + 2, z + 2, p.wallSign, "facing=north", K, null, SignRole.NOTICE_DECREES));
      sacredHangingLantern(t, x, y + 6, z, y + 4, K);
}

   private static void buildArchiveHall(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      StructureKind K = StructureKind.HALL;

      sacredFloor(world, t, x, y, z, -3, 3, -2, 2, p.stoneBrick, p.stone, K);
      for (int dx = -1; dx <= 1; dx++) {
         addFoundation(world, t, x + dx, y - 1, z + 3, p.stone);
         t.add(new BlockTask(x + dx, y, z + 3, p.stoneBrick, K));
         addFoundation(world, t, x + dx, y - 1, z + 4, p.stone);
         t.add(new BlockTask(x + dx, y, z + 4, p.polishedStone, K));
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            boolean side = Math.abs(dx) == 3;
            boolean end = dz == -2 || dz == 2;
            if (!side && !end) {
               continue;
            }
            boolean corner = side && end;
            for (int dy = 1; dy <= 6; dy++) {
               Material m;
               if (dz == 2 && dx == 0 && dy <= 2) {
                  m = Material.AIR;
               } else if (dy == 1) {
                  m = p.stone;
               } else if (corner) {
                  m = p.polishedStone;
               } else if (dy == 6) {
                  m = p.polishedStone;
               } else if (side && dz == 0 && (dy == 3 || dy == 4)) {
                  m = Material.IRON_BARS;
               } else if ((dz == 2 || dz == -2) && Math.abs(dx) == 2 && (dy == 3 || dy == 4)) {
                  m = Material.IRON_BARS;
               } else {
                  m = p.stoneBrick;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, m, K));
            }
         }
      }
      addDoor(t, x, y + 1, z + 2, p.door, BlockFace.SOUTH, K);

      for (int dx = -4; dx <= 4; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean ring = Math.abs(dx) == 4 || Math.abs(dz) == 3;
            boolean insideBlock = Math.abs(dx) <= 3 && Math.abs(dz) <= 2;
            if (!ring && !insideBlock) {
               continue;
            }
            if (ring) {
               addFoundation(world, t, x + dx, y - 1, z + dz, p.stone);
               t.add(new BlockTask(x + dx, y, z + dz, p.stoneBrick, K));
               t.add(new BlockTask(x + dx, y + 1, z + dz, p.stoneBrick, K));
            }
            if (insideBlock) {
               t.add(new BlockTask(x + dx, y + 7, z + dz, p.stoneBrick, K));
            }
         }
      }
      for (int dx = -4; dx <= 4; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean ring = Math.abs(dx) == 4 || Math.abs(dz) == 3;
            if (ring) {
               t.add(new BlockTask(x + dx, y + 2, z + dz, p.polishedStone, K));
            }
         }
      }
      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            boolean ring = Math.abs(dx) == 3 || Math.abs(dz) == 2;
            if (ring) {
               t.add(new BlockTask(x + dx, y + 8, z + dz, p.stoneBrick, K));
               if (Math.floorMod(dx + dz, 2) == 0) {
                  t.add(new BlockTask(x + dx, y + 9, z + dz, p.polishedStone, K));
               }
            }
         }
      }

      for (int dx = -1; dx <= 1; dx++) {
         boolean pier = Math.abs(dx) == 1;
         t.add(new BlockTask(x + dx, y + 1, z + 3, pier ? p.stoneBrick : Material.AIR, K));
         t.add(new BlockTask(x + dx, y + 2, z + 3, pier ? p.stoneBrick : Material.AIR, K));
         t.add(new BlockTask(x + dx, y + 3, z + 3, p.stoneBrick, K));
         t.add(new BlockTask(x + dx, y + 4, z + 3, pier ? p.polishedStone : p.stoneBrick, K));
      }
      for (int dx = -1; dx <= 1; dx++) {
         t.add(new BlockTask(x + dx, y + 5, z + 3, p.polishedStone, K));
      }
      t.add(new BlockTask(x - 1, y + 6, z + 3, p.polishedStone, K));
      t.add(new BlockTask(x + 1, y + 6, z + 3, p.polishedStone, K));

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -4; dz <= -3; dz++) {
            addFoundation(world, t, x + dx, y - 1, z + dz, p.stone);
            t.add(new BlockTask(x + dx, y, z + dz, p.stoneBrick, K));
            for (int dy = 1; dy <= 10; dy++) {
               boolean corner = Math.abs(dx) == 1 && dz == -4;
               Material m;
               if (dz == -4 && dx == 0 && (dy == 5 || dy == 6)) {
                  m = Material.IRON_BARS;
               } else if (corner && dy >= 3) {
                  m = p.polishedStone;
               } else {
                  m = p.stoneBrick;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, m, K));
            }
         }
      }
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -4; dz <= -2; dz++) {
            t.add(new BlockTask(x + dx, y + 11, z + dz, p.polishedStone, K));
            t.add(new BlockTask(x + dx, y + 12, z + dz, p.darkSlab, K));
         }
      }
      t.add(new BlockTask(x, y + 13, z - 3, p.darkSlab, K));
      t.add(new BlockTask(x - 1, y + 13, z - 3, p.darkSlab, K));
      t.add(new BlockTask(x + 1, y + 13, z - 3, p.darkSlab, K));
      t.add(new BlockTask(x, y + 13, z - 4, p.darkSlab, K));
      t.add(new BlockTask(x, y + 13, z - 2, p.darkSlab, K));
      for (int gy = 14; gy <= 15; gy++) {
         t.add(new BlockTask(x, y + gy, z - 3, p.polishedStone, K));
      }
      t.add(new BlockTask(x, y + 16, z - 3, bannerMat, StructureKind.BANNER));
   
      int[][] stackCells = {{-2, -1}, {-1, -1}, {1, -1}, {2, -1}, {-2, 0}, {2, 0}};
      for (int[] c : stackCells) {
         t.add(new BlockTask(x + c[0], y + 1, z + c[1], Material.BOOKSHELF, K));
         t.add(new BlockTask(x + c[0], y + 2, z + c[1], Material.BOOKSHELF, K));
      }
      t.add(new BlockTask(x, y + 1, z - 1, Material.LECTERN, "facing=south", K));
      t.add(new BlockTask(x - 2, y + 1, z + 1, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 2, y + 1, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 1, y + 2, z + 1, p.wallSign, "facing=north", K, null, SignRole.NOTICE_DECREES));
      t.add(new BlockTask(x + 1, y + 3, z + 1, p.wallSign, "facing=north", K, null, SignRole.NOTICE_DECREES));
      sacredHangingLantern(t, x - 1, y + 7, z, y + 4, K);
      sacredHangingLantern(t, x + 1, y + 7, z, y + 4, K);
}

   private static void buildLibrary(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind K = StructureKind.HALL;
      Material roofStair = matchingStairFor(p.darkSlab, p.plank);

      sacredFloor(world, t, x, y, z, -3, 3, -3, 3, p.plank, p.stone, K);
      sacredFloor(world, t, x, y, z, -1, 1, 4, 4, p.polishedStone, p.stone, K);
      for (int dx = -1; dx <= 1; dx++) {
         addFoundation(world, t, x + dx, y - 1, z + 5, p.stone);
         t.add(new BlockTask(x + dx, y, z + 5, p.polishedStone, K));
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean side = Math.abs(dx) == 3;
            boolean end = dz == -3 || dz == 3;
            if (!side && !end) {
               continue;
            }
            boolean corner = side && end;
            for (int dy = 1; dy <= 4; dy++) {
               Material m;
               if (dz == 3 && dx == 0 && dy <= 2) {
                  m = Material.AIR;
               } else if (corner) {
                  m = p.log;
               } else if (dy == 1) {
                  m = p.stone;
               } else if (dy == 4) {
                  m = p.strippedLog;
               } else if (side && dz == 0 && dy <= 3) {
                  m = Material.GLASS;
               } else if (dz == 3 && Math.abs(dx) == 2) {
                  m = Material.GLASS;
               } else if (dz == -3 && dx == 0) {
                  m = Material.GLASS;
               } else {
                  m = p.plank;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, m, K));
            }
         }
      }
      addDoor(t, x, y + 1, z + 3, p.door, BlockFace.SOUTH, K);

      for (int dx = -4; dx <= 4; dx++) {
         int ad = Math.abs(dx);
         for (int dz = -4; dz <= 4; dz++) {
            if (dx == 0) {
               t.add(new BlockTask(x, y + 9, z + dz, p.strippedLog, K));
               t.add(new BlockTask(x, y + 10, z + dz, p.darkSlab, K));
               continue;
            }
            String face = dx < 0 ? "east" : "west";
            int layerY = y + (ad <= 1 ? 9 : ad == 2 ? 8 : 7);
            t.add(new BlockTask(x + dx, layerY, z + dz, roofStair, "facing=" + face + ",half=bottom", K));
            if (ad == 3) {
               t.add(new BlockTask(x + dx, y + 6, z + dz, p.plank, K));
            }
         }
      }
      for (int gz : new int[]{-3, 3}) {
         for (int dx = -3; dx <= 3; dx++) {
            int ad = Math.abs(dx);
            int top = ad == 3 ? 6 : ad == 2 ? 7 : 8;
            for (int gy = 5; gy <= top; gy++) {
               Material m = dx == 0 && (gy == 6 || gy == 7) ? Material.GLASS : p.plank;
               t.add(new BlockTask(x + dx, y + gy, z + gz, m, K));
            }
         }
      }

      for (int side : new int[]{-1, 1}) {
         int px = x + side;
         t.add(new BlockTask(px, y + 1, z + 4, p.stone, K));
         for (int dy = 2; dy <= 4; dy++) {
            t.add(new BlockTask(px, y + dy, z + 4, p.log, K));
         }
      }
      for (int dx = -1; dx <= 1; dx++) {
         t.add(new BlockTask(x + dx, y + 5, z + 4, p.strippedLog, K));
      }
      sacredGableRoofZ(t, x, y + 6, z + 3, z + 5, 1, roofStair, p.darkSlab, p.log, K);
      for (int dx = -1; dx <= 1; dx++) {
         int top = dx == 0 ? 7 : 6;
         for (int gy = 6; gy <= top; gy++) {
            t.add(new BlockTask(x + dx, y + gy, z + 5, p.plank, K));
         }
      }

      int chx = x + 2;
      int chz = z - 4;
      addFoundation(world, t, chx, y - 1, chz, p.stone);
      for (int dy = 1; dy <= 11; dy++) {
         t.add(new BlockTask(chx, y + dy, chz, p.stoneBrick, K));
      }
      t.add(new BlockTask(chx, y + 12, chz, p.polishedStone, K));
   
      Material carpet = woolCarpetFor(woolPrimary);
      for (int dz = 0; dz <= 2; dz++) {
         setTask(t, x, y + 1, z + dz, carpet, K);
      }
      int[][] stackCells = {{-2, -2}, {-1, -2}, {1, -2}, {2, -2}, {-2, -1}, {-2, 1}, {-2, 2}, {2, -1}, {2, 1}, {2, 2}};
      for (int[] c : stackCells) {
         t.add(new BlockTask(x + c[0], y + 1, z + c[1], Material.BOOKSHELF, K));
         t.add(new BlockTask(x + c[0], y + 2, z + c[1], Material.BOOKSHELF, K));
      }
      t.add(new BlockTask(x, y + 1, z - 1, p.strippedLog, K));
      t.add(new BlockTask(x, y + 2, z - 1, Material.LECTERN, "facing=south", K));
      t.add(new BlockTask(x - 1, y + 1, z + 2, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 1, y + 1, z + 2, Material.FLOWER_POT, K));
      t.add(new BlockTask(x + 1, y + 2, z + 2, p.wallSign, "facing=north", K, null, SignRole.NOTICE_DECREES));
      t.add(new BlockTask(x - 1, y + 1, z, p.woodStair, "facing=east,half=bottom", K));
      t.add(new BlockTask(x + 1, y + 1, z, p.woodStair, "facing=west,half=bottom", K));
      sacredChandelier(t, x, y + 9, z, y + 6, K);
}

   private static void buildChapel(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary
   ) {
      StructureKind K = StructureKind.HALL;
      Material stained = stainedGlassFor(woolPrimary);
      Material glow = Material.YELLOW_STAINED_GLASS;
      Material roofStair = matchingStairFor(p.darkSlab, p.stoneBrick);
      Material porchStair = matchingStairFor(p.slab, p.plank);

      sacredFloor(world, t, x, y, z, -3, 3, -5, 4, p.polishedStone, p.stone, K);
      sacredFloor(world, t, x, y, z, -1, 1, 5, 6, p.polishedStone, p.stone, K);
      for (int dx = -1; dx <= 1; dx++) {
         addFoundation(world, t, x + dx, y - 1, z + 7, p.stone);
         t.add(new BlockTask(x + dx, y, z + 7, p.polishedStone, K));
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -5; dz <= 4; dz++) {
            boolean side = Math.abs(dx) == 3;
            boolean end = dz == -5 || dz == 4;
            if (!side && !end) {
               continue;
            }
            boolean corner = side && end;
            for (int dy = 1; dy <= 6; dy++) {
               Material m;
               if (dz == 4 && dx == 0 && dy <= 3) {
                  m = Material.AIR;
               } else if (dy == 1) {
                  m = p.stone;
               } else if (corner) {
                  m = p.polishedStone;
               } else if (dy == 6) {
                  m = p.polishedStone;
               } else if (side && (dz == -3 || dz == -1 || dz == 1) && dy >= 3 && dy <= 5) {
                  m = dy == 4 ? glow : stained;
               } else if (dz == -5 && Math.abs(dx) == 2 && dy >= 3 && dy <= 5) {
                  m = dy == 4 ? glow : stained;
               } else {
                  m = p.stoneBrick;
               }
               t.add(new BlockTask(x + dx, y + dy, z + dz, m, K));
            }
         }
      }
      addDoor(t, x, y + 1, z + 4, p.door, BlockFace.SOUTH, K);

      for (int side : new int[]{-1, 1}) {
         int px = x + side;
         for (int dz = 5; dz <= 6; dz++) {
            t.add(new BlockTask(px, y + 1, z + dz, p.stone, K));
            for (int dy = 2; dy <= 4; dy++) {
               t.add(new BlockTask(px, y + dy, z + dz, p.log, K));
            }
         }
      }
      sacredGableRoofZ(t, x, y + 5, z + 4, z + 6, 1, porchStair, p.slab, p.log, K);
      for (int dx = -1; dx <= 1; dx++) {
         int top = 6 - Math.abs(dx);
         for (int gy = 5; gy <= top; gy++) {
            t.add(new BlockTask(x + dx, y + gy, z + 6, p.plank, K));
         }
      }

      sacredGableRoofZ(t, x, y + 7, z - 6, z + 5, 3, roofStair, p.darkSlab, p.stoneBrick, K);
      for (int dx = -3; dx <= 3; dx++) {
         int top = 10 - Math.abs(dx);
         for (int gy = 7; gy <= top; gy++) {
            t.add(new BlockTask(x + dx, y + gy, z + 4, p.stoneBrick, K));
            t.add(new BlockTask(x + dx, y + gy, z - 5, p.stoneBrick, K));
         }
      }
      setTask(t, x, y + 8, z + 4, stained, K);
      setTask(t, x, y + 8, z - 5, stained, K);

      for (int side : new int[]{-1, 1}) {
         int bx = x + side;
         for (int dy = 11; dy <= 13; dy++) {
            t.add(new BlockTask(bx, y + dy, z + 4, p.stoneBrick, K));
         }
      }
      for (int dx = -1; dx <= 1; dx++) {
         t.add(new BlockTask(x + dx, y + 14, z + 4, p.polishedStone, K));
         t.add(new BlockTask(x + dx, y + 15, z + 4, p.darkSlab, K));
      }
      t.add(new BlockTask(x, y + 16, z + 4, p.darkSlab, K));
      t.add(new BlockTask(x, y + 13, z + 4, Material.BELL, "attachment=ceiling,facing=north", K));

      t.add(new BlockTask(x, y + 12, z - 5, p.polishedStone, K));
      t.add(new BlockTask(x, y + 13, z - 5, p.polishedStone, K));
      t.add(new BlockTask(x - 1, y + 12, z - 5, p.polishedStone, K));
      t.add(new BlockTask(x + 1, y + 12, z - 5, p.polishedStone, K));

      for (int side : new int[]{-1, 1}) {
         for (int bz : new int[]{-3, -1, 1}) {
            int bx = x + side * 4;
            addFoundation(world, t, bx, y - 1, z + bz, p.stone);
            t.add(new BlockTask(bx, y, z + bz, p.stone, K));
            for (int dy = 1; dy <= 3; dy++) {
               t.add(new BlockTask(bx, y + dy, z + bz, p.stoneBrick, K));
            }
            t.add(new BlockTask(bx, y + 4, z + bz, p.polishedStone, K));
         }
      }
   
      Material carpet = woolCarpetFor(woolPrimary);
      for (int dz = -4; dz <= 2; dz++) {
         setTask(t, x, y + 1, z + dz, carpet, K);
      }
      Material pew = p.woodStair;
      for (int row : new int[]{2, 0, -2}) {
         for (int side = -1; side <= 1; side += 2) {
            for (int dx = 1; dx <= 2; dx++) {
               t.add(new BlockTask(x + side * dx, y + 1, z + row, pew, "facing=south,half=bottom", K));
            }
         }
      }
      t.add(new BlockTask(x, y + 1, z - 4, p.polishedStone, K));
      t.add(new BlockTask(x, y + 2, z - 4, Material.FLOWER_POT, K));
      for (int side = -1; side <= 1; side += 2) {
         t.add(new BlockTask(x + side, y + 1, z - 4, p.polishedStone, K));
         t.add(new BlockTask(x + side, y + 2, z - 4, Material.LANTERN, K));
      }
      t.add(new BlockTask(x + 1, y + 1, z - 3, Material.LECTERN, "facing=south", K));
      t.add(new BlockTask(x - 2, y + 1, z + 3, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 2, y + 1, z + 3, Material.FLOWER_POT, K));
      t.add(new BlockTask(x + 2, y + 2, z + 3, p.wallSign, "facing=north", K, null, SignRole.NOTICE_DECREES));
      sacredChandelier(t, x, y + 10, z, y + 6, K);
}

   private static Material stainedGlassFor(Material wool) {
      String n = wool.name().replace("_WOOL", "_STAINED_GLASS");

      try {
         return Material.valueOf(n);
      } catch (IllegalArgumentException ignored) {
         return Material.LIGHT_BLUE_STAINED_GLASS;
      }
   }

   private static Material woolCarpetFor(Material wool) {
      String n = wool.name().replace("_WOOL", "_CARPET");

      try {
         return Material.valueOf(n);
      } catch (IllegalArgumentException ignored) {
         return Material.RED_CARPET;
      }
   }

   private static void buildWellFountainVariant(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, int variant
   ) {
      StructureKind kind = StructureKind.BUILDING;

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean border = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, p.stone);
            Material floor = border ? p.stoneBrick : (dx == 0 || dz == 0 ? p.roadEdge : p.polishedStone);
            t.add(new BlockTask(x + dx, y, z + dz, floor, kind));
         }
      }

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            setTask(t, x + dx, y, z + dz, Material.WATER, kind);
         }
      }

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
               setTask(t, x + dx, y + 1, z + dz, p.stoneBrick, kind);
            }
         }
      }

      for (int sx : new int[]{-2, 2}) {
         for (int sz : new int[]{-2, 2}) {
            setTask(t, x + sx, y + 1, z + sz, p.log, kind);
            setTask(t, x + sx, y + 2, z + sz, p.log, kind);
            setTask(t, x + sx, y + 3, z + sz, p.log, kind);
            if (sz == 2) {
               t.add(new BlockTask(x + sx, y + 4, z + sz, Material.LANTERN, kind));
            } else {
               t.add(new BlockTask(x + sx, y + 4, z + sz, bannerMat, StructureKind.BANNER));
            }
         }
      }

      lwOctagonalCanopy(t, x, y + 4, z, 2, p.darkSlab, p.strippedLog, kind);
      setTask(t, x, y + 1, z, p.polishedStone, kind);
      setTask(t, x, y + 2, z, p.stoneBrick, kind);
      t.removeIf(task -> task.x() == x && task.y() == y + 3 && task.z() == z);
      t.add(new BlockTask(x, y + 3, z, Material.LANTERN, "hanging=true", kind));

      for (int sx : new int[]{-3, 3}) {
         for (int sz : new int[]{-3, 3}) {
            t.add(new BlockTask(x + sx, y + 1, z + sz, Material.FLOWER_POT, kind));
         }
      }
   }

   private static void padFloor(
      World world, List<BlockTask> t, int x, int y, int z, int halfX, int halfZ, Material floor, Material foundationFill, StructureKind kind
   ) {
      for (int dx = -halfX; dx <= halfX; dx++) {
         for (int dz = -halfZ; dz <= halfZ; dz++) {
            t.add(new BlockTask(x + dx, y - 1, z + dz, foundationFill, StructureKind.BUILDING));
            addFoundation(world, t, x + dx, y - 2, z + dz, foundationFill);
            t.add(new BlockTask(x + dx, y, z + dz, floor, kind));
         }
      }
   }

   private static void buildHipRoof(
      List<BlockTask> t, int x, int baseY, int z, int halfX, int halfZ, Material slabMat, Material ridgeMat, StructureKind kind
   ) {
      int layers = Math.min(halfX, halfZ);

      for (int k = 0; k <= layers; k++) {
         int hx = halfX - k;
         int hz = halfZ - k;
         int yy = baseY + k;

         for (int dx = -hx; dx <= hx; dx++) {
            for (int dz = -hz; dz <= hz; dz++) {
               t.add(new BlockTask(x + dx, yy, z + dz, k == layers ? ridgeMat : slabMat, kind));
            }
         }
      }
   }

   private static Material matchingStairFor(Material slab, Material wall) {
      String s = slab.name();
      if (s.contains("DARK_OAK")) {
         return Material.DARK_OAK_STAIRS;
      } else if (s.contains("SPRUCE")) {
         return Material.SPRUCE_STAIRS;
      } else if (s.contains("BIRCH")) {
         return Material.BIRCH_STAIRS;
      } else if (s.contains("ACACIA")) {
         return Material.ACACIA_STAIRS;
      } else if (s.contains("JUNGLE")) {
         return Material.JUNGLE_STAIRS;
      } else if (s.contains("MANGROVE")) {
         return Material.MANGROVE_STAIRS;
      } else if (s.contains("CHERRY")) {
         return Material.CHERRY_STAIRS;
      } else if (s.contains("SANDSTONE")) {
         return Material.SANDSTONE_STAIRS;
      } else if (s.contains("STONE_BRICK")) {
         return Material.STONE_BRICK_STAIRS;
      } else if (s.contains("COBBLE")) {
         return Material.COBBLESTONE_STAIRS;
      } else if (s.contains("BRICK")) {
         return Material.BRICK_STAIRS;
      } else if (s.contains("OAK")) {
         return Material.OAK_STAIRS;
      } else {
         return wall.name().contains("STONE_BRICK") ? Material.STONE_BRICK_STAIRS : Material.SPRUCE_STAIRS;
      }
   }

   private static void buildGabledStairRoof(
      List<BlockTask> t,
      int x,
      int roofBaseY,
      int z,
      int halfX,
      int halfZ,
      Material stairMat,
      Material ridgeSlab,
      Material gableWall,
      Material trimMat,
      StructureKind kind
   ) {
      int spanX = halfX + 1;

      for (int dx = -spanX; dx <= spanX; dx++) {
         int layerY = roofBaseY + (spanX - Math.abs(dx));
         boolean ridge = dx == 0;

         for (int dz = -halfZ - 1; dz <= halfZ + 1; dz++) {
            boolean eaveEnd = Math.abs(dz) == halfZ + 1;
            if (ridge) {
               t.add(new BlockTask(x, layerY - 1, z + dz, trimMat, kind));
               t.add(new BlockTask(x, layerY, z + dz, ridgeSlab, kind));
            } else {
               String face = dx < 0 ? "east" : "west";
               t.add(new BlockTask(x + dx, layerY, z + dz, stairMat, "facing=" + face + ",half=bottom", kind));
               if (eaveEnd && Math.abs(dx) < spanX) {
                  String invFace = dx < 0 ? "west" : "east";
                  t.add(new BlockTask(x + dx, layerY - 1, z + dz, stairMat, "facing=" + invFace + ",half=top", kind));
               }
            }
         }
      }

      for (int dz : new int[]{-halfZ, halfZ}) {
         for (int dx = -halfX; dx <= halfX; dx++) {
            int topY = roofBaseY + (spanX - Math.abs(dx)) - 1;

            for (int gy = roofBaseY; gy <= topY; gy++) {
               boolean atticWindow = dx == 0 && gy == roofBaseY + 1 && topY >= roofBaseY + 2;
               t.add(new BlockTask(x + dx, gy, z + dz, atticWindow ? Material.GLASS : gableWall, kind));
            }
         }
      }
   }

   private static void addFoundation(World world, List<BlockTask> t, int x, int startY, int z, Material fill) {
      for (int dy = 0; dy < 48; dy++) {
         int y = startY - dy;
         if (y <= world.getMinHeight()) {
            break;
         }

         Material cur = world.getBlockAt(x, y, z).getType();
         if (isTrueGroundSolid(cur)) {
            break;
         }

         t.add(new BlockTask(x, y, z, fill, StructureKind.BUILDING));
      }
   }

   private static void addDeepFoundation(World world, List<BlockTask> t, int x, int startY, int z, Material fill) {
      for (int dy = 0; dy < 64; dy++) {
         int y = startY - dy;
         if (y <= world.getMinHeight()) {
            break;
         }

         Material cur = world.getBlockAt(x, y, z).getType();
         if (isTrueGroundSolid(cur)) {
            break;
         }

         t.add(new BlockTask(x, y, z, fill, StructureKind.ROAD));
      }
   }

   private static void addBoundedFoundation(World world, List<BlockTask> t, int x, int startY, int z, Material fill, int maxDepth) {
      int depth = WallAltitude.clampFoundationDepth(maxDepth);

      for (int dy = 0; dy < depth; dy++) {
         int y = startY - dy;
         if (y <= world.getMinHeight()) {
            break;
         }

         Material cur = world.getBlockAt(x, y, z).getType();
         if (isTrueGroundSolid(cur)) {
            break;
         }

         t.add(new BlockTask(x, y, z, fill, StructureKind.ROAD));
      }
   }

   private static boolean isTrueGroundSolid(Material m) {
      return m.isSolid()
         && !Tag.LEAVES.isTagged(m)
         && !Tag.LOGS.isTagged(m)
         && !Tag.FENCES.isTagged(m)
         && !Tag.FENCE_GATES.isTagged(m)
         && !Tag.WALLS.isTagged(m);
   }

   private static ChunkSnapshot snapAt(World world, Map<Long, ChunkSnapshot> cache, int x, int z) {
      int cx = x >> 4;
      int cz = z >> 4;
      if (!world.isChunkLoaded(cx, cz)) {
         return null;
      }

      long key = (long)cx << 32 | cz & 4294967295L;
      return cache.computeIfAbsent(key, k -> world.getChunkAt(cx, cz).getChunkSnapshot(true, false, false));
   }

   private static int surfaceYSnapshot(World world, Map<Long, ChunkSnapshot> cache, int x, int z, int fallback) {
      ChunkSnapshot snap = snapAt(world, cache, x, z);
      return snap == null ? fallback : ConstructionService.naturalGroundY(snap, x & 15, z & 15, world.getMinHeight(), world.getMaxHeight());
   }

   private static boolean isWaterAt(World world, Map<Long, ChunkSnapshot> cache, int x, int z) {
      ChunkSnapshot snap = snapAt(world, cache, x, z);
      if (snap == null) {
         return false;
      }

      int topY = Math.max(world.getMinHeight() + 1, Math.min(world.getMaxHeight() - 1, snap.getHighestBlockYAt(x & 15, z & 15)));
      return snap.getBlockType(x & 15, topY, z & 15) == Material.WATER;
   }

   private static int surfaceY(World world, int x, int z, int fallback) {
      return !world.isChunkLoaded(x >> 4, z >> 4) ? fallback : ConstructionService.naturalGroundY(world, x, z);
   }

   private static void buildIrrigatedFarmVariant(
      World world, Map<Long, ChunkSnapshot> cache, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, long polityId
   ) {
      StructureKind kind = StructureKind.FARM;

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean border = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            t.add(new BlockTask(x + dx, y - 2, z + dz, p.stone, kind));
            addFoundation(world, t, x + dx, y - 3, z + dz, p.stone);
            t.add(new BlockTask(x + dx, y - 1, z + dz, border ? p.stoneBrick : Material.DIRT, kind));
            t.add(new BlockTask(x + dx, y, z + dz, Material.AIR, kind));
            t.add(new BlockTask(x + dx, y + 1, z + dz, Material.AIR, kind));
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean border = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            if (!border) {
               continue;
            }
            boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
            if (corner) {
               t.add(new BlockTask(x + dx, y, z + dz, p.log, kind));
               t.add(new BlockTask(x + dx, y + 1, z + dz, p.log, kind));
               if (dz < 0) {
                  t.add(new BlockTask(x + dx, y + 2, z + dz, bannerMat, StructureKind.BANNER));
               } else {
                  t.add(new BlockTask(x + dx, y + 2, z + dz, Material.LANTERN, kind));
               }
            } else if (dx == 0 && dz == 3) {
               t.add(new BlockTask(x, y, z + 3, p.gate, "facing=south", kind));
            } else {
               t.add(new BlockTask(x + dx, y, z + dz, p.fence, kind));
            }
         }
      }

      int farmVariant = Math.floorMod((int) (polityId + x * 3L + z * 7L), 4);
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            int bx = x + dx;
            int bz = z + dz;
            if (dx == 0 && dz >= 1) {
               setTask(t, bx, y - 1, bz, p.roadEdge, kind);
            } else if (dx == 0) {
               setTask(t, bx, y - 1, bz, Material.WATER, kind);
            } else if (dx == -2 && dz == 2) {
               setTask(t, bx, y - 1, bz, p.plank, kind);
               t.add(new BlockTask(bx, y, bz, Material.COMPOSTER, kind));
            } else if (dx == 2 && dz == 2) {
               setTask(t, bx, y - 1, bz, p.plank, kind);
               t.add(new BlockTask(bx, y, bz, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.GRANARY));
            } else if (dx == 2 && dz == -2) {
               t.removeIf(task -> task.x() == bx && task.y() == y - 1 && task.z() == bz);
               t.add(new BlockTask(bx, y - 1, bz, Material.FARMLAND, "moisture=7", kind));
               t.add(new BlockTask(bx, y, bz, p.fence, kind));
               t.add(new BlockTask(bx, y + 1, bz, Material.CARVED_PUMPKIN, "facing=west", kind));
            } else {
               t.removeIf(task -> task.x() == bx && task.y() == y - 1 && task.z() == bz);
               t.add(new BlockTask(bx, y - 1, bz, Material.FARMLAND, "moisture=7", kind));
               Material crop = switch (dx) {
                  case -2 -> Material.WHEAT;
                  case -1 -> farmVariant == 2 ? Material.CARROTS : Material.WHEAT;
                  case 1 -> farmVariant == 2 ? Material.POTATOES : Material.CARROTS;
                  default -> farmVariant == 1 ? Material.BEETROOTS : Material.POTATOES;
               };
               t.add(new BlockTask(bx, y, bz, crop, kind));
            }
         }
      }
   }

   private static void buildViewingPlatform(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      StructureKind kind = StructureKind.BUILDING;

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean edge = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            addDeepFoundation(world, t, x + dx, y - 1, z + dz, p.stone);
            setTask(t, x + dx, y, z + dz, edge ? p.stoneBrick : p.polishedStone, kind);
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean edge = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            if (!edge) {
               continue;
            }
            boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
            boolean door = dx == 0 && dz == 3;
            for (int dy = 1; dy <= 3; dy++) {
               if (door) {
                  if (dy == 1) {
                     placeBlock(t, x, y + 1, z + 3, p.door, "facing=south,half=lower", kind);
                  } else if (dy == 2) {
                     placeBlock(t, x, y + 2, z + 3, p.door, "facing=south,half=upper", kind);
                  } else {
                     setTask(t, x, y + 3, z + 3, p.strippedLog, kind);
                  }
                  continue;
               }
               Material m;
               if (corner) {
                  m = p.log;
               } else if (dy == 1) {
                  m = p.stoneBrick;
               } else if (dy == 2) {
                  m = Material.GLASS;
               } else {
                  m = p.plank;
               }
               setTask(t, x + dx, y + dy, z + dz, m, kind);
            }
         }
      }

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            if (dx == -1 && (dz == 0 || dz == 1)) {
               continue;
            }
            setTask(t, x + dx, y + 4, z + dz, p.plank, kind);
         }
      }
      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            if (Math.abs(dx) == 3 || Math.abs(dz) == 3) {
               setTask(t, x + dx, y + 4, z + dz, p.darkSlab, kind);
            }
         }
      }

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
            if (!edge) {
               continue;
            }
            boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
            boolean midPost = dx == 0 || dz == 0;
            boolean stairExit = dx == -1 && dz == -2;
            if (corner || midPost) {
               for (int dy = 5; dy <= 7; dy++) {
                  setTask(t, x + dx, y + dy, z + dz, p.log, kind);
               }
            } else if (!stairExit) {
               setTask(t, x + dx, y + 5, z + dz, p.fence, kind);
            }
         }
      }

      for (int k = 0; k < 4; k++) {
         placeBlock(t, x - 1, y + 1 + k, z + 2 - k, p.woodStair, "facing=north,half=bottom", kind);
      }
      for (int dz = -1; dz <= 1; dz++) {
         for (int dy = 1; dy <= 2 - dz; dy++) {
            setTask(t, x - 1, y + dy, z + dz, p.plank, kind);
         }
      }

      placeBlock(t, x, y + 1, z + 1, Material.LECTERN, "facing=south", kind);
      placeBlock(t, x + 1, y + 1, z - 2, p.woodStair, "facing=south,half=bottom", kind);
      placeBlock(t, x + 2, y + 1, z - 2, p.woodStair, "facing=south,half=bottom", kind);
      t.add(new BlockTask(x + 2, y + 1, z + 1, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 2, y + 1, z, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.GRANARY));
      setTask(t, x - 2, y + 1, z - 1, Material.BOOKSHELF, kind);
      setTask(t, x - 2, y + 1, z, Material.BOOKSHELF, kind);
      setTask(t, x - 2, y + 2, z - 1, Material.FLOWER_POT, kind);
      placeBlock(t, x + 1, y + 3, z + 1, Material.LANTERN, "hanging=true", kind);
      placeBlock(t, x + 1, y + 3, z - 1, Material.LANTERN, "hanging=true", kind);
      placeBlock(t, x + 1, y + 5, z - 1, p.woodStair, "facing=south,half=bottom", kind);
      t.add(new BlockTask(x + 1, y + 5, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.GRANARY));

      buildHipRoof(t, x, y + 8, z, 3, 3, p.darkSlab, p.strippedLog, kind);
      setTask(t, x, y + 8, z, p.strippedLog, kind);
      setTask(t, x, y + 8, z - 1, p.strippedLog, kind);
      placeBlock(t, x, y + 7, z, Material.LANTERN, "hanging=true", kind);
      placeBlock(t, x, y + 7, z - 1, Material.LANTERN, "hanging=true", kind);
      setTask(t, x, y + 12, z, bannerMat, StructureKind.BANNER);
   }

   private static void placeBlock(List<BlockTask> t, int bx, int by, int bz, Material mat, String data, StructureKind kind) {
      t.removeIf(task -> task.x() == bx && task.y() == by && task.z() == bz);
      t.add(new BlockTask(bx, by, bz, mat, data, kind));
   }

   private static void buildAdaptiveMountainStair(
      World world, Map<Long, ChunkSnapshot> cache, List<BlockTask> t, int x, int y, int z, boolean eastWest, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      int maxExtend = 20;
      int minD = 0;
      int maxD = 0;
      int centerGy = surfaceYSnapshot(world, cache, x, z, y);
      int prevY = centerGy;
      int flatCount = 0;

      for (int d = -1; d >= -maxExtend; d--) {
         int px = eastWest ? x + d : x;
         int pz = eastWest ? z : z + d;
         if (!world.isChunkLoaded(px >> 4, pz >> 4) || isWaterAt(world, cache, px, pz)) {
            break;
         }

         int gy = surfaceYSnapshot(world, cache, px, pz, prevY);
         minD = d;
         if (Math.abs(gy - prevY) == 0) {
            if (++flatCount >= 3 && Math.abs(gy - centerGy) >= 3) {
               break;
            }
         } else {
            flatCount = 0;
         }

         prevY = gy;
      }

      prevY = centerGy;
      flatCount = 0;

      for (int d = 1; d <= maxExtend; d++) {
         int px = eastWest ? x + d : x;
         int pz = eastWest ? z : z + d;
         if (!world.isChunkLoaded(px >> 4, pz >> 4) || isWaterAt(world, cache, px, pz)) {
            break;
         }

         int gy = surfaceYSnapshot(world, cache, px, pz, prevY);
         maxD = d;
         if (Math.abs(gy - prevY) == 0) {
            if (++flatCount >= 3 && Math.abs(gy - centerGy) >= 3) {
               break;
            }
         } else {
            flatCount = 0;
         }

         prevY = gy;
      }

      int yNeg = surfaceYSnapshot(world, cache, eastWest ? x + minD : x, eastWest ? z : z + minD, centerGy);
      int yPos = surfaceYSnapshot(world, cache, eastWest ? x + maxD : x, eastWest ? z : z + maxD, centerGy);
      if (Math.abs(yPos - yNeg) >= 4 && maxD - minD >= 4) {
         boolean climbPositive = yPos >= yNeg;
         String uphillFacing = eastWest ? (climbPositive ? "east" : "west") : (climbPositive ? "south" : "north");
         int stepDir = climbPositive ? 1 : -1;
         int startD = climbPositive ? minD : maxD;
         int endD = climbPositive ? maxD : minD;
         int totalSteps = Math.abs(endD - startD);
         int prevStepY = climbPositive ? yNeg : yPos;

         for (int i = 0; i <= totalSteps; i++) {
            int d = startD + stepDir * i;
            int cx = eastWest ? x + d : x;
            int cz = eastWest ? z : z + d;
            int targetGy = surfaceYSnapshot(world, cache, cx, cz, prevStepY);
            int curY = i == 0 ? prevStepY : Math.max(prevStepY - 1, Math.min(prevStepY + 1, targetGy));
            if (i == totalSteps && Math.abs(targetGy - curY) == 1) {
               curY = targetGy;
            }

            boolean steppedUp = i > 0 && curY > prevStepY;
            boolean landing = i == 0 || i == totalSteps || i % 6 == 0;
            boolean buttress = i % 3 == 0;

            for (int w = -1; w <= 1; w++) {
               int bx = eastWest ? cx : x + w;
               int bz = eastWest ? z + w : cz;
               addDeepFoundation(world, t, bx, curY - 1, bz, w == 0 ? p.stone : p.stoneBrick);
               if (w == 0) {
                  if (steppedUp) {
                     placeBlock(t, bx, curY, bz, p.stoneStair, "facing=" + uphillFacing + ",half=bottom", StructureKind.ROAD);
                  } else {
                     setTask(t, bx, curY, bz, p.stoneBrick, StructureKind.ROAD);
                  }
                  setTask(t, bx, curY + 1, bz, Material.AIR, StructureKind.ROAD);
                  setTask(t, bx, curY + 2, bz, Material.AIR, StructureKind.ROAD);
                  setTask(t, bx, curY + 3, bz, Material.AIR, StructureKind.ROAD);
               } else {
                  setTask(t, bx, curY, bz, p.stoneBrick, StructureKind.ROAD);
                  if (landing) {
                     setTask(t, bx, curY + 1, bz, p.stoneBrick, StructureKind.ROAD);
                     setTask(t, bx, curY + 2, bz, p.stoneBrick, StructureKind.ROAD);
                     if (i == 0) {
                        setTask(t, bx, curY + 3, bz, p.stoneBrick, StructureKind.ROAD);
                        setTask(t, bx, curY + 4, bz, p.stoneBrick, StructureKind.ROAD);
                     } else if (i == totalSteps) {
                        setTask(t, bx, curY + 3, bz, p.stoneBrick, StructureKind.ROAD);
                        setTask(t, bx, curY + 4, bz, p.slab, StructureKind.ROAD);
                        if (w == -1) {
                           setTask(t, bx, curY + 5, bz, bannerMat, StructureKind.BANNER);
                        } else {
                           setTask(t, bx, curY + 5, bz, Material.LANTERN, StructureKind.ROAD);
                        }
                     } else if (w == 1) {
                        setTask(t, bx, curY + 3, bz, Material.LANTERN, StructureKind.ROAD);
                     } else {
                        setTask(t, bx, curY + 3, bz, p.slab, StructureKind.ROAD);
                     }
                  } else {
                     setTask(t, bx, curY + 1, bz, p.wall, StructureKind.ROAD);
                     setTask(t, bx, curY + 2, bz, Material.AIR, StructureKind.ROAD);
                     setTask(t, bx, curY + 3, bz, Material.AIR, StructureKind.ROAD);
                  }
               }
            }

            if (buttress) {
               for (int w = -1; w <= 1; w += 2) {
                  int bx = eastWest ? cx : x + w * 2;
                  int bz = eastWest ? z + w * 2 : cz;
                  addDeepFoundation(world, t, bx, curY - 1, bz, p.stone);
               }
            }

            if (i == 0) {
               for (int w = -1; w <= 1; w++) {
                  int bx = eastWest ? cx : x + w;
                  int bz = eastWest ? z + w : cz;
                  setTask(t, bx, curY + 5, bz, p.stoneBrick, StructureKind.ROAD);
               }
               setTask(t, cx, curY + 6, cz, bannerMat, StructureKind.BANNER);
               placeBlock(t, cx, curY + 4, cz, Material.LANTERN, "hanging=true", StructureKind.ROAD);
            }

            prevStepY = curY;
         }
      }
   }

   private static void buildAdaptiveBridge(
      World world,
      Map<Long, ChunkSnapshot> cache,
      List<BlockTask> t,
      int x,
      int y,
      int z,
      boolean eastWest,
      boolean stoneBridge,
      boolean skyBridge,
      BlueprintPlanner.Palette p,
      Material bannerMat
   ) {
      int minH = world.getMinHeight() + 1;
      int maxH = world.getMaxHeight() - 2;
      int maxReach = skyBridge ? 20 : (stoneBridge ? 18 : 16);
      int bankAY = TownPlanner.findSolidDryBank(world, cache, x, z, eastWest, -1, maxReach, minH, maxH);
      int bankBY = TownPlanner.findSolidDryBank(world, cache, x, z, eastWest, 1, maxReach, minH, maxH);
      if (bankAY == Integer.MIN_VALUE || bankBY == Integer.MIN_VALUE) {
         return;
      }

      int minD = -2;
      for (int step = 2; step <= maxReach; step++) {
         int d = -step;
         int bx = eastWest ? x + d : x;
         int bz = eastWest ? z : z + d;
         if (!isWaterAt(world, cache, bx, bz)) {
            int gy = surfaceYSnapshot(world, cache, bx, bz, y);
            if (gy >= bankAY - 1) {
               minD = Math.max(-maxReach, d - 1);
               break;
            }
         }
         minD = d;
      }

      int maxD = 2;
      for (int step = 2; step <= maxReach; step++) {
         int d = step;
         int bx = eastWest ? x + d : x;
         int bz = eastWest ? z : z + d;
         if (!isWaterAt(world, cache, bx, bz)) {
            int gy = surfaceYSnapshot(world, cache, bx, bz, y);
            if (gy >= bankBY - 1) {
               maxD = Math.min(maxReach, d + 1);
               break;
            }
         }
         maxD = d;
      }

      boolean loaded = true;
      for (int d = minD; d <= maxD; d++) {
         int bx = eastWest ? x + d : x;
         int bz = eastWest ? z : z + d;
         if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
            loaded = false;
            break;
         }
      }

      int span = maxD - minD;
      if (!loaded || span < 2) {
         return;
      }

      int anchor = Math.max(Math.max(bankAY, bankBY), y);
      int camber = skyBridge ? 3 : (stoneBridge ? (span >= 8 ? 2 : 1) : (span >= 6 ? 1 : 0));
      int[] surf = new int[span + 1];
      int[] ground = new int[span + 1];
      int bedMin = Integer.MAX_VALUE;

      for (int i = 0; i <= span; i++) {
         int d = minD + i;
         int bx = eastWest ? x + d : x;
         int bz = eastWest ? z : z + d;
         ground[i] = surfaceYSnapshot(world, cache, bx, bz, y);
         bedMin = Math.min(bedMin, ground[i]);
         if (i == 0) {
            surf[i] = bankAY;
         } else if (i == span) {
            surf[i] = bankBY;
         } else {
            double f = (double)i / span;
            int lerp = (int)Math.round(bankAY + (bankBY - bankAY) * f);
            int arch = Math.min(camber, Math.min(i, span - i));
            surf[i] = Math.max(lerp, anchor) + arch;
         }
      }

      for (int pass = 0; pass < 8; pass++) {
         boolean changed = false;
         for (int i = 1; i <= span; i++) {
            int c = Math.max(surf[i - 1] - 1, Math.min(surf[i - 1] + 1, surf[i]));
            if (c != surf[i]) {
               surf[i] = c;
               changed = true;
            }
         }
         for (int i = span - 1; i >= 0; i--) {
            int c = Math.max(surf[i + 1] - 1, Math.min(surf[i + 1] + 1, surf[i]));
            if (c != surf[i]) {
               surf[i] = c;
               changed = true;
            }
         }
         if (!changed) {
            break;
         }
      }

      int midI = span / 2;
      for (int i = 0; i <= span; i++) {
         if (surf[i] > surf[midI] || surf[i] == surf[midI] && Math.abs(i - span / 2) < Math.abs(midI - span / 2)) {
            midI = i;
         }
      }

      String uphill = eastWest ? "east" : "south";
      String downhill = eastWest ? "west" : "north";
      String highPos = eastWest ? "south" : "east";
      String highNeg = eastWest ? "north" : "west";

      if (!stoneBridge && !skyBridge) {
         for (int i = 0; i <= span; i++) {
            int d = minD + i;
            int bx = eastWest ? x + d : x;
            int bz = eastWest ? z : z + d;
            int s = surf[i];
            boolean pierCol = i == 0 || i == span || i % 4 == 0;
            boolean post = i == 0 || i == span || i % 4 == 0;
            boolean stepUp = i > 0 && surf[i] > surf[i - 1];
            boolean stepDown = i > 0 && surf[i] < surf[i - 1];

            setTask(t, bx, s, bz, Material.AIR, StructureKind.ROAD);
            setTask(t, bx, s + 1, bz, Material.AIR, StructureKind.ROAD);
            setTask(t, bx, s + 2, bz, Material.AIR, StructureKind.ROAD);
            if (stepUp) {
               placeBlock(t, bx, s - 1, bz, p.woodStair, "facing=" + uphill + ",half=bottom", StructureKind.ROAD);
            } else if (stepDown) {
               placeBlock(t, bx, s, bz, p.woodStair, "facing=" + downhill + ",half=bottom", StructureKind.ROAD);
            } else {
               setTask(t, bx, s - 1, bz, p.plank, StructureKind.ROAD);
            }

            for (int w = -1; w <= 1; w += 2) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               setTask(t, px, s - 1, pz, p.plank, StructureKind.ROAD);
               setTask(t, px, s - 2, pz, p.log, StructureKind.ROAD);
               setTask(t, px, s, pz, post ? p.log : p.plank, StructureKind.ROAD);
               if (post) {
                  setTask(t, px, s + 1, pz, p.log, StructureKind.ROAD);
                  setTask(t, px, s + 2, pz, p.log, StructureKind.ROAD);
                  setTask(t, px, s + 3, pz, p.log, StructureKind.ROAD);
               } else {
                  setTask(t, px, s + 1, pz, Material.AIR, StructureKind.ROAD);
                  setTask(t, px, s + 2, pz, p.plank, StructureKind.ROAD);
                  setTask(t, px, s + 3, pz, p.plank, StructureKind.ROAD);
               }
               String roofFace = w < 0 ? highPos : highNeg;
               placeBlock(t, px, s + 4, pz, p.woodStair, "facing=" + roofFace + ",half=bottom", StructureKind.ROAD);
               int ex = eastWest ? bx : x + w * 2;
               int ez = eastWest ? z + w * 2 : bz;
               placeBlock(t, ex, s + 3, ez, p.woodStair, "facing=" + roofFace + ",half=bottom", StructureKind.ROAD);

               if (pierCol) {
                  if (i == 0 || i == span) {
                     addDeepFoundation(world, t, px, s - 3, pz, p.stoneBrick);
                  } else {
                     addDeepFoundation(world, t, px, s - 3, pz, p.log);
                  }
               }
            }

            if (pierCol && i > 0 && i < span) {
               setTask(t, bx, s - 2, bz, p.log, StructureKind.ROAD);
            }
            if (i == 0 || i == span) {
               setTask(t, bx, s - 2, bz, p.stoneBrick, StructureKind.ROAD);
               addDeepFoundation(world, t, bx, s - 3, bz, p.stoneBrick);
            }

            setTask(t, bx, s + 4, bz, p.strippedLog, StructureKind.ROAD);
            if (pierCol) {
               placeBlock(t, bx, s + 3, bz, Material.LANTERN, "hanging=true", StructureKind.ROAD);
            }
            if (i == 0 || i == span) {
               setTask(t, bx, s + 5, bz, bannerMat, StructureKind.BANNER);
            }
         }
      } else if (stoneBridge) {
         int bay = 4;
         int archMax = Math.max(1, Math.min(4, anchor - 2 - bedMin));

         for (int i = 0; i <= span; i++) {
            int d = minD + i;
            int bx = eastWest ? x + d : x;
            int bz = eastWest ? z : z + d;
            int s = surf[i];
            boolean pierCol = i == 0 || i == span || i % bay == 0;
            boolean stepUp = i > 0 && surf[i] > surf[i - 1];
            boolean stepDown = i > 0 && surf[i] < surf[i - 1];

            int wb;
            if (pierCol) {
               wb = ground[i];
            } else {
               int i0 = i / bay * bay;
               int i1 = Math.min(span, i0 + bay);
               double u = i1 > i0 ? (double)(i - i0) / (i1 - i0) : 0.5;
               int open = (int)Math.round(archMax * Math.sin(Math.PI * Math.max(0.0, Math.min(1.0, u))));
               wb = Math.min(s - 2, ground[i] + open);
            }
            int start = Math.min(wb, s - 2);

            for (int w = -1; w <= 1; w += 2) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               for (int yy = start; yy <= s - 2; yy++) {
                  Material m = pierCol ? p.stoneBrick : (yy == start ? p.polishedStone : p.stone);
                  setTask(t, px, yy, pz, m, StructureKind.ROAD);
               }
            }
            if (wb <= s - 2) {
               setTask(t, bx, s - 2, bz, p.stoneBrick, StructureKind.ROAD);
            }

            setTask(t, bx, s, bz, Material.AIR, StructureKind.ROAD);
            setTask(t, bx, s + 1, bz, Material.AIR, StructureKind.ROAD);
            setTask(t, bx, s + 2, bz, Material.AIR, StructureKind.ROAD);
            if (stepUp) {
               placeBlock(t, bx, s - 1, bz, p.stoneStair, "facing=" + uphill + ",half=bottom", StructureKind.ROAD);
            } else if (stepDown) {
               placeBlock(t, bx, s, bz, p.stoneStair, "facing=" + downhill + ",half=bottom", StructureKind.ROAD);
            } else {
               setTask(t, bx, s - 1, bz, p.polishedStone, StructureKind.ROAD);
            }

            boolean endPylon = i == 0 || i == span;

            for (int w = -1; w <= 1; w += 2) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               setTask(t, px, s - 1, pz, p.stoneBrick, StructureKind.ROAD);
               setTask(t, px, s, pz, endPylon || pierCol ? p.stoneBrick : p.wall, StructureKind.ROAD);
               setTask(t, px, s + 1, pz, endPylon || pierCol ? p.stoneBrick : p.wall, StructureKind.ROAD);
               setTask(t, px, s + 2, pz, p.slab, StructureKind.ROAD);
               if (endPylon) {
                  setTask(t, px, s + 3, pz, bannerMat, StructureKind.BANNER);
               } else if (i == midI) {
                  setTask(t, px, s + 3, pz, Material.LANTERN, StructureKind.ROAD);
               }
            }

            if (pierCol && i > 0 && i < span) {
               for (int w = -1; w <= 1; w += 2) {
                  int px = eastWest ? bx : x + w * 2;
                  int pz = eastWest ? z + w * 2 : bz;
                  for (int yy = Math.min(ground[i], s - 2); yy <= s + 1; yy++) {
                     setTask(t, px, yy, pz, p.stoneBrick, StructureKind.ROAD);
                  }
                  setTask(t, px, s + 2, pz, p.darkSlab, StructureKind.ROAD);
               }
            }
         }
      } else {
         int bay = 5;
         int archMax = Math.max(1, Math.min(6, anchor - 2 - bedMin));

         for (int i = 0; i <= span; i++) {
            int d = minD + i;
            int bx = eastWest ? x + d : x;
            int bz = eastWest ? z : z + d;
            int s = surf[i];
            boolean pierCol = i == 0 || i == span || i % bay == 0;
            boolean endCol = i == 0 || i == span;
            boolean stepUp = i > 0 && surf[i] > surf[i - 1];
            boolean stepDown = i > 0 && surf[i] < surf[i - 1];

            int wb;
            if (pierCol) {
               wb = ground[i];
            } else {
               int i0 = i / bay * bay;
               int i1 = Math.min(span, i0 + bay);
               double u = i1 > i0 ? (double)(i - i0) / (i1 - i0) : 0.5;
               double tri = 1.0 - Math.pow(Math.abs(2.0 * Math.max(0.0, Math.min(1.0, u)) - 1.0), 1.6);
               int open = (int)Math.round(archMax * Math.max(0.0, tri));
               wb = Math.min(s - 2, ground[i] + open);
            }
            int start = Math.min(wb, s - 2);

            for (int w = -1; w <= 1; w += 2) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               for (int yy = start; yy <= s - 2; yy++) {
                  Material m = pierCol ? p.stoneBrick : (yy == start ? p.polishedStone : p.stone);
                  setTask(t, px, yy, pz, m, StructureKind.ROAD);
               }
               if (pierCol) {
                  int qx = eastWest ? bx : x + w * 2;
                  int qz = eastWest ? z + w * 2 : bz;
                  for (int yy = Math.min(ground[i], s - 2); yy <= s - 2; yy++) {
                     setTask(t, qx, yy, qz, p.stoneBrick, StructureKind.ROAD);
                  }
                  setTask(t, qx, s - 1, qz, p.polishedStone, StructureKind.ROAD);
               }
            }
            if (wb <= s - 2) {
               setTask(t, bx, s - 2, bz, p.stoneBrick, StructureKind.ROAD);
            }

            setTask(t, bx, s, bz, Material.AIR, StructureKind.ROAD);
            setTask(t, bx, s + 1, bz, Material.AIR, StructureKind.ROAD);
            setTask(t, bx, s + 2, bz, Material.AIR, StructureKind.ROAD);
            if (stepUp) {
               placeBlock(t, bx, s - 1, bz, p.stoneStair, "facing=" + uphill + ",half=bottom", StructureKind.ROAD);
            } else if (stepDown) {
               placeBlock(t, bx, s, bz, p.stoneStair, "facing=" + downhill + ",half=bottom", StructureKind.ROAD);
            } else {
               setTask(t, bx, s - 1, bz, p.polishedStone, StructureKind.ROAD);
            }

            for (int w = -1; w <= 1; w += 2) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               setTask(t, px, s - 1, pz, p.plank, StructureKind.ROAD);
               if (endCol) {
                  setTask(t, px, s, pz, p.stoneBrick, StructureKind.ROAD);
                  setTask(t, px, s + 1, pz, p.stoneBrick, StructureKind.ROAD);
                  setTask(t, px, s + 2, pz, p.stoneBrick, StructureKind.ROAD);
                  setTask(t, px, s + 3, pz, p.stoneBrick, StructureKind.ROAD);
                  setTask(t, px, s + 4, pz, p.stoneBrick, StructureKind.ROAD);
                  setTask(t, px, s + 5, pz, p.stoneBrick, StructureKind.ROAD);
                  setTask(t, px, s + 6, pz, p.darkSlab, StructureKind.ROAD);
                  setTask(t, px, s + 7, pz, p.fence, StructureKind.ROAD);
                  setTask(t, px, s + 8, pz, bannerMat, StructureKind.BANNER);
               } else if (pierCol) {
                  setTask(t, px, s, pz, p.stoneBrick, StructureKind.ROAD);
                  setTask(t, px, s + 1, pz, p.stoneBrick, StructureKind.ROAD);
                  setTask(t, px, s + 2, pz, p.stoneBrick, StructureKind.ROAD);
                  setTask(t, px, s + 3, pz, p.darkSlab, StructureKind.ROAD);
                  setTask(t, px, s + 4, pz, Material.LANTERN, StructureKind.ROAD);
               } else {
                  setTask(t, px, s, pz, p.plank, StructureKind.ROAD);
                  setTask(t, px, s + 1, pz, p.fence, StructureKind.ROAD);
               }
            }
         }

         int k0 = Math.max(1, midI - 1);
         int k1 = Math.min(span - 1, midI + 1);
         for (int i = k0; i <= k1; i++) {
            int d = minD + i;
            int bx = eastWest ? x + d : x;
            int bz = eastWest ? z : z + d;
            int s = surf[i];
            for (int w = -1; w <= 1; w += 2) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               for (int yy = s; yy <= s + 3; yy++) {
                  setTask(t, px, yy, pz, p.log, StructureKind.ROAD);
               }
               String roofFace = w < 0 ? highPos : highNeg;
               placeBlock(t, px, s + 4, pz, p.woodStair, "facing=" + roofFace + ",half=bottom", StructureKind.ROAD);
               int ex = eastWest ? bx : x + w * 2;
               int ez = eastWest ? z + w * 2 : bz;
               placeBlock(t, ex, s + 3, ez, p.woodStair, "facing=" + roofFace + ",half=bottom", StructureKind.ROAD);
            }
            setTask(t, bx, s + 4, bz, p.darkSlab, StructureKind.ROAD);
         }
         int md = minD + midI;
         int mbx = eastWest ? x + md : x;
         int mbz = eastWest ? z : z + md;
         int ms = surf[midI];
         placeBlock(t, mbx, ms + 3, mbz, Material.LANTERN, "hanging=true", StructureKind.ROAD);
         setTask(t, mbx, ms + 5, mbz, bannerMat, StructureKind.BANNER);
      }
   }

   private static void buildAdaptiveAqueduct(
      World world, Map<Long, ChunkSnapshot> cache, List<BlockTask> t, int x, int y, int z, boolean eastWest, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      int minH = world.getMinHeight() + 1;
      int maxH = world.getMaxHeight() - 2;
      int maxReach = 18;
      int centerGy = surfaceYSnapshot(world, cache, x, z, y);
      int bankAY = TownPlanner.findSolidDryBank(world, cache, x, z, eastWest, -1, maxReach, minH, maxH);
      int bankBY = TownPlanner.findSolidDryBank(world, cache, x, z, eastWest, 1, maxReach, minH, maxH);
      if (bankAY == Integer.MIN_VALUE || bankBY == Integer.MIN_VALUE) {
         return;
      }

      int minD = -6;
      int maxEndY = Math.max(centerGy, Math.max(bankAY, bankBY));
      for (int d = -4; d >= -maxReach; d--) {
         int bx = eastWest ? x + d : x;
         int bz = eastWest ? z : z + d;
         if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
            return;
         }
         minD = d;
         int gy = surfaceYSnapshot(world, cache, bx, bz, centerGy);
         maxEndY = Math.max(maxEndY, gy);
         if (d <= -6 && gy >= centerGy + 2 && !isWaterAt(world, cache, bx, bz)) {
            break;
         }
      }

      int maxD = 6;
      for (int d = 4; d <= maxReach; d++) {
         int bx = eastWest ? x + d : x;
         int bz = eastWest ? z : z + d;
         if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
            return;
         }
         maxD = d;
         int gy = surfaceYSnapshot(world, cache, bx, bz, centerGy);
         maxEndY = Math.max(maxEndY, gy);
         if (d >= 6 && gy >= centerGy + 2 && !isWaterAt(world, cache, bx, bz)) {
            break;
         }
      }

      int floorY = Math.max(y + 3, Math.min(y + 8, maxEndY + 1));
      int waterY = floorY + 1;
      int span = maxD - minD;
      int[] ground = new int[span + 1];
      int bedMin = Integer.MAX_VALUE;
      for (int i = 0; i <= span; i++) {
         int d = minD + i;
         int bx = eastWest ? x + d : x;
         int bz = eastWest ? z : z + d;
         ground[i] = surfaceYSnapshot(world, cache, bx, bz, centerGy);
         bedMin = Math.min(bedMin, ground[i]);
      }

      int archMax = Math.max(0, Math.min(5, floorY - 2 - bedMin));
      for (int i = 0; i <= span; i++) {
         int d = minD + i;
         int bx = eastWest ? x + d : x;
         int bz = eastWest ? z : z + d;
         boolean pierCol = i % 4 == 0 || i == span;

         setTask(t, bx, floorY, bz, p.stoneBrick, StructureKind.ROAD);
         setTask(t, bx, waterY, bz, Material.WATER, StructureKind.ROAD);
         setTask(t, bx, floorY + 2, bz, Material.AIR, StructureKind.ROAD);
         setTask(t, bx, floorY + 3, bz, Material.AIR, StructureKind.ROAD);

         for (int w = -1; w <= 1; w += 2) {
            int px = eastWest ? bx : x + w;
            int pz = eastWest ? z + w : bz;
            setTask(t, px, floorY, pz, p.stoneBrick, StructureKind.ROAD);
            setTask(t, px, floorY + 1, pz, p.stoneBrick, StructureKind.ROAD);
            setTask(t, px, floorY + 2, pz, p.polishedStone, StructureKind.ROAD);
            setTask(t, px, floorY + 3, pz, p.slab, StructureKind.ROAD);
         }

         if (pierCol) {
            for (int w = -1; w <= 1; w++) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               for (int yy = Math.min(ground[i], floorY - 2); yy <= floorY - 1; yy++) {
                  setTask(t, px, yy, pz, yy == floorY - 1 ? p.polishedStone : p.stoneBrick, StructureKind.ROAD);
               }
            }
            if (i > 0 && i < span) {
               for (int w = -1; w <= 1; w += 2) {
                  int px = eastWest ? bx : x + w * 2;
                  int pz = eastWest ? z + w * 2 : bz;
                  for (int yy = Math.min(ground[i], floorY - 3); yy <= floorY - 2; yy++) {
                     setTask(t, px, yy, pz, p.stoneBrick, StructureKind.ROAD);
                  }
               }
            }
         } else {
            int i0 = i / 4 * 4;
            int i1 = Math.min(span, i0 + 4);
            double u = i1 > i0 ? (double)(i - i0) / (i1 - i0) : 0.5;
            int open = (int)Math.round(archMax * Math.sin(Math.PI * Math.max(0.0, Math.min(1.0, u))));
            int wb = Math.min(floorY - 1, ground[i] + open);

            for (int w = -1; w <= 1; w += 2) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               for (int yy = wb; yy <= floorY - 1; yy++) {
                  setTask(t, px, yy, pz, yy == wb ? p.polishedStone : p.stone, StructureKind.ROAD);
               }
            }
            if (wb <= floorY - 2) {
               setTask(t, bx, floorY - 1, bz, p.stoneBrick, StructureKind.ROAD);
            }
         }

         if (i == 0) {
            for (int w = -1; w <= 1; w += 2) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               for (int yy = floorY + 2; yy <= floorY + 5; yy++) {
                  setTask(t, px, yy, pz, yy == floorY + 4 ? p.polishedStone : p.stoneBrick, StructureKind.ROAD);
               }
               setTask(t, px, floorY + 6, pz, p.darkSlab, StructureKind.ROAD);
               setTask(t, px, floorY + 7, pz, Material.LANTERN, StructureKind.ROAD);
            }
            for (int w = -1; w <= 1; w++) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               setTask(t, px, floorY + 6, pz, p.stoneBrick, StructureKind.ROAD);
            }
            setTask(t, bx, floorY + 7, bz, bannerMat, StructureKind.BANNER);
         } else if (i == span) {
            for (int w = -1; w <= 1; w += 2) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               for (int yy = floorY + 2; yy <= floorY + 4; yy++) {
                  setTask(t, px, yy, pz, p.stoneBrick, StructureKind.ROAD);
               }
               setTask(t, px, floorY + 5, pz, p.darkSlab, StructureKind.ROAD);
               setTask(t, px, floorY + 6, pz, Material.LANTERN, StructureKind.ROAD);
            }
         } else if (pierCol && i % 8 == 0) {
            for (int w = -1; w <= 1; w += 2) {
               int px = eastWest ? bx : x + w;
               int pz = eastWest ? z + w : bz;
               setTask(t, px, floorY + 4, pz, Material.LANTERN, StructureKind.ROAD);
            }
         }
      }

      int basinX = eastWest ? x + maxD + 2 : x;
      int basinZ = eastWest ? z : z + maxD + 2;
      int basinY = surfaceYSnapshot(world, cache, basinX, basinZ, y);

      for (int ox = -2; ox <= 2; ox++) {
         for (int oz = -2; oz <= 2; oz++) {
            boolean rim = Math.abs(ox) == 2 || Math.abs(oz) == 2;
            boolean corner = Math.abs(ox) == 2 && Math.abs(oz) == 2;
            addDeepFoundation(world, t, basinX + ox, basinY - 2, basinZ + oz, p.stone);
            setTask(t, basinX + ox, basinY - 1, basinZ + oz, p.stoneBrick, StructureKind.ROAD);
            if (rim) {
               setTask(t, basinX + ox, basinY, basinZ + oz, corner ? p.polishedStone : p.stoneBrick, StructureKind.ROAD);
            } else {
               setTask(t, basinX + ox, basinY, basinZ + oz, Material.WATER, StructureKind.ROAD);
            }
         }
      }
      for (int ox = -1; ox <= 1; ox += 2) {
         for (int oz = -1; oz <= 1; oz += 2) {
            setTask(t, basinX + ox, basinY + 1, basinZ + oz, p.stoneBrick, StructureKind.ROAD);
            setTask(t, basinX + ox, basinY + 2, basinZ + oz, Material.LANTERN, StructureKind.ROAD);
         }
      }
   }

   private static void buildAdaptiveDockPier(
      World world, Map<Long, ChunkSnapshot> cache, List<BlockTask> t, int x, int y, int z, BlockFace dir, BlueprintPlanner.Palette p, Material bannerMat
   ) {
      if (!TownPlanner.hasDeepShoreline(world, cache, x, z, dir)) {
         return;
      }

      int dxStep = dir.getModX();
      int dzStep = dir.getModZ();
      int waterLen = 4;

      for (int step = 3; step <= 11; waterLen = step++) {
         int px = x + dxStep * step;
         int pz = z + dzStep * step;
         if (!world.isChunkLoaded(px >> 4, pz >> 4) || !isWaterAt(world, cache, px, pz)) {
            break;
         }
      }

      int perpX = dzStep != 0 ? 1 : 0;
      int perpZ = dxStep != 0 ? 1 : 0;
      StructureKind kind = StructureKind.BUILDING;

      for (int d = -2; d <= waterLen; d++) {
         int width = d >= waterLen - 1 ? 2 : 1;
         for (int w = -width; w <= width; w++) {
            int bx = x + dxStep * d + perpX * w;
            int bz = z + dzStep * d + perpZ * w;
            boolean landing = d < 0;
            Material deck = landing ? (d == -2 ? p.stoneBrick : p.stone) : p.plank;
            t.add(new BlockTask(bx, y, bz, deck, kind));
            t.add(new BlockTask(bx, y + 1, bz, Material.AIR, kind));
            t.add(new BlockTask(bx, y + 2, bz, Material.AIR, kind));
            t.add(new BlockTask(bx, y + 3, bz, Material.AIR, kind));
            if (landing) {
               addFoundation(world, t, bx, y - 1, bz, p.stone);
            } else if (d % 3 == 0 || d >= waterLen - 1 || Math.abs(w) == width) {
               addDeepFoundation(world, t, bx, y - 1, bz, p.log);
            }
         }
      }

      int bxBanner = x - dxStep * 2 - perpX;
      int bzBanner = z - dzStep * 2 - perpZ;
      t.add(new BlockTask(bxBanner, y + 1, bzBanner, p.log, kind));
      t.add(new BlockTask(bxBanner, y + 2, bzBanner, p.log, kind));
      t.add(new BlockTask(bxBanner, y + 3, bzBanner, bannerMat, StructureKind.BANNER));
      int bxLamp = x - dxStep * 2 + perpX;
      int bzLamp = z - dzStep * 2 + perpZ;
      t.add(new BlockTask(bxLamp, y + 1, bzLamp, p.log, kind));
      t.add(new BlockTask(bxLamp, y + 2, bzLamp, p.log, kind));
      t.add(new BlockTask(bxLamp, y + 3, bzLamp, Material.LANTERN, kind));

      for (int d : new int[]{0, 2}) {
         for (int w : new int[]{-1, 1}) {
            int bx = x + dxStep * d + perpX * w;
            int bz = z + dzStep * d + perpZ * w;
            for (int dy = 1; dy <= 4; dy++) {
               t.add(new BlockTask(bx, y + dy, bz, p.log, kind));
            }
         }
      }

      for (int d = -1; d <= 4; d++) {
         for (int w = -2; w <= 2; w++) {
            int bx = x + dxStep * d + perpX * w;
            int bz = z + dzStep * d + perpZ * w;
            if (w == 0) {
               t.add(new BlockTask(bx, y + 5, bz, p.strippedLog, kind));
               t.add(new BlockTask(bx, y + 6, bz, p.darkSlab, kind));
            } else {
               int aw = Math.abs(w);
               int sign = w > 0 ? 1 : -1;
               String face = lwFace(-perpX * sign, -perpZ * sign);
               t.add(new BlockTask(bx, y + (aw == 1 ? 5 : 4), bz, p.woodStair, "facing=" + face + ",half=bottom", kind));
            }
         }
      }

      for (int d : new int[]{0, 2}) {
         for (int w : new int[]{-1, 1}) {
            int bx = x + dxStep * d + perpX * w;
            int bz = z + dzStep * d + perpZ * w;
            setTask(t, bx, y + 4, bz, p.plank, kind);
         }
      }

      for (int d = 3; d <= waterLen - 2; d++) {
         boolean pile = d % 3 == 0;
         for (int w : new int[]{-1, 1}) {
            int bx = x + dxStep * d + perpX * w;
            int bz = z + dzStep * d + perpZ * w;
            if (pile) {
               t.add(new BlockTask(bx, y + 1, bz, p.log, kind));
               t.add(new BlockTask(bx, y + 2, bz, p.log, kind));
            } else {
               t.add(new BlockTask(bx, y + 1, bz, p.fence, kind));
            }
         }
      }

      for (int d : new int[]{waterLen - 1, waterLen}) {
         for (int w = -2; w <= 2; w++) {
            int bx = x + dxStep * d + perpX * w;
            int bz = z + dzStep * d + perpZ * w;
            t.add(new BlockTask(bx, y + 1, bz, Material.AIR, kind));
            t.add(new BlockTask(bx, y + 2, bz, Material.AIR, kind));
            t.add(new BlockTask(bx, y + 3, bz, Material.AIR, kind));
         }
      }

      for (int w = -2; w <= 2; w++) {
         int bx = x + dxStep * waterLen + perpX * w;
         int bz = z + dzStep * waterLen + perpZ * w;
         if (Math.abs(w) == 2) {
            t.add(new BlockTask(bx, y + 1, bz, p.log, kind));
            t.add(new BlockTask(bx, y + 2, bz, p.log, kind));
            t.add(new BlockTask(bx, y + 3, bz, Material.LANTERN, kind));
         } else {
            t.add(new BlockTask(bx, y + 1, bz, p.fence, kind));
         }
      }

      for (int w : new int[]{-2, 2}) {
         int bx = x + dxStep * (waterLen - 1) + perpX * w;
         int bz = z + dzStep * (waterLen - 1) + perpZ * w;
         t.add(new BlockTask(bx, y + 1, bz, p.fence, kind));
      }

      t.add(new BlockTask(x - dxStep - perpX, y + 1, z - dzStep - perpZ, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.GRANARY));
      t.add(new BlockTask(x - dxStep + perpX, y + 1, z - dzStep + perpZ, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + dxStep + perpX, y + 1, z + dzStep + perpZ, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));

      int tipD = waterLen - 1;
      t.add(new BlockTask(x + dxStep * tipD - perpX, y + 1, z + dzStep * tipD - perpZ, p.woodStair, "facing=" + lwFace(dxStep, dzStep) + ",half=bottom", kind));
      t.add(new BlockTask(x + dxStep * tipD + perpX, y + 1, z + dzStep * tipD + perpZ, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.GRANARY));
   }

   private static void applyTerrainAdaptation(
      World world, Map<Long, ChunkSnapshot> cache, List<BlockTask> t, String blueprint, int ox, int oy, int oz, BlockFace dir, BlueprintPlanner.Palette p
   ) {
      StructureKind kind = kindOf(blueprint);
      if (kind != StructureKind.ROAD
         && kind != StructureKind.WALL
         && kind != StructureKind.FARM
         && kind != StructureKind.BANNER
         && !blueprint.equals("street-lamp")
         && !blueprint.equals("border-post")
         && !blueprint.equals("dock-pier")
         && !blueprint.equals("viewing-platform")) {
         int[] half = footprintHalfExtents(blueprint, dir);
         int fwdX = dir.getModX();
         int fwdZ = dir.getModZ();
         int frontDist = (fwdX != 0 ? half[0] : half[1]) + 1;
         int entryX = ox + fwdX * frontDist;
         int entryZ = oz + fwdZ * frontDist;
         if (world.isChunkLoaded(entryX >> 4, entryZ >> 4)) {
            int frontGy = surfaceYSnapshot(world, cache, entryX, entryZ, oy);
            if (frontGy < oy) {
               int drop = Math.min(48, oy - frontGy);
               String downFacing = dir.getOppositeFace().name().toLowerCase(Locale.ROOT);

               for (int s = 0; s < drop; s++) {
                  int sx = entryX + fwdX * s;
                  int sz = entryZ + fwdZ * s;
                  int sy = oy - s;
                  if (!world.isChunkLoaded(sx >> 4, sz >> 4)) {
                     break;
                  }

                  int stepGround = surfaceYSnapshot(world, cache, sx, sz, sy);
                  if (s > 0 && sy <= stepGround) {
                     break;
                  }

                  addDeepFoundation(world, t, sx, sy - 1, sz, p.stone);
                  t.add(new BlockTask(sx, sy, sz, p.stoneStair, "facing=" + downFacing + ",half=bottom", kind));
                  t.add(new BlockTask(sx, sy + 1, sz, Material.AIR, kind));
                  t.add(new BlockTask(sx, sy + 2, sz, Material.AIR, kind));
               }
            }
         }

         if (kind == StructureKind.HOUSE || kind == StructureKind.HALL || kind == StructureKind.WORKSHOP) {
            BlockFace[] sides = new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

            for (BlockFace side : sides) {
               if (side != dir) {
                  int reach = (side.getModX() != 0 ? half[0] : half[1]) + 1;
                  int cx = ox + side.getModX() * reach;
                  int cz = oz + side.getModZ() * reach;
                  if (world.isChunkLoaded(cx >> 4, cz >> 4) && !isWaterAt(world, cache, cx, cz)) {
                     int sideGy = surfaceYSnapshot(world, cache, cx, cz, oy);
                     if (oy - sideGy >= 3 && oy - sideGy <= 10) {
                        int perpX = side.getModZ() != 0 ? 1 : 0;
                        int perpZ = side.getModX() != 0 ? 1 : 0;

                        for (int w = -1; w <= 1; w++) {
                           int bx = cx + perpX * w;
                           int bz = cz + perpZ * w;
                           if (world.isChunkLoaded(bx >> 4, bz >> 4)) {
                              t.add(new BlockTask(bx, oy, bz, p.plank, kind));
                              t.add(new BlockTask(bx, oy + 1, bz, p.fence, kind));
                              if (Math.abs(w) == 1) {
                                 addDeepFoundation(world, t, bx, oy - 1, bz, p.log);
                              }
                           }
                        }

                        t.add(new BlockTask(cx + perpX, oy + 2, cz + perpZ, Material.LANTERN, kind));
                        break;
                     }
                  }
               }
            }
         }
      }
   }

   private static String lwFace(int vx, int vz) {
      if (vz > 0) {
         return "south";
      }
      if (vz < 0) {
         return "north";
      }
      return vx > 0 ? "east" : "west";
   }

   private static void lwOctagonalCanopy(List<BlockTask> t, int x, int baseY, int z, int radius, Material slab, Material cap, StructureKind kind) {
      for (int k = 0; k <= radius; k++) {
         int h = radius - k;
         for (int dx = -h; dx <= h; dx++) {
            for (int dz = -h; dz <= h; dz++) {
               if (Math.abs(dx) == h && Math.abs(dz) == h) {
                  continue;
               }
               t.add(new BlockTask(x + dx, baseY + k, z + dz, h == 0 ? cap : slab, kind));
            }
         }
      }
   }

   private static void lwGambrelRoof(
      List<BlockTask> t, int x, int baseY, int z, int halfX, int halfZ, Material stairMat, Material ridgeSlab, Material gableWall, Material trimMat, StructureKind kind
   ) {
      int ridgeY = baseY + halfX + 1;

      for (int dx = -halfX - 1; dx <= halfX + 1; dx++) {
         int ad = Math.abs(dx);
         for (int dz = -halfZ - 1; dz <= halfZ + 1; dz++) {
            if (dx == 0) {
               t.add(new BlockTask(x, ridgeY - 1, z + dz, trimMat, kind));
               t.add(new BlockTask(x, ridgeY, z + dz, ridgeSlab, kind));
            } else {
               String face = dx < 0 ? "east" : "west";
               int roofY = ad == halfX + 1 ? baseY : (ad == halfX ? baseY + 1 : baseY + 1 + (halfX - ad));
               if (ad == halfX && Math.abs(dz) <= halfZ) {
                  t.add(new BlockTask(x + dx, baseY, z + dz, stairMat, "facing=" + face + ",half=bottom", kind));
               }
               t.add(new BlockTask(x + dx, roofY, z + dz, stairMat, "facing=" + face + ",half=bottom", kind));
            }
         }
      }

      for (int gz : new int[]{-halfZ, halfZ}) {
         for (int dx = -halfX; dx <= halfX; dx++) {
            int ad = Math.abs(dx);
            int roofY = ad == 0 ? ridgeY - 1 : (ad == halfX ? baseY + 1 : baseY + 1 + (halfX - ad));
            int topY = roofY - 1;
            for (int gy = baseY; gy <= topY; gy++) {
               t.add(new BlockTask(x + dx, gy, z + gz, gableWall, kind));
            }
         }
      }
   }

   private static void buildApiaryGarden(World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat) {
      StructureKind kind = StructureKind.FARM;

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            t.add(new BlockTask(x + dx, y - 1, z + dz, Material.DIRT, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, Material.DIRT);
            t.add(new BlockTask(x + dx, y, z + dz, Material.GRASS_BLOCK, kind));
            t.add(new BlockTask(x + dx, y + 1, z + dz, Material.AIR, kind));
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean ring = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            if (!ring) {
               continue;
            }
            boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
            if (dx == 0 && dz == 3) {
               t.add(new BlockTask(x, y + 1, z + 3, p.gate, "facing=south", kind));
            } else if (corner) {
               t.add(new BlockTask(x + dx, y + 1, z + dz, p.stoneBrick, kind));
            } else {
               t.add(new BlockTask(x + dx, y + 1, z + dz, p.fence, kind));
            }
         }
      }

      for (int sx : new int[]{-1, 1}) {
         setTask(t, x + sx, y + 1, z + 3, p.log, kind);
         setTask(t, x + sx, y + 2, z + 3, p.log, kind);
         setTask(t, x + sx, y + 3, z + 3, p.log, kind);
      }
      for (int dx = -1; dx <= 1; dx++) {
         t.add(new BlockTask(x + dx, y + 4, z + 3, p.strippedLog, kind));
      }
      t.removeIf(task -> task.x() == x && task.y() == y + 3 && task.z() == z + 3);
      t.add(new BlockTask(x, y + 3, z + 3, Material.LANTERN, "hanging=true", kind));

      for (int sx : new int[]{-3, 3}) {
         for (int sz : new int[]{-3, -1}) {
            for (int dy = 1; dy <= 4; dy++) {
               setTask(t, x + sx, y + dy, z + sz, p.log, kind);
            }
         }
      }
      buildGableRoofAlongX(t, x, y + 4, z - 2, 2, 1, p.woodStair, p.darkSlab, p.plank, p.strippedLog, kind);

      for (int dz = -1; dz <= 2; dz++) {
         setTask(t, x, y, z + dz, p.roadEdge, kind);
      }

      for (int dx : new int[]{-2, 0, 2}) {
         setTask(t, x + dx, y + 1, z - 2, p.log, kind);
         t.add(new BlockTask(x + dx, y + 2, z - 2, Material.BEEHIVE, "facing=south", kind));
      }
      t.add(new BlockTask(x, y + 4, z - 2, Material.LANTERN, "hanging=true", kind));

      Material[] blooms = new Material[]{Material.POPPY, Material.CORNFLOWER, Material.AZURE_BLUET, Material.DANDELION};
      for (int dz = -1; dz <= 1; dz++) {
         for (int dx : new int[]{-2, -1, 1, 2}) {
            int column = dx < 0 ? dx + 2 : dx + 1;
            Material bloom = blooms[(column + (dz == 0 ? 0 : 2)) % 4];
            t.add(new BlockTask(x + dx, y + 1, z + dz, bloom, kind));
         }
      }
      t.add(new BlockTask(x - 2, y + 1, z + 2, Material.COMPOSTER, kind));
      t.add(new BlockTask(x + 2, y + 1, z + 2, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.GRANARY));
   }

   private static void buildTrainingYard(World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat) {
      StructureKind kind = StructureKind.BUILDING;

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean border = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, p.stone);
            t.add(new BlockTask(x + dx, y, z + dz, border ? p.stoneBrick : Material.COARSE_DIRT, kind));
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            boolean ring = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            if (!ring) {
               continue;
            }
            boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
            if (dx == 0 && dz == 3) {
               t.add(new BlockTask(x, y + 1, z + 3, p.gate, "facing=south", kind));
            } else if (corner) {
               t.add(new BlockTask(x + dx, y + 1, z + dz, p.stoneBrick, kind));
               t.add(new BlockTask(x + dx, y + 2, z + dz, p.log, kind));
               if (dz < 0) {
                  t.add(new BlockTask(x + dx, y + 3, z + dz, p.log, kind));
                  t.add(new BlockTask(x + dx, y + 4, z + dz, bannerMat, StructureKind.BANNER));
               } else {
                  t.add(new BlockTask(x + dx, y + 3, z + dz, Material.LANTERN, kind));
               }
            } else if (dz == -3) {
               t.add(new BlockTask(x + dx, y + 1, z + dz, p.stoneBrick, kind));
               t.add(new BlockTask(x + dx, y + 2, z + dz, p.stoneBrick, kind));
               if (Math.abs(dx) % 2 == 1) {
                  t.add(new BlockTask(x + dx, y + 3, z + dz, p.darkSlab, kind));
               }
            } else if (dz == 3) {
               t.add(new BlockTask(x + dx, y + 1, z + dz, p.fence, kind));
            } else {
               t.add(new BlockTask(x + dx, y + 1, z + dz, p.stoneBrick, kind));
               t.add(new BlockTask(x + dx, y + 2, z + dz, p.fence, kind));
            }
         }
      }

      for (int dz = -2; dz <= 2; dz++) {
         setTask(t, x, y, z + dz, p.polishedStone, kind);
      }
      for (int dx : new int[]{-2, 0, 2}) {
         t.add(new BlockTask(x + dx, y + 3, z - 3, Material.TARGET, kind));
         t.add(new BlockTask(x + dx, y + 1, z - 2, Material.HAY_BLOCK, kind));
      }
      for (int dx : new int[]{-1, 1}) {
         t.add(new BlockTask(x + dx, y + 1, z, p.strippedLog, kind));
         t.add(new BlockTask(x + dx, y + 2, z, p.fence, kind));
         t.add(new BlockTask(x + dx, y + 3, z, Material.CARVED_PUMPKIN, "facing=" + (dx < 0 ? "east" : "west"), kind));
      }
      t.add(new BlockTask(x - 2, y + 1, z + 2, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 2, y + 1, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 2, y + 1, z + 2, Material.GRINDSTONE, "facing=west", kind));
      t.add(new BlockTask(x + 2, y + 1, z + 1, Material.ANVIL, "facing=west", kind));
   }

   private static void buildStablePost(World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat) {
      StructureKind kind = StructureKind.BUILDING;

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            t.add(new BlockTask(x + dx, y - 1, z + dz, p.stone, kind));
            addFoundation(world, t, x + dx, y - 2, z + dz, p.stone);
            t.add(new BlockTask(x + dx, y, z + dz, dx == 0 ? p.plank : p.stoneBrick, kind));
            t.add(new BlockTask(x + dx, y + 1, z + dz, Material.AIR, kind));
         }
      }

      for (int side : new int[]{-3, 3}) {
         for (int dz = -2; dz <= 2; dz++) {
            for (int dy = 1; dy <= 4; dy++) {
               boolean corner = Math.abs(dz) == 2;
               boolean window = dz == 0 && (dy == 2 || dy == 3);
               Material mat;
               if (corner) {
                  mat = p.log;
               } else if (dy == 1) {
                  mat = p.stoneBrick;
               } else if (window) {
                  mat = Material.GLASS;
               } else {
                  mat = p.plank;
               }
               t.add(new BlockTask(x + side, y + dy, z + dz, mat, kind));
            }
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dy = 1; dy <= 4; dy++) {
            boolean corner = Math.abs(dx) == 3;
            boolean window = Math.abs(dx) == 1 && (dy == 2 || dy == 3);
            Material mat;
            if (corner) {
               mat = p.log;
            } else if (dy == 1) {
               mat = p.stoneBrick;
            } else if (window) {
               mat = Material.GLASS;
            } else {
               mat = p.plank;
            }
            t.add(new BlockTask(x + dx, y + dy, z - 2, mat, kind));
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dy = 1; dy <= 4; dy++) {
            if (Math.abs(dx) == 3) {
               t.add(new BlockTask(x + dx, y + dy, z + 2, p.log, kind));
            } else if (dx == 0) {
               t.add(new BlockTask(x, y + dy, z + 2, p.log, kind));
            } else if (dy == 1) {
               if (Math.abs(dx) == 1) {
                  t.add(new BlockTask(x + dx, y + 1, z + 2, p.gate, "facing=south", kind));
               } else {
                  t.add(new BlockTask(x + dx, y + 1, z + 2, p.fence, kind));
               }
            } else if (dy == 4) {
               t.add(new BlockTask(x + dx, y + 4, z + 2, p.strippedLog, kind));
            }
         }
      }

      lwGambrelRoof(t, x, y + 5, z, 3, 2, p.woodStair, p.darkSlab, p.plank, p.strippedLog, kind);
      setTask(t, x, y + 6, z + 2, Material.HAY_BLOCK, kind);
      setTask(t, x, y + 7, z + 2, Material.HAY_BLOCK, kind);
      setTask(t, x, y + 6, z - 2, Material.GLASS, kind);
      t.add(new BlockTask(x, y + 10, z + 3, bannerMat, StructureKind.BANNER));

      for (int dx = -2; dx <= 2; dx++) {
         t.add(new BlockTask(x + dx, y + 4, z, p.strippedLog, kind));
      }
      t.add(new BlockTask(x, y + 3, z, Material.LANTERN, "hanging=true", kind));

      for (int side : new int[]{-1, 1}) {
         t.add(new BlockTask(x + side, y + 1, z - 1, p.fence, kind));
         t.add(new BlockTask(x + side, y + 1, z, p.fence, kind));
         t.add(new BlockTask(x + side * 2, y + 1, z - 1, Material.HAY_BLOCK, kind));
         t.add(new BlockTask(x + side * 2, y + 1, z, Material.WATER_CAULDRON, "level=3", kind));
      }
      t.add(new BlockTask(x - 2, y + 1, z + 1, Material.CHEST, null, StructureKind.STORAGE, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 2, y + 1, z + 1, Material.BARREL, null, StructureKind.STORAGE, ContainerRole.GRANARY));
   }

   private static Material woolFor(String dyeName) {
      try {
         return Material.valueOf(dyeName + "_WOOL");
      } catch (IllegalArgumentException ignored) {
         return Material.RED_WOOL;
      }
   }

   private static BlueprintPlanner.Palette paletteFor(Biome biome) {
      if (biome == null) {
         return new BlueprintPlanner.Palette(
            Material.COBBLESTONE,
            Material.STONE_BRICKS,
            Material.POLISHED_ANDESITE,
            Material.COBBLESTONE_WALL,
            Material.OAK_LOG,
            Material.STRIPPED_OAK_LOG,
            Material.OAK_PLANKS,
            Material.OAK_FENCE,
            Material.OAK_FENCE_GATE,
            Material.OAK_SLAB,
            Material.SPRUCE_SLAB,
            Material.LANTERN,
            Material.COBBLESTONE,
            Material.GRAVEL,
            Material.OAK_WALL_SIGN,
            Material.OAK_SIGN,
            Material.COBBLESTONE_STAIRS,
            Material.OAK_DOOR,
            Material.OAK_STAIRS
         );
      }

      String name = biome.getKey().getKey();
      if (name.contains("desert") || name.contains("badlands")) {
         return new BlueprintPlanner.Palette(
            Material.SANDSTONE,
            Material.SMOOTH_SANDSTONE,
            Material.CUT_SANDSTONE,
            Material.SANDSTONE_WALL,
            Material.ACACIA_LOG,
            Material.STRIPPED_ACACIA_LOG,
            Material.ACACIA_PLANKS,
            Material.ACACIA_FENCE,
            Material.ACACIA_FENCE_GATE,
            Material.SANDSTONE_SLAB,
            Material.TERRACOTTA,
            Material.LANTERN,
            Material.SMOOTH_SANDSTONE,
            Material.SANDSTONE,
            Material.ACACIA_WALL_SIGN,
            Material.ACACIA_SIGN,
            Material.SANDSTONE_STAIRS,
            Material.ACACIA_DOOR,
            Material.ACACIA_STAIRS
         );
      } else if (name.contains("cherry")) {
         return new BlueprintPlanner.Palette(
            Material.COBBLESTONE,
            Material.STONE_BRICKS,
            Material.CALCITE,
            Material.STONE_BRICK_WALL,
            Material.CHERRY_LOG,
            Material.STRIPPED_CHERRY_LOG,
            Material.CHERRY_PLANKS,
            Material.CHERRY_FENCE,
            Material.CHERRY_FENCE_GATE,
            Material.CHERRY_SLAB,
            Material.DARK_OAK_SLAB,
            Material.LANTERN,
            Material.POLISHED_DIORITE,
            Material.GRAVEL,
            Material.CHERRY_WALL_SIGN,
            Material.CHERRY_SIGN,
            Material.STONE_BRICK_STAIRS,
            Material.CHERRY_DOOR,
            Material.CHERRY_STAIRS
         );
      } else if (name.contains("swamp") || name.contains("mangrove")) {
         return new BlueprintPlanner.Palette(
            Material.COBBLED_DEEPSLATE,
            Material.MUD_BRICKS,
            Material.POLISHED_DEEPSLATE,
            Material.MUD_BRICK_WALL,
            Material.MANGROVE_LOG,
            Material.STRIPPED_MANGROVE_LOG,
            Material.MANGROVE_PLANKS,
            Material.MANGROVE_FENCE,
            Material.MANGROVE_FENCE_GATE,
            Material.MANGROVE_SLAB,
            Material.MUD_BRICK_SLAB,
            Material.LANTERN,
            Material.MUD_BRICKS,
            Material.PACKED_MUD,
            Material.MANGROVE_WALL_SIGN,
            Material.MANGROVE_SIGN,
            Material.COBBLED_DEEPSLATE_STAIRS,
            Material.MANGROVE_DOOR,
            Material.MANGROVE_STAIRS
         );
      } else if (name.contains("jungle") || name.contains("bamboo")) {
         return new BlueprintPlanner.Palette(
            Material.MOSSY_COBBLESTONE,
            Material.MOSSY_STONE_BRICKS,
            Material.SMOOTH_STONE,
            Material.MOSSY_COBBLESTONE_WALL,
            Material.JUNGLE_LOG,
            Material.STRIPPED_JUNGLE_LOG,
            Material.JUNGLE_PLANKS,
            Material.JUNGLE_FENCE,
            Material.JUNGLE_FENCE_GATE,
            Material.JUNGLE_SLAB,
            Material.DARK_OAK_SLAB,
            Material.LANTERN,
            Material.MOSSY_COBBLESTONE,
            Material.COARSE_DIRT,
            Material.JUNGLE_WALL_SIGN,
            Material.JUNGLE_SIGN,
            Material.MOSSY_COBBLESTONE_STAIRS,
            Material.JUNGLE_DOOR,
            Material.JUNGLE_STAIRS
         );
      } else if (name.contains("taiga")
         || name.contains("snow")
         || name.contains("grove")
         || name.contains("peaks")
         || name.contains("windswept")
         || name.contains("frozen")) {
         return new BlueprintPlanner.Palette(
            Material.COBBLED_DEEPSLATE,
            Material.STONE_BRICKS,
            Material.POLISHED_ANDESITE,
            Material.STONE_BRICK_WALL,
            Material.SPRUCE_LOG,
            Material.STRIPPED_SPRUCE_LOG,
            Material.SPRUCE_PLANKS,
            Material.SPRUCE_FENCE,
            Material.SPRUCE_FENCE_GATE,
            Material.SPRUCE_SLAB,
            Material.DARK_OAK_SLAB,
            Material.LANTERN,
            Material.COBBLESTONE,
            Material.GRAVEL,
            Material.SPRUCE_WALL_SIGN,
            Material.SPRUCE_SIGN,
            Material.DEEPSLATE_BRICK_STAIRS,
            Material.SPRUCE_DOOR,
            Material.SPRUCE_STAIRS
         );
      } else if (name.contains("savanna")) {
         return new BlueprintPlanner.Palette(
            Material.COBBLESTONE,
            Material.STONE_BRICKS,
            Material.PACKED_MUD,
            Material.COBBLESTONE_WALL,
            Material.ACACIA_LOG,
            Material.STRIPPED_ACACIA_LOG,
            Material.ACACIA_PLANKS,
            Material.ACACIA_FENCE,
            Material.ACACIA_FENCE_GATE,
            Material.ACACIA_SLAB,
            Material.MUD_BRICK_SLAB,
            Material.LANTERN,
            Material.PACKED_MUD,
            Material.GRAVEL,
            Material.ACACIA_WALL_SIGN,
            Material.ACACIA_SIGN,
            Material.COBBLESTONE_STAIRS,
            Material.ACACIA_DOOR,
            Material.ACACIA_STAIRS
         );
      } else {
         return name.contains("birch")
            ? new BlueprintPlanner.Palette(
               Material.COBBLESTONE,
               Material.STONE_BRICKS,
               Material.POLISHED_DIORITE,
               Material.COBBLESTONE_WALL,
               Material.BIRCH_LOG,
               Material.STRIPPED_BIRCH_LOG,
               Material.BIRCH_PLANKS,
               Material.BIRCH_FENCE,
               Material.BIRCH_FENCE_GATE,
               Material.BIRCH_SLAB,
               Material.SPRUCE_SLAB,
               Material.LANTERN,
               Material.COBBLESTONE,
               Material.GRAVEL,
               Material.BIRCH_WALL_SIGN,
               Material.BIRCH_SIGN,
               Material.STONE_BRICK_STAIRS,
               Material.BIRCH_DOOR,
               Material.BIRCH_STAIRS
            )
            : new BlueprintPlanner.Palette(
               Material.COBBLESTONE,
               Material.STONE_BRICKS,
               Material.POLISHED_ANDESITE,
               Material.COBBLESTONE_WALL,
               Material.OAK_LOG,
               Material.STRIPPED_OAK_LOG,
               Material.OAK_PLANKS,
               Material.OAK_FENCE,
               Material.OAK_FENCE_GATE,
               Material.OAK_SLAB,
               Material.SPRUCE_SLAB,
               Material.LANTERN,
               Material.COBBLESTONE,
               Material.GRAVEL,
               Material.OAK_WALL_SIGN,
               Material.OAK_SIGN,
               Material.COBBLESTONE_STAIRS,
               Material.OAK_DOOR,
               Material.OAK_STAIRS
            );
      }
   }

   public static List<BlockTask> planWallEdge(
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
      int refY
   ) {
      int len = Math.max(Math.abs(x2 - x1), Math.abs(z2 - z1));
      int stepX = Integer.compare(x2, x1);
      int stepZ = Integer.compare(z2, z1);
      int[] ground = new int[len + 1];

      for (int i = 0; i <= len; i++) {
         int bx = x1 + stepX * i;
         int bz = z1 + stepZ * i;
         if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
            return List.of();
         }
         ground[i] = ConstructionService.naturalGroundY(world, bx, bz);
      }

      boolean isStone = "stone-wall".equals(wallBp);
      int[] top = WallAltitude.profile(ground, refY, WallAltitude.MAX_RISE, isStone ? 2 : 1, 1);
      boolean[] broken = WallAltitude.breaks(ground, refY);
      BlueprintPlanner.Palette p = paletteFor(world.getBiome(x1, refY, z1));
      Material bannerMat = polity.heraldry().bannerMaterial();
      int mid = len / 2;
      List<BlockTask> t = new ArrayList<>(len * 6);

      for (int i = 0; i <= len; i++) {
         if (broken[i]) {
            continue;
         }

         int bx = x1 + stepX * i;
         int bz = z1 + stepZ * i;
         int by = ground[i];
         int ty = top[i];
         boolean isCorner = i == 0 && buildStartCorner || i == len && buildEndCorner;
         boolean isGateCenter = includeGate && len >= 14 && i == mid;
         boolean isGateFlank = includeGate && len >= 14 && (i == mid - 1 || i == mid + 1);
         if (isGateCenter) {
            addBoundedFoundation(world, t, bx, by - 1, bz, p.stone, WallAltitude.MAX_FOUNDATION);
            String gateFacing = z1 == z2 ? "facing=south" : "facing=east";
            int lintelY = Math.max(ty + 1, by + 3);
            t.add(new BlockTask(bx, by, bz, p.gate, gateFacing, StructureKind.GATE));
            t.add(new BlockTask(bx, by + 1, bz, p.gate, gateFacing, StructureKind.GATE));
            t.add(new BlockTask(bx, by + 2, bz, Material.AIR, StructureKind.GATE));

            for (int wy = by + 3; wy <= lintelY; wy++) {
               t.add(new BlockTask(bx, wy, bz, isStone ? p.stoneBrick : p.log, StructureKind.GATE));
            }

            t.add(new BlockTask(bx, lintelY + 1, bz, isStone ? p.wall : p.fence, StructureKind.GATE));
            if (lintelY + 2 <= by + 5) {
               t.add(new BlockTask(bx, lintelY + 2, bz, bannerMat, StructureKind.BANNER));
            }
         } else if (isGateFlank) {
            addBoundedFoundation(world, t, bx, by - 1, bz, p.stone, WallAltitude.MAX_FOUNDATION);

            for (int wy = by; wy <= ty + 1; wy++) {
               t.add(new BlockTask(bx, wy, bz, isStone ? p.stoneBrick : p.log, StructureKind.GATE));
            }

            t.add(new BlockTask(bx, ty + 2, bz, Material.LANTERN, StructureKind.GATE));
         } else if (isCorner) {
            addBoundedFoundation(world, t, bx, by - 1, bz, p.stone, WallAltitude.MAX_FOUNDATION);

            for (int wy = by; wy <= ty + 1; wy++) {
               t.add(new BlockTask(bx, wy, bz, isStone ? p.stoneBrick : p.log, StructureKind.WALL));
            }

            t.add(new BlockTask(bx, ty + 2, bz, isStone ? p.wall : p.fence, StructureKind.WALL));
            if (ty + 3 <= by + 5) {
               t.add(new BlockTask(bx, ty + 3, bz, Material.LANTERN, StructureKind.WALL));
            }
         } else if (isStone) {
            addBoundedFoundation(world, t, bx, by - 1, bz, p.stone, WallAltitude.MAX_FOUNDATION);

            for (int wy = by; wy <= ty; wy++) {
               t.add(new BlockTask(bx, wy, bz, wy == by ? p.stone : p.stoneBrick, StructureKind.WALL));
            }

            if (i % 2 == 0) {
               t.add(new BlockTask(bx, ty + 1, bz, p.wall, StructureKind.WALL));
            }

            if (i % 8 == 0 && Math.abs(i - mid) > 2) {
               t.add(new BlockTask(bx, ty + 2, bz, bannerMat, StructureKind.BANNER));
            }
         } else {
            addBoundedFoundation(world, t, bx, by - 1, bz, p.stone, WallAltitude.MAX_FOUNDATION);

            for (int wy = by; wy <= ty; wy++) {
               t.add(new BlockTask(bx, wy, bz, p.log, StructureKind.WALL));
            }

            t.add(new BlockTask(bx, ty + 1, bz, p.fence, StructureKind.WALL));
            if (i % 6 == 0 && Math.abs(i - mid) > 2) {
               t.add(new BlockTask(bx, ty + 2, bz, Material.LANTERN, StructureKind.WALL));
            } else if (i % 10 == 3 && Math.abs(i - mid) > 2) {
               t.add(new BlockTask(bx, ty + 2, bz, bannerMat, StructureKind.BANNER));
            }
         }
      }

      sortBuildPlan(t);
      return t;
   }

   private static Material indDarkStair(BlueprintPlanner.Palette p) {
      Material s = matchingStairFor(p.darkSlab, p.plank);
      String base = p.darkSlab.name().replace("_SLAB", "");
      return s.name().startsWith(base) ? s : p.woodStair;
   }

   private static void indHipRoof(
      List<BlockTask> t, int x1, int x2, int z1, int z2, int baseY, Material stair, Material slab, StructureKind kind
   ) {
      int ax1 = x1 - 1;
      int ax2 = x2 + 1;
      int az1 = z1 - 1;
      int az2 = z2 + 1;
      int layers = (Math.min(ax2 - ax1 + 1, az2 - az1 + 1) - 1) / 2;

      for (int k = 0; k <= layers; k++) {
         int lx1 = ax1 + k;
         int lx2 = ax2 - k;
         int lz1 = az1 + k;
         int lz2 = az2 - k;
         int yy = baseY + k;

         for (int bx = lx1; bx <= lx2; bx++) {
            for (int bz = lz1; bz <= lz2; bz++) {
               boolean top = k == layers;
               boolean ex = bx == lx1 || bx == lx2;
               boolean ez = bz == lz1 || bz == lz2;
               if (top || ex && ez) {
                  t.add(new BlockTask(bx, yy, bz, slab, kind));
               } else if (ex) {
                  t.add(new BlockTask(bx, yy, bz, stair, "facing=" + (bx == lx1 ? "east" : "west") + ",half=bottom", kind));
               } else if (ez) {
                  t.add(new BlockTask(bx, yy, bz, stair, "facing=" + (bz == lz1 ? "south" : "north") + ",half=bottom", kind));
               } else {
                  t.add(new BlockTask(bx, yy, bz, slab, kind));
               }
            }
         }
      }
   }

   private static void indGableX(
      List<BlockTask> t,
      int cx,
      int cz,
      int baseY,
      int halfX,
      int halfZ,
      Material stair,
      Material slab,
      Material gableWall,
      Material trim,
      StructureKind kind
   ) {
      int spanZ = halfZ + 1;

      for (int dz = -spanZ; dz <= spanZ; dz++) {
         int layerY = baseY + (spanZ - Math.abs(dz));
         boolean ridge = dz == 0;

         for (int dx = -halfX - 1; dx <= halfX + 1; dx++) {
            boolean eaveEnd = Math.abs(dx) == halfX + 1;
            if (ridge) {
               t.add(new BlockTask(cx + dx, layerY - 1, cz, trim, kind));
               t.add(new BlockTask(cx + dx, layerY, cz, slab, kind));
            } else {
               String face = dz < 0 ? "south" : "north";
               t.add(new BlockTask(cx + dx, layerY, cz + dz, stair, "facing=" + face + ",half=bottom", kind));
               if (eaveEnd && Math.abs(dz) < spanZ) {
                  String inv = dz < 0 ? "north" : "south";
                  t.add(new BlockTask(cx + dx, layerY - 1, cz + dz, stair, "facing=" + inv + ",half=top", kind));
               }
            }
         }
      }

      for (int side : new int[]{-halfX, halfX}) {
         for (int dz = -halfZ; dz <= halfZ; dz++) {
            int topY = baseY + (spanZ - Math.abs(dz)) - 1;

            for (int gy = baseY; gy <= topY; gy++) {
               boolean atticWindow = dz == 0 && gy == baseY + 1 && topY >= baseY + 2;
               t.add(new BlockTask(cx + side, gy, cz + dz, atticWindow ? Material.GLASS : gableWall, kind));
            }
         }
      }
   }

   private static void indYardWall(List<BlockTask> t, BlueprintPlanner.Palette p, StructureKind kind, int bx, int by, int bz) {
      t.add(new BlockTask(bx, by, bz, p.stoneBrick, kind));
      t.add(new BlockTask(bx, by + 1, bz, p.slab, kind));
   }

   private static void buildIndSmithy(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      padFloor(world, t, x, y, z, 4, 3, p.polishedStone, p.stone, kind);

      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
               if (Math.abs(dx) != 4 && Math.abs(dz) != 3) {
                  continue;
               }

               boolean corner = Math.abs(dx) == 4 && Math.abs(dz) == 3;
               boolean front = dz == 3;
               boolean back = dz == -3;
               boolean door = front && dy <= 2 && (dx == -1 || dx == 0);
               boolean lintel = front && dy == 3 && (dx == -1 || dx == 0);
               boolean window = false;
               if (dy == 2) {
                  if (front && (dx == -3 || dx == 2)) {
                     window = true;
                  }
                  if (!front && !back && Math.abs(dx) == 4 && (dz == -1 || dz == 1)) {
                     window = true;
                  }
                  if (back && (dx == -1 || dx == 2)) {
                     window = true;
                  }
               }

               Material mat;
               if (corner) {
                  mat = p.log;
               } else if (door) {
                  mat = Material.AIR;
               } else if (lintel) {
                  mat = p.log;
               } else if (window) {
                  mat = Material.GLASS;
               } else if (dy == 1) {
                  mat = p.polishedStone;
               } else {
                  mat = p.stoneBrick;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      addDoor(t, x - 1, y + 1, z + 3, p.door, BlockFace.SOUTH, kind);
      addDoor(t, x, y + 1, z + 3, p.door, BlockFace.SOUTH, kind);
      buildGabledStairRoof(t, x, y + 4, z, 4, 3, indDarkStair(p), p.darkSlab, p.plank, p.log, kind);

      for (int yy = y + 1; yy <= y + 10; yy++) {
         setTask(t, x - 3, yy, z - 2, Material.BRICKS, kind);
      }
      t.add(new BlockTask(x - 3, y + 11, z - 2, Material.CAMPFIRE, kind));

      for (int side : new int[]{-3, 2}) {
         t.add(new BlockTask(x + side, y + 3, z + 4, p.log, kind));
         t.add(new BlockTask(x + side, y + 2, z + 4, Material.LANTERN, "hanging=true", kind));
      }

      t.add(new BlockTask(x + 1, y + 2, z + 4, p.wallSign, "facing=south", kind));
      t.add(new BlockTask(x, y + 10, z + 3, bannerMat, StructureKind.BANNER));
      furnishIndSmithy(t, x, y, z, p, kind);
   }

   private static void buildIndBlacksmithYard(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      padFloor(world, t, x, y, z, 5, 4, p.stone, p.stone, kind);

      for (int dx = -4; dx <= -2; dx++) {
         for (int dz = -3; dz <= -1; dz++) {
            setTask(t, x + dx, y, z + dz, p.polishedStone, kind);
         }
      }

      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -5; dx <= -1; dx++) {
            for (int dz = -4; dz <= 0; dz++) {
               boolean side = dx == -5 || dx == -1;
               boolean back = dz == -4;
               if (!side && !back) {
                  continue;
               }

               boolean corner = side && (dz == -4 || dz == 0);
               boolean window = dy == 2 && (back && dx == -2 || dx == -5 && dz == -2);
               Material mat;
               if (corner) {
                  mat = p.log;
               } else if (window) {
                  mat = Material.GLASS;
               } else if (dy == 1) {
                  mat = p.polishedStone;
               } else {
                  mat = p.stoneBrick;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      buildGabledStairRoof(t, x - 3, y + 4, z - 2, 2, 2, indDarkStair(p), p.darkSlab, p.plank, p.log, kind);

      for (int yy = y + 1; yy <= y + 9; yy++) {
         setTask(t, x - 4, yy, z - 3, Material.BRICKS, kind);
      }
      t.add(new BlockTask(x - 4, y + 10, z - 3, Material.CAMPFIRE, kind));

      for (int dz = -4; dz <= 4; dz++) {
         indYardWall(t, p, kind, x + 5, y + 1, z + dz);
      }
      for (int dx = 0; dx <= 4; dx++) {
         indYardWall(t, p, kind, x + dx, y + 1, z - 4);
      }
      for (int dz = 1; dz <= 4; dz++) {
         indYardWall(t, p, kind, x - 5, y + 1, z + dz);
      }
      for (int dx : new int[]{-4, -3, 3, 4}) {
         indYardWall(t, p, kind, x + dx, y + 1, z + 4);
      }

      for (int side : new int[]{-2, 2}) {
         t.add(new BlockTask(x + side, y + 1, z + 4, p.log, kind));
         t.add(new BlockTask(x + side, y + 2, z + 4, p.log, kind));
         t.add(new BlockTask(x + side, y + 3, z + 4, Material.LANTERN, kind));
      }

      t.add(new BlockTask(x - 1, y + 2, z + 1, p.wallSign, "facing=south", kind));
      t.add(new BlockTask(x - 3, y + 8, z - 2, bannerMat, StructureKind.BANNER));
      furnishIndBlacksmithYard(t, x, y, z, p, kind);
   }

   private static void buildIndWindmill(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      padFloor(world, t, x, y, z, 3, 3, p.stoneBrick, p.stone, kind);

      for (int dy = 1; dy <= 6; dy++) {
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
               if (Math.abs(dx) != 3 && Math.abs(dz) != 3 || Math.abs(dx) == 3 && Math.abs(dz) == 3) {
                  continue;
               }

               boolean door = dz == 3 && dx == 0 && dy <= 2;
               boolean window = dy == 4
                  && (dz == 3 && Math.abs(dx) == 1 || dz == -3 && dx == 0 || Math.abs(dx) == 3 && dz == 0);
               Material mat;
               if (door) {
                  mat = Material.AIR;
               } else if (window) {
                  mat = Material.GLASS;
               } else if (dy == 1 || dy == 6) {
                  mat = p.polishedStone;
               } else {
                  mat = p.stoneBrick;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      addDoor(t, x, y + 1, z + 3, p.door, BlockFace.SOUTH, kind);

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            if (Math.abs(dx) == 3 && Math.abs(dz) == 3) {
               continue;
            }
            setTask(t, x + dx, y + 7, z + dz, p.darkSlab, kind);
         }
      }

      for (int dy = 8; dy <= 10; dy++) {
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               if (Math.abs(dx) != 2 && Math.abs(dz) != 2 || Math.abs(dx) == 2 && Math.abs(dz) == 2) {
                  continue;
               }

               boolean post = Math.abs(dx) == 2 && Math.abs(dz) == 1 || Math.abs(dx) == 1 && Math.abs(dz) == 2;
               boolean window = dy == 9 && dz == 2 && dx == 0;
               Material mat = window ? Material.GLASS : (post ? p.log : p.plank);
               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            if (Math.abs(dx) == 2 && Math.abs(dz) == 2) {
               continue;
            }
            setTask(t, x + dx, y + 11, z + dz, p.darkSlab, kind);
         }
      }
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            setTask(t, x + dx, y + 12, z + dz, p.darkSlab, kind);
         }
      }
      setTask(t, x, y + 13, z, p.darkSlab, kind);
      setTask(t, x, y + 14, z, p.log, kind);
      t.add(new BlockTask(x, y + 15, z, bannerMat, StructureKind.BANNER));

      for (int yy = y + 1; yy <= y + 12; yy++) {
         setTask(t, x, yy, z, p.log, kind);
      }

      int hy = y + 10;
      int hz = z + 3;
      for (int yy = hy - 4; yy <= hy + 4; yy++) {
         setTask(t, x, yy, hz, p.fence, kind);
      }
      for (int dx = -4; dx <= 4; dx++) {
         setTask(t, x + dx, hy, hz, p.fence, kind);
      }
      setTask(t, x, hy, hz, p.log, kind);
      for (int wy = hy + 1; wy <= hy + 3; wy++) {
         t.add(new BlockTask(x - 1, wy, hz, Material.WHITE_WOOL, kind));
      }
      for (int dx = 1; dx <= 3; dx++) {
         t.add(new BlockTask(x + dx, hy + 1, hz, Material.WHITE_WOOL, kind));
      }
      for (int wy = hy - 3; wy <= hy - 1; wy++) {
         t.add(new BlockTask(x + 1, wy, hz, Material.WHITE_WOOL, kind));
      }
      for (int dx = -3; dx <= -1; dx++) {
         t.add(new BlockTask(x + dx, hy - 1, hz, Material.WHITE_WOOL, kind));
      }
      furnishIndWindmill(t, x, y, z, p, kind);
   }

   private static void buildIndBakery(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, Material woolPrimary, StructureKind kind
   ) {
      padFloor(world, t, x, y, z, 3, 2, p.polishedStone, p.stone, kind);

      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               if (Math.abs(dx) != 3 && Math.abs(dz) != 2) {
                  continue;
               }

               boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 2;
               boolean front = dz == 2;
               boolean door = front && dy <= 2 && (dx == -1 || dx == 0);
               boolean lintel = front && dy == 3 && (dx == -1 || dx == 0);
               boolean window = false;
               if (!corner && !door && !lintel) {
                  if (front && dy == 2 && (dx == 1 || dx == 2)) {
                     window = true;
                  }
                  if (Math.abs(dx) == 3 && dy == 2 && dz == 0) {
                     window = true;
                  }
                  if (dz == -2 && dy == 2 && dx == 1) {
                     window = true;
                  }
               }

               Material mat;
               if (corner) {
                  mat = p.log;
               } else if (door) {
                  mat = Material.AIR;
               } else if (lintel) {
                  mat = p.log;
               } else if (window) {
                  mat = Material.GLASS;
               } else if (dy == 1) {
                  mat = p.stoneBrick;
               } else {
                  mat = p.plank;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      addDoor(t, x - 1, y + 1, z + 2, p.door, BlockFace.SOUTH, kind);
      addDoor(t, x, y + 1, z + 2, p.door, BlockFace.SOUTH, kind);
      indHipRoof(t, x - 3, x + 3, z - 2, z + 2, y + 4, indDarkStair(p), p.darkSlab, kind);

      for (int yy = y + 1; yy <= y + 8; yy++) {
         setTask(t, x - 2, yy, z - 1, Material.BRICKS, kind);
      }
      t.add(new BlockTask(x - 2, y + 9, z - 1, Material.CAMPFIRE, kind));

      for (int dx = -3; dx <= 3; dx++) {
         if (dx == 1) {
            continue;
         }
         Material wool = Math.floorMod(dx, 2) == 0 ? woolPrimary : Material.WHITE_WOOL;
         setTask(t, x + dx, y + 3, z + 3, wool, kind);
      }
      for (int side : new int[]{-2, 2}) {
         setTask(t, x + side, y + 3, z + 3, p.log, kind);
         t.add(new BlockTask(x + side, y + 2, z + 3, Material.LANTERN, "hanging=true", kind));
      }
      t.add(new BlockTask(x + 1, y + 3, z + 3, p.wallSign, "facing=south", kind));
      t.add(new BlockTask(x, y + 8, z, bannerMat, StructureKind.BANNER));
      furnishIndBakery(t, x, y, z, p, kind);
   }

   private static void buildIndMasonYard(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      padFloor(world, t, x, y, z, 5, 4, p.stone, p.stone, kind);

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -3; dz <= -1; dz++) {
            setTask(t, x + dx, y, z + dz, p.polishedStone, kind);
         }
      }

      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -4; dz <= 0; dz++) {
               boolean side = Math.abs(dx) == 3;
               boolean back = dz == -4;
               if (!side && !back) {
                  continue;
               }

               boolean corner = side && (dz == -4 || dz == 0);
               boolean window = dy == 2 && (back && dx == 0 || side && dz == -2);
               Material mat;
               if (corner) {
                  mat = p.log;
               } else if (window) {
                  mat = Material.GLASS;
               } else if (dy == 1) {
                  mat = p.polishedStone;
               } else {
                  mat = p.stoneBrick;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      indGableX(t, x, z - 2, y + 4, 3, 2, indDarkStair(p), p.darkSlab, p.plank, p.log, kind);

      for (int dx = -3; dx <= 3; dx++) {
         setTask(t, x + dx, y + 4, z, p.log, kind);
      }

      for (int dz = -4; dz <= 4; dz++) {
         indYardWall(t, p, kind, x + 5, y + 1, z + dz);
         indYardWall(t, p, kind, x - 5, y + 1, z + dz);
      }
      for (int dx = 4; dx <= 5; dx++) {
         indYardWall(t, p, kind, x + dx, y + 1, z - 4);
         indYardWall(t, p, kind, x - dx, y + 1, z - 4);
      }
      for (int dx = 2; dx <= 4; dx++) {
         indYardWall(t, p, kind, x + dx, y + 1, z + 4);
         indYardWall(t, p, kind, x - dx, y + 1, z + 4);
      }

      for (int side : new int[]{-2, 2}) {
         setTask(t, x + side, y + 1, z + 4, p.log, kind);
         setTask(t, x + side, y + 2, z + 4, p.log, kind);
         setTask(t, x + side, y + 3, z + 4, p.slab, kind);
         t.add(new BlockTask(x + side, y + 4, z + 4, Material.LANTERN, kind));
      }

      for (int yy = y + 1; yy <= y + 7; yy++) {
         setTask(t, x + 4, yy, z + 3, p.log, kind);
      }
      setTask(t, x + 3, y + 7, z + 3, p.log, kind);
      setTask(t, x + 2, y + 7, z + 3, p.log, kind);
      setTask(t, x + 2, y + 6, z + 3, Material.IRON_CHAIN, kind);
      setTask(t, x + 2, y + 5, z + 3, Material.IRON_CHAIN, kind);
      t.add(new BlockTask(x + 2, y + 4, z + 3, p.polishedStone, kind));
      t.add(new BlockTask(x + 4, y + 8, z + 3, bannerMat, StructureKind.BANNER));

      t.add(new BlockTask(x, y + 8, z - 2, bannerMat, StructureKind.BANNER));
      t.add(new BlockTask(x - 1, y + 4, z + 1, p.wallSign, "facing=south", kind));
      furnishIndMasonYard(t, x, y, z, p, kind);
   }

   private static void buildIndLumberyard(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      padFloor(world, t, x, y, z, 5, 3, p.stone, p.stone, kind);

      for (int dx = -4; dx <= 0; dx++) {
         for (int dz = -2; dz <= 0; dz++) {
            setTask(t, x + dx, y, z + dz, p.plank, kind);
         }
      }

      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -5; dx <= 1; dx++) {
            for (int dz = -3; dz <= 1; dz++) {
               if (dx != -5 && dx != 1 && dz != -3 && dz != 1) {
                  continue;
               }

               boolean corner = (dx == -5 || dx == 1) && (dz == -3 || dz == 1);
               boolean front = dz == 1;
               boolean door = front && dy <= 2 && (dx == -3 || dx == -2);
               boolean lintel = front && dy == 3 && (dx == -3 || dx == -2);
               boolean window = dy == 2
                  && (front && dx == 0 || dz == -1 && (dx == -5 || dx == 1) || dz == -3 && dx == -2);
               Material mat;
               if (corner) {
                  mat = p.log;
               } else if (door) {
                  mat = Material.AIR;
               } else if (lintel) {
                  mat = p.log;
               } else if (window) {
                  mat = Material.GLASS;
               } else if (dy == 1) {
                  mat = p.stone;
               } else if (dy == 3) {
                  mat = p.log;
               } else {
                  mat = p.plank;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      addDoor(t, x - 3, y + 1, z + 1, p.door, BlockFace.SOUTH, kind);
      addDoor(t, x - 2, y + 1, z + 1, p.door, BlockFace.SOUTH, kind);
      buildGabledStairRoof(t, x - 2, y + 4, z - 1, 3, 2, indDarkStair(p), p.darkSlab, p.plank, p.log, kind);

      for (int dz = -3; dz <= 1; dz++) {
         setTask(t, x - 2, y + 4, z + dz, p.log, kind);
      }

      for (int yy = y + 1; yy <= y + 4; yy++) {
         for (int dx = 2; dx <= 3; dx++) {
            for (int dz = -2; dz <= -1; dz++) {
               Material m = Math.floorMod(dx + dz + yy, 2) == 0 ? p.log : p.strippedLog;
               t.add(new BlockTask(x + dx, yy, z + dz, m, kind));
            }
         }
      }
      t.add(new BlockTask(x + 2, y + 5, z - 2, Material.LANTERN, kind));
      t.add(new BlockTask(x + 4, y + 1, z + 2, p.strippedLog, kind));
      for (int dx = 2; dx <= 3; dx++) {
         setTask(t, x + dx, y + 1, z + 2, p.slab, kind);
      }
      t.add(new BlockTask(x + 3, y + 2, z + 2, Material.LANTERN, kind));

      t.add(new BlockTask(x - 2, y + 4, z + 2, p.wallSign, "facing=south", kind));
      t.add(new BlockTask(x - 2, y + 9, z + 1, bannerMat, StructureKind.BANNER));
      furnishIndLumberyard(t, x, y, z, p, kind);
   }

   private static void buildIndMineShaft(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      padFloor(world, t, x, y, z, 3, 3, p.polishedStone, p.stone, kind);

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            if (dx != 0 || dz != 0) {
               setTask(t, x + dx, y, z + dz, p.plank, kind);
            }
         }
      }

      setTask(t, x, y, z, Material.AIR, kind);
      setTask(t, x, y - 1, z, Material.AIR, kind);

      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         t.add(new BlockTask(x + d[0], y + 1, z + d[1], Material.IRON_BARS, kind));
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            if (Math.abs(dx) != 3 && Math.abs(dz) != 3) {
               continue;
            }

            boolean entrance = dz == 3 && Math.abs(dx) <= 1;
            if (!entrance) {
               boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
               boolean mid = dx == 0 && Math.abs(dz) == 3 || dz == 0 && Math.abs(dx) == 3;
               boolean frontPost = dz == 3 && Math.abs(dx) == 2;
               if (corner || mid || frontPost) {
                  for (int yy = y + 1; yy <= y + 6; yy++) {
                     t.add(new BlockTask(x + dx, yy, z + dz, p.log, kind));
                  }
               } else {
                  t.add(new BlockTask(x + dx, y + 1, z + dz, p.polishedStone, kind));
                  t.add(new BlockTask(x + dx, y + 2, z + dz, p.polishedStone, kind));
                  t.add(new BlockTask(x + dx, y + 3, z + dz, p.fence, kind));
               }
            }

            t.add(new BlockTask(x + dx, y + 7, z + dz, p.log, kind));
         }
      }

      indHipRoof(t, x - 3, x + 3, z - 3, z + 3, y + 8, indDarkStair(p), p.darkSlab, kind);
      t.add(new BlockTask(x, y + 13, z, bannerMat, StructureKind.BANNER));
      furnishIndMineShaft(t, x, y, z, p, kind);
   }

   private static void buildIndGranaryMill(
      World world, List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, Material bannerMat, StructureKind kind
   ) {
      padFloor(world, t, x, y, z, 5, 4, p.polishedStone, p.stone, kind);

      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
               if (Math.abs(dx) != 5 && Math.abs(dz) != 4) {
                  continue;
               }

               boolean corner = Math.abs(dx) == 5 && Math.abs(dz) == 4;
               boolean front = dz == 4;
               boolean door = front && dy <= 2 && (dx == -1 || dx == 0);
               boolean lintel = front && dy == 3 && (dx == -1 || dx == 0);
               boolean window = dy == 2
                  && (front && Math.abs(dx) == 3
                     || Math.abs(dx) == 5 && (dz == -2 || dz == 2)
                     || dz == -4 && (dx == -3 || dx == 0 || dx == 3));
               Material mat;
               if (corner) {
                  mat = p.log;
               } else if (door) {
                  mat = Material.AIR;
               } else if (lintel) {
                  mat = p.log;
               } else if (window) {
                  mat = Material.GLASS;
               } else if (dy == 1) {
                  mat = p.polishedStone;
               } else if (dy == 3) {
                  mat = p.log;
               } else {
                  mat = p.stoneBrick;
               }

               t.add(new BlockTask(x + dx, y + dy, z + dz, mat, kind));
            }
         }
      }

      addDoor(t, x - 1, y + 1, z + 4, p.door, BlockFace.SOUTH, kind);
      addDoor(t, x, y + 1, z + 4, p.door, BlockFace.SOUTH, kind);
      indGableX(t, x, z, y + 4, 5, 4, indDarkStair(p), p.darkSlab, p.plank, p.log, kind);

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            setTask(t, x + dx, y + 10, z + dz, p.polishedStone, kind);
         }
      }
      for (int dy = 11; dy <= 12; dy++) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               if (Math.abs(dx) == 1 || Math.abs(dz) == 1) {
                  boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
                  t.add(new BlockTask(x + dx, y + dy, z + dz, corner ? p.stoneBrick : Material.GLASS, kind));
               }
            }
         }
      }
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            setTask(t, x + dx, y + 13, z + dz, p.darkSlab, kind);
         }
      }
      setTask(t, x, y + 14, z, p.polishedStone, kind);
      t.add(new BlockTask(x, y + 15, z, bannerMat, StructureKind.BANNER));

      for (int side : new int[]{-3, 2}) {
         setTask(t, x + side, y + 3, z + 5, p.log, kind);
         t.add(new BlockTask(x + side, y + 2, z + 5, Material.LANTERN, "hanging=true", kind));
      }
      t.add(new BlockTask(x, y + 3, z + 5, p.wallSign, "facing=south", kind));
      furnishIndGranaryMill(t, x, y, z, p, kind);
   }

   private static void furnishIndSmithy(List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, StructureKind kind) {
      t.add(new BlockTask(x - 2, y + 1, z - 2, Material.BLAST_FURNACE, "facing=south", kind));
      t.add(new BlockTask(x - 1, y + 1, z - 2, Material.FURNACE, "facing=south", kind));
      t.add(new BlockTask(x - 2, y + 2, z - 2, Material.BRICKS, kind));
      t.add(new BlockTask(x - 3, y + 1, z - 1, Material.WATER_CAULDRON, "level=3", kind));
      t.add(new BlockTask(x - 3, y + 1, z, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 1, y + 1, z - 2, Material.SMITHING_TABLE, kind));
      t.add(new BlockTask(x + 2, y + 1, z - 2, Material.CHEST, null, kind, ContainerRole.ARMORY));
      t.add(new BlockTask(x + 1, y + 1, z - 1, Material.ANVIL, "facing=south", kind));
      t.add(new BlockTask(x + 3, y + 1, z - 1, Material.GRINDSTONE, "facing=west", kind));
      t.add(new BlockTask(x + 3, y + 1, z, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 3, y + 2, z, Material.LANTERN, kind));
      t.add(new BlockTask(x, y + 7, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x, y + 6, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x, y + 5, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x, y + 4, z, Material.LANTERN, "hanging=true", kind));
   }

   private static void furnishIndBlacksmithYard(List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, StructureKind kind) {
      t.add(new BlockTask(x - 3, y + 1, z - 3, Material.BLAST_FURNACE, "facing=south", kind));
      t.add(new BlockTask(x - 2, y + 1, z - 3, Material.FURNACE, "facing=south", kind));
      t.add(new BlockTask(x - 3, y + 2, z - 3, Material.BRICKS, kind));
      t.add(new BlockTask(x - 4, y + 1, z - 2, Material.WATER_CAULDRON, "level=3", kind));
      t.add(new BlockTask(x - 4, y + 1, z - 1, Material.SMITHING_TABLE, kind));
      t.add(new BlockTask(x - 2, y + 1, z - 2, Material.CHEST, null, kind, ContainerRole.ARMORY));
      t.add(new BlockTask(x - 2, y + 1, z - 1, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 3, y + 6, z - 2, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x - 3, y + 5, z - 2, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x - 4, y + 1, z + 1, Material.ANVIL, "facing=south", kind));
      t.add(new BlockTask(x + 1, y + 1, z + 1, Material.GRINDSTONE, "facing=west", kind));
      t.add(new BlockTask(x + 1, y + 1, z - 1, Material.WATER_CAULDRON, "level=3", kind));
      t.add(new BlockTask(x + 3, y + 1, z - 2, Material.IRON_BLOCK, kind));
      t.add(new BlockTask(x + 3, y + 1, z - 1, Material.IRON_BLOCK, kind));
      t.add(new BlockTask(x + 3, y + 2, z - 2, Material.IRON_BLOCK, kind));
      t.add(new BlockTask(x + 4, y + 1, z - 2, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 2, y + 1, z - 3, Material.COAL_BLOCK, kind));
      t.add(new BlockTask(x + 3, y + 1, z - 3, Material.COAL_BLOCK, kind));
      t.add(new BlockTask(x + 3, y + 2, z - 3, Material.COAL_BLOCK, kind));
   }

   private static void furnishIndWindmill(List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, StructureKind kind) {
      t.add(new BlockTask(x - 2, y + 1, z - 2, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x - 1, y + 1, z - 2, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x + 1, y + 1, z - 2, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x + 2, y + 1, z - 2, Material.CHEST, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x - 2, y + 1, z - 1, Material.GRINDSTONE, "facing=east", kind));
      t.add(new BlockTask(x + 2, y + 1, z, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 2, y + 1, z + 1, Material.CRAFTING_TABLE, kind));
      t.add(new BlockTask(x + 2, y + 1, z + 1, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x + 1, y + 6, z + 1, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x + 1, y + 5, z + 1, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x - 1, y + 6, z - 1, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x - 1, y + 5, z - 1, Material.LANTERN, "hanging=true", kind));
   }

   private static void furnishIndBakery(List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, StructureKind kind) {
      t.add(new BlockTask(x - 1, y + 1, z - 1, Material.SMOKER, "facing=south", kind));
      t.add(new BlockTask(x, y + 1, z - 1, Material.FURNACE, "facing=south", kind));
      t.add(new BlockTask(x - 1, y + 2, z - 1, Material.BRICKS, kind));
      t.add(new BlockTask(x, y + 2, z - 1, Material.BRICKS, kind));
      t.add(new BlockTask(x + 1, y + 1, z - 1, Material.CRAFTING_TABLE, kind));
      t.add(new BlockTask(x + 2, y + 1, z - 1, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x - 2, y + 1, z, p.fence, kind));
      t.add(new BlockTask(x - 2, y + 2, z, p.slab, kind));
      t.add(new BlockTask(x - 2, y + 1, z + 1, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x + 2, y + 1, z, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 2, y + 2, z, p.slab, kind));
      t.add(new BlockTask(x + 2, y + 3, z, Material.LANTERN, kind));
      t.add(new BlockTask(x + 2, y + 1, z + 1, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 2, y + 2, z + 1, p.slab, kind));
      t.add(new BlockTask(x, y + 3, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x, y + 2, z, Material.LANTERN, "hanging=true", kind));
   }

   private static void furnishIndMasonYard(List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, StructureKind kind) {
      t.add(new BlockTask(x, y + 1, z - 3, Material.STONECUTTER, "facing=south", kind));
      t.add(new BlockTask(x - 2, y + 1, z - 3, Material.CRAFTING_TABLE, kind));
      t.add(new BlockTask(x + 2, y + 1, z - 3, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 2, y + 1, z - 2, p.stoneBrick, kind));
      t.add(new BlockTask(x + 2, y + 1, z - 2, p.stoneBrick, kind));
      t.add(new BlockTask(x - 2, y + 1, z - 1, p.stoneBrick, kind));
      t.add(new BlockTask(x - 2, y + 2, z - 1, p.polishedStone, kind));
      t.add(new BlockTask(x + 2, y + 1, z - 1, p.fence, kind));
      t.add(new BlockTask(x + 2, y + 2, z - 1, p.slab, kind));
      t.add(new BlockTask(x - 1, y + 5, z - 2, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x - 1, y + 4, z - 2, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x + 1, y + 5, z - 2, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x + 1, y + 4, z - 2, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x + 3, y + 1, z + 1, p.stoneBrick, kind));
      t.add(new BlockTask(x + 3, y + 2, z + 1, p.stoneBrick, kind));
      t.add(new BlockTask(x + 4, y + 1, z + 1, p.stoneBrick, kind));
      t.add(new BlockTask(x + 4, y + 2, z + 1, p.polishedStone, kind));
      t.add(new BlockTask(x + 3, y + 1, z + 2, p.slab, kind));
      t.add(new BlockTask(x + 4, y + 1, z + 2, p.slab, kind));
      t.add(new BlockTask(x - 3, y + 1, z + 2, Material.WATER_CAULDRON, "level=3", kind));
      t.add(new BlockTask(x - 3, y + 1, z + 1, p.polishedStone, kind));
      t.add(new BlockTask(x - 3, y + 2, z + 1, Material.LANTERN, kind));
   }

   private static void furnishIndLumberyard(List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, StructureKind kind) {
      t.add(new BlockTask(x - 4, y + 1, z - 2, p.log, kind));
      t.add(new BlockTask(x - 4, y + 2, z - 2, p.log, kind));
      t.add(new BlockTask(x - 4, y + 1, z - 1, p.strippedLog, kind));
      t.add(new BlockTask(x - 4, y + 1, z, p.fence, kind));
      t.add(new BlockTask(x - 4, y + 2, z, p.slab, kind));
      t.add(new BlockTask(x - 2, y + 1, z - 2, Material.CRAFTING_TABLE, kind));
      t.add(new BlockTask(x - 1, y + 1, z - 2, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x, y + 1, z - 2, p.slab, kind));
      t.add(new BlockTask(x, y + 2, z - 2, p.slab, kind));
      t.add(new BlockTask(x, y + 1, z - 1, p.strippedLog, kind));
      t.add(new BlockTask(x - 1, y + 1, z, p.strippedLog, kind));
      t.add(new BlockTask(x - 2, y + 3, z - 1, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x - 2, y + 2, z - 1, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x + 2, y + 1, z, p.plank, kind));
      t.add(new BlockTask(x + 3, y + 1, z, p.plank, kind));
      t.add(new BlockTask(x + 2, y + 2, z, p.slab, kind));
      t.add(new BlockTask(x + 4, y + 1, z + 1, p.strippedLog, kind));
   }

   private static void furnishIndMineShaft(List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, StructureKind kind) {
      t.add(new BlockTask(x, y + 7, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x, y + 6, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x, y + 5, z, Material.GRINDSTONE, "facing=south", kind));
      t.add(new BlockTask(x, y + 4, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x, y + 3, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x, y + 2, z, Material.IRON_ORE, kind));
      t.add(new BlockTask(x + 2, y + 1, z - 2, Material.CRAFTING_TABLE, kind));
      t.add(new BlockTask(x - 2, y + 1, z - 2, Material.COAL_ORE, kind));
      t.add(new BlockTask(x - 2, y + 2, z - 2, Material.IRON_ORE, kind));
      t.add(new BlockTask(x + 2, y + 1, z + 2, Material.BARREL, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x + 2, y + 2, z + 2, Material.LANTERN, kind));
      t.add(new BlockTask(x - 2, y + 1, z + 2, Material.CHEST, null, kind, ContainerRole.WAREHOUSE));
      t.add(new BlockTask(x - 1, y + 7, z + 1, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x - 1, y + 6, z + 1, Material.LANTERN, "hanging=true", kind));
   }

   private static void furnishIndGranaryMill(List<BlockTask> t, int x, int y, int z, BlueprintPlanner.Palette p, StructureKind kind) {
      t.add(new BlockTask(x - 4, y + 1, z - 3, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x - 3, y + 1, z - 3, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x - 2, y + 1, z - 3, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x - 1, y + 1, z - 3, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x, y + 1, z - 3, Material.COMPOSTER, kind));
      t.add(new BlockTask(x + 1, y + 1, z - 3, Material.CHEST, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x + 2, y + 1, z - 3, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x + 3, y + 1, z - 3, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x + 4, y + 1, z - 3, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x - 1, y + 1, z - 1, Material.GRINDSTONE, "facing=east", kind));
      t.add(new BlockTask(x + 1, y + 1, z - 1, Material.CRAFTING_TABLE, kind));
      t.add(new BlockTask(x - 4, y + 1, z - 1, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x - 4, y + 1, z, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x - 4, y + 1, z + 1, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x - 4, y + 1, z + 2, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x - 4, y + 2, z + 2, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x + 4, y + 1, z - 1, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x + 4, y + 1, z + 1, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x + 4, y + 1, z + 2, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x + 4, y + 2, z + 2, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x - 3, y + 1, z + 2, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x + 2, y + 1, z + 2, Material.BARREL, null, kind, ContainerRole.GRANARY));
      t.add(new BlockTask(x + 3, y + 1, z + 2, Material.HAY_BLOCK, kind));
      t.add(new BlockTask(x - 2, y + 7, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x - 2, y + 6, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x - 2, y + 5, z, Material.LANTERN, "hanging=true", kind));
      t.add(new BlockTask(x + 2, y + 7, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x + 2, y + 6, z, Material.IRON_CHAIN, kind));
      t.add(new BlockTask(x + 2, y + 5, z, Material.LANTERN, "hanging=true", kind));
   }

   private record BlueprintSpec(StructureKind kind, Map<String, Integer> cost, int halfX, int halfZ, String label) {
   }

   private record Palette(
      Material stone,
      Material stoneBrick,
      Material polishedStone,
      Material wall,
      Material log,
      Material strippedLog,
      Material plank,
      Material fence,
      Material gate,
      Material slab,
      Material darkSlab,
      Material lantern,
      Material roadCore,
      Material roadEdge,
      Material wallSign,
      Material standingSign,
      Material stoneStair,
      Material door,
      Material woodStair
   ) {
   }
}
