package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoadStandard;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;

public final class RoadModernizationService {
   private static final String STATE_NAMESPACE = "road_dirt_tiles";
   private static final int MAX_TILES_PER_POLITY = 20000;
   private final JavaPlugin plugin;
   private final PolityRegistry registry;
   private final ConstructionService construction;
   private final VanillaVillageScanner vanilla;
   private PolityStore store;
   private final Map<Long, Set<RoadModernizationService.Tile>> ledger = new ConcurrentHashMap<>();
   private final Map<String, RoadModernizationService.Tile> byStateKey = new ConcurrentHashMap<>();

   public RoadModernizationService(JavaPlugin plugin, PolityRegistry registry, ConstructionService construction, VanillaVillageScanner vanilla) {
      this.plugin = plugin;
      this.registry = registry;
      this.construction = construction;
      this.vanilla = vanilla;
   }

   public void wire(PolityStore store) {
      this.store = store;
      if (store == null) {
         return;
      }

      try {
         for (Map.Entry<String, String> entry : store.loadRuntimeState(STATE_NAMESPACE).entrySet()) {
            RoadModernizationService.Tile tile = parseStateKey(entry.getKey());
            if (tile != null) {
               this.addLocal(tile.polityId, tile.worldId, tile.x, tile.y, tile.z);
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not load dirt road tiles: " + exception.getMessage());
      }
   }

   public void register(long polityId, UUID worldId, int x, int y, int z) {
      if (worldId == null) {
         return;
      }

      Set<RoadModernizationService.Tile> tiles = this.ledger.computeIfAbsent(polityId, id -> ConcurrentHashMap.newKeySet());
      if (tiles.size() >= MAX_TILES_PER_POLITY) {
         return;
      }

      String key = stateKey(polityId, worldId, x, y, z);
      if (this.byStateKey.putIfAbsent(key, new RoadModernizationService.Tile(polityId, worldId, x, y, z)) == null) {
         tiles.add(new RoadModernizationService.Tile(polityId, worldId, x, y, z));
         if (this.store != null) {
            this.store.saveRuntimeState(STATE_NAMESPACE, Map.of(key, String.valueOf(y)));
         }
      }
   }

   public void register(long[] polityIds, UUID worldId, int x, int y, int z) {
      if (polityIds != null) {
         for (long polityId : polityIds) {
            this.register(polityId, worldId, x, y, z);
         }
      }
   }

   public int pendingCount(long polityId) {
      Set<RoadModernizationService.Tile> tiles = this.ledger.get(polityId);
      return tiles == null ? 0 : tiles.size();
   }

   public int tick() {
      int total = 0;

      for (Polity polity : this.registry.all()) {
         if (!RoadStandard.tierAllowsModernization(polity.tier())) {
            continue;
         }

         Set<RoadModernizationService.Tile> tiles = this.ledger.get(polity.id());
         if (tiles == null || tiles.isEmpty()) {
            continue;
         }

         List<BuildFootprint> footprints = this.construction != null ? this.construction.footprintsOf(polity.id()) : List.of();
         Map<RoadModernizationService.Tile, Boolean> eligible = new HashMap<>();
         List<String> clearKeys = new ArrayList<>();

         for (RoadModernizationService.Tile tile : new ArrayList<>(tiles)) {
            World world = this.plugin.getServer().getWorld(tile.worldId);
            if (world == null) {
               clearKeys.add(stateKey(tile.polityId, tile.worldId, tile.x, tile.y, tile.z));
               continue;
            }

            if (!world.isChunkLoaded(tile.x >> 4, tile.z >> 4)) {
               continue;
            }

            Material type = world.getBlockAt(tile.x, tile.y, tile.z).getType();
            if (RoadStandard.isModernRoad(type) || !RoadStandard.isDirtRoad(type)) {
               clearKeys.add(stateKey(tile.polityId, tile.worldId, tile.x, tile.y, tile.z));
               continue;
            }

            eligible.put(tile, this.isCleanRoadTile(world, tile, footprints, polity));
         }

         long treasury = polity.treasury();
         int upgradedTotal = 0;
         Set<RoadModernizationService.Tile> visited = new HashSet<>();

         for (RoadModernizationService.Tile seed : new ArrayList<>(eligible.keySet())) {
            if (visited.contains(seed)) {
               continue;
            }

            List<RoadModernizationService.Tile> component = this.componentOf(seed, eligible.keySet(), visited);
            int cleanTiles = 0;
            for (RoadModernizationService.Tile member : component) {
               if (Boolean.TRUE.equals(eligible.get(member))) {
                  cleanTiles++;
               }
            }

            if (!RoadStandard.canModernizeComponent(polity.tier(), treasury, component.size(), cleanTiles)) {
               continue;
            }

            if (this.upgradeComponent(component)) {
               treasury -= RoadStandard.modernizationCost(component.size());
               upgradedTotal += component.size();
            }
         }

         if (upgradedTotal > 0) {
            long spent = polity.treasury() - treasury;
            Polity latest = this.registry.byId(polity.id()).orElse(polity);
            Polity updated = latest.withTreasury(Math.max(0L, latest.treasury() - spent));
            this.registry.replace(updated);
            if (this.store != null) {
               try {
                  this.store.saveTreasury(updated.id(), updated.treasury());
                  this.store.logEvent(updated.id(), "ROAD_MODERNIZED", upgradedTotal + " tiles for " + spent + " coins");
               } catch (SQLException exception) {
                  this.plugin.getLogger().warning("Could not save treasury for road modernization: " + exception.getMessage());
               }
            }

            total += upgradedTotal;
         }

         if (!clearKeys.isEmpty()) {
            for (String key : clearKeys) {
               this.removeByKey(polity.id(), key);
            }

            if (this.store != null) {
               this.store.deleteRuntimeState(STATE_NAMESPACE, clearKeys);
            }
         }
      }

      return total;
   }

   private List<RoadModernizationService.Tile> componentOf(
      RoadModernizationService.Tile seed, Set<RoadModernizationService.Tile> live, Set<RoadModernizationService.Tile> visited
   ) {
      Map<String, RoadModernizationService.Tile> index = new HashMap<>();
      for (RoadModernizationService.Tile tile : live) {
         index.put(tile.worldId + "|" + tile.x + "|" + tile.y + "|" + tile.z, tile);
      }

      List<RoadModernizationService.Tile> component = new ArrayList<>();
      ArrayDeque<RoadModernizationService.Tile> queue = new ArrayDeque<>();
      queue.add(seed);
      visited.add(seed);

      while (!queue.isEmpty()) {
         RoadModernizationService.Tile cur = queue.poll();
         component.add(cur);
         for (int[] dir : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            for (int dy = -1; dy <= 1; dy++) {
               RoadModernizationService.Tile next = index.get(cur.worldId + "|" + (cur.x + dir[0]) + "|" + (cur.y + dy) + "|" + (cur.z + dir[1]));
               if (next != null && visited.add(next)) {
                  queue.add(next);
               }
            }
         }
      }

      return component;
   }

   private boolean upgradeComponent(List<RoadModernizationService.Tile> component) {
      List<RoadModernizationService.Tile> upgraded = new ArrayList<>();

      for (RoadModernizationService.Tile tile : component) {
         World world = this.plugin.getServer().getWorld(tile.worldId);
         if (world == null) {
            return false;
         }

         Block surface = world.getBlockAt(tile.x, tile.y, tile.z);
         if (!RoadStandard.isDirtRoad(surface.getType())) {
            return false;
         }

         upgraded.add(tile);
      }

      for (RoadModernizationService.Tile tile : upgraded) {
         World world = this.plugin.getServer().getWorld(tile.worldId);
         if (world != null) {
            world.getBlockAt(tile.x, tile.y, tile.z).setType(RoadStandard.stoneSurface(), false);
         }

         this.removeLocal(tile);
      }

      return true;
   }

   private boolean isCleanRoadTile(World world, RoadModernizationService.Tile tile, List<BuildFootprint> footprints, Polity polity) {
      Block surface = world.getBlockAt(tile.x, tile.y, tile.z);
      Block above = world.getBlockAt(tile.x, tile.y + 1, tile.z);
      boolean insideStructure = this.construction != null && this.construction.isStructureBlock(surface.getLocation());
      boolean insideFootprint = this.insideBuildingFootprint(footprints, tile.x, tile.z)
         || this.vanilla != null && this.vanilla.overlapsHomeOrDoorway(world.getUID(), tile.x, tile.z, tile.x, tile.z, 0);
      boolean columnClean = RoadStandard.isCleanColumn(surface.getType(), above.getType(), above.isPassable(), above.isLiquid(), insideStructure);
      int roadNeighbours = 0;
      boolean stepOk = true;

      for (int[] dir : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         int nx = tile.x + dir[0];
         int nz = tile.z + dir[1];
         if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
            continue;
         }

         for (int dy = -1; dy <= 1; dy++) {
            Block neighbor = world.getBlockAt(nx, tile.y + dy, nz);
            if (!RoadStandard.isRoadSurface(neighbor.getType())) {
               continue;
            }

            roadNeighbours++;
            if (RoadStandard.stepIsSteep(tile.y, tile.y + dy)) {
               stepOk = false;
            }
         }
      }

      boolean continuous = RoadStandard.isContinuous(roadNeighbours);
      return RoadStandard.canModernizeTile(polity.tier(), polity.treasury(), 1, columnClean && !insideFootprint, continuous, stepOk);
   }

   private boolean insideBuildingFootprint(List<BuildFootprint> footprints, int x, int z) {
      for (BuildFootprint fp : footprints) {
         if (RoadStandard.isBuildingFootprint(fp.blueprint()) && fp.containsXZ(x, z, 0)) {
            return true;
         }
      }

      return false;
   }

   private void addLocal(long polityId, UUID worldId, int x, int y, int z) {
      Set<RoadModernizationService.Tile> tiles = this.ledger.computeIfAbsent(polityId, id -> ConcurrentHashMap.newKeySet());
      RoadModernizationService.Tile tile = new RoadModernizationService.Tile(polityId, worldId, x, y, z);
      tiles.add(tile);
      this.byStateKey.putIfAbsent(stateKey(polityId, worldId, x, y, z), tile);
   }

   private void removeLocal(RoadModernizationService.Tile tile) {
      String key = stateKey(tile.polityId, tile.worldId, tile.x, tile.y, tile.z);
      this.removeByKey(tile.polityId, key);
      if (this.store != null) {
         this.store.deleteRuntimeState(STATE_NAMESPACE, List.of(key));
      }
   }

   private void removeByKey(long polityId, String key) {
      RoadModernizationService.Tile tile = this.byStateKey.remove(key);
      if (tile != null) {
         Set<RoadModernizationService.Tile> tiles = this.ledger.get(polityId);
         if (tiles != null) {
            tiles.remove(tile);
         }
      }
   }

   private static String stateKey(long polityId, UUID worldId, int x, int y, int z) {
      return polityId + "|" + worldId + "|" + x + "|" + y + "|" + z;
   }

   private static RoadModernizationService.Tile parseStateKey(String key) {
      if (key == null) {
         return null;
      }

      String[] parts = key.split("\\|");
      if (parts.length != 5) {
         return null;
      }

      try {
         return new RoadModernizationService.Tile(Long.parseLong(parts[0]), UUID.fromString(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4]));
      } catch (IllegalArgumentException exception) {
         return null;
      }
   }

   private record Tile(long polityId, UUID worldId, int x, int y, int z) {
   }
}
