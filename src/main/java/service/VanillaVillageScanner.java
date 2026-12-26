package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BlockTask;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.HomeRecord;
import dev.politycraft.model.Polity;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Bed.Part;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;

public final class VanillaVillageScanner {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final Map<Long, List<HomeRecord>> homesByPolity = new ConcurrentHashMap<>();
   private volatile Map<String, List<HomeRecord>> homesByChunk = new HashMap<>();
   private volatile PolityRegistry registry;
   private final Map<UUID, HomeRecord> homeByOwner = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastScanAt = new ConcurrentHashMap<>();
   private final Map<Long, Integer> farmPlotCountByPolity = new ConcurrentHashMap<>();
   private final Map<Long, Integer> farmlandCountByPolity = new ConcurrentHashMap<>();
   private final Map<Long, Integer> cropCountByPolity = new ConcurrentHashMap<>();

   public VanillaVillageScanner(JavaPlugin plugin, PolityStore store) throws SQLException {
      this.plugin = plugin;
      this.store = store;

      for (HomeRecord hr : store.loadCitizenHomes()) {
         this.homesByPolity.computeIfAbsent(hr.polityId(), k -> new ArrayList<>()).add(hr);
         if (hr.ownerId() != null) {
            this.homeByOwner.put(hr.ownerId(), hr);
         }
      }
   }

   private static String chunkKey(UUID worldId, int chunkX, int chunkZ) {
      return worldId + ":" + chunkX + ":" + chunkZ;
   }

   private void setHomes(long polityId, List<HomeRecord> list) {
      this.homesByPolity.put(polityId, list);
      Map<String, List<HomeRecord>> next = new HashMap<>();

      for (List<HomeRecord> homes : this.homesByPolity.values()) {
         for (HomeRecord h : homes) {
            int minCx = Math.floorDiv(h.minX(), 16);
            int maxCx = Math.floorDiv(h.maxX(), 16);
            int minCz = Math.floorDiv(h.minZ(), 16);
            int maxCz = Math.floorDiv(h.maxZ(), 16);

            for (int cx = minCx; cx <= maxCx; cx++) {
               for (int cz = minCz; cz <= maxCz; cz++) {
                  next.computeIfAbsent(chunkKey(h.worldId(), cx, cz), k -> new ArrayList<>()).add(h);
               }
            }
         }
      }

      this.homesByChunk = next;
   }

   private List<HomeRecord> homesInRect(World world, int minX, int minZ, int maxX, int maxZ) {
      if (world == null) {
         return List.of();
      }

      List<HomeRecord> out = new ArrayList<>();
      Set<Long> seen = new HashSet<>();
      UUID wid = world.getUID();
      int minCx = Math.floorDiv(minX, 16);
      int maxCx = Math.floorDiv(maxX, 16);
      int minCz = Math.floorDiv(minZ, 16);
      int maxCz = Math.floorDiv(maxZ, 16);
      Map<String, List<HomeRecord>> index = this.homesByChunk;

      for (int cx = minCx; cx <= maxCx; cx++) {
         for (int cz = minCz; cz <= maxCz; cz++) {
            List<HomeRecord> list = index.get(chunkKey(wid, cx, cz));
            if (list != null) {
               for (HomeRecord h : list) {
                  if (seen.add(h.id())) {
                     out.add(h);
                  }
               }
            }
         }
      }

      return out;
   }

   public void setRegistry(PolityRegistry registry) {
      this.registry = registry;
   }

   private java.util.Collection<Polity> residentPolities() {
      if (this.registry != null) {
         return this.registry.all();
      }

      return List.of();
   }

   public List<HomeRecord> homesOf(long polityId) {
      List<HomeRecord> list = this.homesByPolity.get(polityId);
      return list == null ? List.of() : List.copyOf(list);
   }

   public Optional<HomeRecord> homeOf(UUID villagerId) {
      return villagerId == null ? Optional.empty() : Optional.ofNullable(this.homeByOwner.get(villagerId));
   }

   public boolean isHomeless(UUID villagerId) {
      return villagerId == null || !this.homeByOwner.containsKey(villagerId);
   }

   public int assignedHomeCount(long polityId) {
      int n = 0;

      for (HomeRecord h : this.homesOf(polityId)) {
         if (h.ownerId() != null) {
            n++;
         }
      }

      return n;
   }

   public Optional<HomeRecord> homeAt(Location loc) {
      if (loc != null && loc.getWorld() != null) {
         int x = loc.getBlockX();
         int y = loc.getBlockY();
         int z = loc.getBlockZ();

         for (HomeRecord h : this.homesInRect(loc.getWorld(), x, z, x, z)) {
            if (h.containsXYZ(x, y, z)) {
               return Optional.of(h);
            }
         }

         return Optional.empty();
      } else {
         return Optional.empty();
      }
   }

   public Optional<HomeRecord> homeNear(Location loc, int padding) {
      if (loc != null && loc.getWorld() != null) {
         int x = loc.getBlockX();
         int y = loc.getBlockY();
         int z = loc.getBlockZ();

         for (HomeRecord h : this.homesInRect(loc.getWorld(), x - padding, z - padding, x + padding, z + padding)) {
            if (h.containsXZ(x, z, padding) && y >= h.baseY() - 2 && y <= h.baseY() + 6) {
               return Optional.of(h);
            }
         }

         return Optional.empty();
      } else {
         return Optional.empty();
      }
   }

   public HomeRecord claimDiscoveredBed(Polity polity, World world, Location bedLoc, UUID ownerId) {
      if (polity != null && world != null && bedLoc != null) {
         int bx = bedLoc.getBlockX();
         int by = bedLoc.getBlockY();
         int bz = bedLoc.getBlockZ();
         Block b = world.getBlockAt(bx, by, bz);
         if (b.getBlockData() instanceof Bed bed && bed.getPart() == Part.FOOT) {
            Block head = b.getRelative(bed.getFacing());
            if (Tag.BEDS.isTagged(head.getType())) {
               bx = head.getX();
               by = head.getY();
               bz = head.getZ();
            }
         }

         List<HomeRecord> list = new ArrayList<>(this.homesOf(polity.id()));

         for (int i = 0; i < list.size(); i++) {
            HomeRecord h = list.get(i);
            if (h.bedX() == bx && h.bedY() == by && h.bedZ() == bz) {
               if (h.ownerId() != null && !h.ownerId().equals(ownerId)) {
                  return null;
               }

               HomeRecord claimed = h.withOwner(ownerId);
               list.set(i, claimed);
               this.setHomes(polity.id(), list);
               if (ownerId != null) {
                  this.homeByOwner.put(ownerId, claimed);
               }

               try {
                  this.store.updateHomeOwner(claimed.id(), ownerId);
               } catch (SQLException var14) {
               }

               return claimed;
            }
         }

         HomeRecord built = this.buildHomeFromBed(polity, world, bx, by, bz).withOwner(ownerId);

         try {
            HomeRecord saved = this.store.saveCitizenHome(built);
            list.add(saved);
            this.setHomes(polity.id(), list);
            if (ownerId != null) {
               this.homeByOwner.put(ownerId, saved);
            }

            return saved;
         } catch (SQLException ignored) {
            return null;
         }
      } else {
         return null;
      }
   }

   public void unassignOwner(UUID villagerId) {
      HomeRecord old = this.homeByOwner.remove(villagerId);
      if (old != null) {
         this.updateLocalHome(old.withOwner(null));

         try {
            this.store.updateHomeOwner(old.id(), null);
         } catch (SQLException var4) {
         }
      }
   }

   public Optional<HomeRecord> findFirstUnassignedHome(long polityId) {
      for (HomeRecord h : this.homesOf(polityId)) {
         if (h.ownerId() == null) {
            return Optional.of(h);
         }
      }

      return Optional.empty();
   }

   public boolean claimHome(long homeId, UUID ownerId) {
      if (ownerId == null) {
         return false;
      }

      for (List<HomeRecord> list : this.homesByPolity.values()) {
         for (int i = 0; i < list.size(); i++) {
            HomeRecord h = list.get(i);
            if (h.id() == homeId) {
               if (h.ownerId() != null && !h.ownerId().equals(ownerId)) {
                  return false;
               }

               HomeRecord claimed = h.withOwner(ownerId);
               list.set(i, claimed);
               this.homeByOwner.put(ownerId, claimed);

               try {
                  this.store.updateHomeOwner(claimed.id(), ownerId);
               } catch (SQLException var10) {
               }

               return true;
            }
         }
      }

      return false;
   }

   public int totalHomesCount(long polityId) {
      return this.homesOf(polityId).size();
   }

   public int unassignedHomesCount(long polityId) {
      int count = 0;

      for (HomeRecord h : this.homesOf(polityId)) {
         if (h.ownerId() == null) {
            count++;
         }
      }

      return count;
   }

   public int farmPlotCount(long polityId) {
      return this.farmPlotCountByPolity.getOrDefault(polityId, 0);
   }

   public int farmlandBlockCount(long polityId) {
      return this.farmlandCountByPolity.getOrDefault(polityId, 0);
   }

   public int cropBlockCount(long polityId) {
      return this.cropCountByPolity.getOrDefault(polityId, 0);
   }

   public boolean designateResident(Polity polity, Villager villager) {
      if (villager != null && !villager.isDead() && !this.homeByOwner.containsKey(villager.getUniqueId())) {
         Optional<HomeRecord> free = this.findFirstUnassignedHome(polity.id());
         return free.isPresent() ? this.claimHome(free.get().id(), villager.getUniqueId()) : false;
      } else {
         return false;
      }
   }

   public static boolean sameBuilding(HomeRecord a, HomeRecord b) {
      if (a != null && b != null) {
         if (!a.worldId().equals(b.worldId())) {
            return false;
         }

         if (Math.abs(a.baseY() - b.baseY()) > 4) {
            return false;
         }

         boolean overlapXZ = a.minX() - 1 <= b.maxX() + 1 && a.maxX() + 1 >= b.minX() - 1 && a.minZ() - 1 <= b.maxZ() + 1 && a.maxZ() + 1 >= b.minZ() - 1;
         return overlapXZ;
      } else {
         return false;
      }
   }

   public boolean sharesSameBuilding(UUID a, UUID b) {
      if (a != null && b != null && !a.equals(b)) {
         HomeRecord ha = this.homeByOwner.get(a);
         HomeRecord hb = this.homeByOwner.get(b);
         return sameBuilding(ha, hb);
      } else {
         return false;
      }
   }

   public Optional<HomeRecord> findSpareBedInSameBuilding(long polityId, HomeRecord anchor) {
      if (anchor == null) {
         return Optional.empty();
      }

      for (HomeRecord h : this.homesOf(polityId)) {
         if (h.ownerId() == null && h.id() != anchor.id() && sameBuilding(anchor, h)) {
            return Optional.of(h);
         }
      }

      return Optional.empty();
   }

   public boolean tryHouseCoupleTogether(Polity polity, UUID a, UUID b) {
      if (polity != null && a != null && b != null && !a.equals(b)) {
         if (this.sharesSameBuilding(a, b)) {
            return true;
         }

         HomeRecord ha = this.homeByOwner.get(a);
         HomeRecord hb = this.homeByOwner.get(b);
         if (ha != null) {
            Optional<HomeRecord> spare = this.findSpareBedInSameBuilding(polity.id(), ha);
            if (spare.isPresent() && this.claimHome(spare.get().id(), b)) {
               if (hb != null) {
                  this.releaseHome(hb);
               }

               return true;
            }
         }

         if (hb != null) {
            Optional<HomeRecord> spare = this.findSpareBedInSameBuilding(polity.id(), hb);
            if (spare.isPresent() && this.claimHome(spare.get().id(), a)) {
               if (ha != null) {
                  this.releaseHome(ha);
               }

               return true;
            }
         }

         List<HomeRecord> freeHomes = new ArrayList<>();

         for (HomeRecord h : this.homesOf(polity.id())) {
            if (h.ownerId() == null) {
               freeHomes.add(h);
            }
         }

         for (int i = 0; i < freeHomes.size(); i++) {
            HomeRecord first = freeHomes.get(i);

            for (int j = i + 1; j < freeHomes.size(); j++) {
               HomeRecord second = freeHomes.get(j);
               if (sameBuilding(first, second)) {
                  HomeRecord oldA = this.homeByOwner.get(a);
                  HomeRecord oldB = this.homeByOwner.get(b);
                  if (this.claimHome(first.id(), a)) {
                     if (this.claimHome(second.id(), b)) {
                        if (oldA != null && oldA.id() != first.id()) {
                           this.releaseHome(oldA);
                        }

                        if (oldB != null && oldB.id() != second.id()) {
                           this.releaseHome(oldB);
                        }

                        return true;
                     }

                     this.releaseHome(first);
                     if (oldA != null) {
                        this.claimHome(oldA.id(), a);
                     } else {
                        this.homeByOwner.remove(a);
                     }
                  }
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public void scanAndAssign(Polity polity, World world, List<Villager> residents, UUID leaderId, boolean force) {
      if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
         long now = System.currentTimeMillis();
         if (!force && now - this.lastScanAt.getOrDefault(polity.id(), 0L) < 120000L) {
            this.assignMissingResidents(polity, residents, leaderId);
         } else {
            this.lastScanAt.put(polity.id(), now);
            int radius = scanRadiusBlocks(polity.radiusChunks());
            int cx = (polity.centerChunkX() << 4) + 8;
            int cz = (polity.centerChunkZ() << 4) + 8;
            int minChunkX = cx - radius >> 4;
            int maxChunkX = cx + radius >> 4;
            int minChunkZ = cz - radius >> 4;
            int maxChunkZ = cz + radius >> 4;
            int baseSearchY = ConstructionService.naturalGroundY(world, cx, cz);
            List<HomeRecord> existing = new ArrayList<>(this.homesOf(polity.id()));
            Set<String> knownBeds = new HashSet<>();

            for (HomeRecord h : existing) {
               knownBeds.add(h.bedX() + ":" + h.bedY() + ":" + h.bedZ());
            }

            int cropBlocks = 0;
            Set<Long> farmlandCoords = new HashSet<>();
            int worldMinY = world.getMinHeight() + 1;
            int worldMaxY = world.getMaxHeight() - 2;

            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
               for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                  if (world.isChunkLoaded(chunkX, chunkZ)
                     && (this.registry == null
                        || this.registry.claims(polity.id(), world.getUID(), chunkX, chunkZ)
                        || !this.registry.isClaimed(world.getUID(), chunkX, chunkZ))) {
                     ChunkSnapshot snap = world.getChunkAt(chunkX, chunkZ).getChunkSnapshot(true, false, false);
                     int xStart = Math.max(0, cx - radius - (chunkX << 4));
                     int xEnd = Math.min(15, cx + radius - (chunkX << 4));
                     int zStart = Math.max(0, cz - radius - (chunkZ << 4));
                     int zEnd = Math.min(15, cz + radius - (chunkZ << 4));

                     for (int rx = xStart; rx <= xEnd; rx++) {
                        for (int rz = zStart; rz <= zEnd; rz++) {
                           int x = (chunkX << 4) + rx;
                           int z = (chunkZ << 4) + rz;
                           int topY = snap.getHighestBlockYAt(rx, rz);
                           int minY = Math.max(worldMinY, Math.min(topY - 10, baseSearchY - 6));
                           int maxY = Math.min(worldMaxY, Math.max(topY + 1, baseSearchY + 6));

                           for (int y = minY; y <= maxY; y++) {
                              Material m = snap.getBlockType(rx, y, rz);
                              if (m != Material.AIR && m != Material.CAVE_AIR && m != Material.VOID_AIR) {
                                 if (m == Material.FARMLAND) {
                                    farmlandCoords.add(packXZ(x, z));
                                 } else if (Tag.CROPS.isTagged(m)) {
                                    cropBlocks++;
                                 } else if (Tag.BEDS.isTagged(m) && !(snap.getBlockData(rx, y, rz) instanceof Bed bed && bed.getPart() != Part.HEAD)) {
                                    String bedKey = x + ":" + y + ":" + z;
                                    if (!knownBeds.contains(bedKey)) {
                                       HomeRecord detected = this.buildHomeFromBed(polity, world, x, y, z);
                                       if (detected != null) {
                                          knownBeds.add(bedKey);
                                          this.claimHomeChunk(polity, world, chunkX, chunkZ);

                                          try {
                                             HomeRecord saved = this.store.saveCitizenHome(detected);
                                             existing.add(saved);
                                          } catch (SQLException exception) {
                                             this.plugin.getLogger().warning("Could not save village home: " + exception.getMessage());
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

            java.util.Set<Long> liveIds = new java.util.HashSet<>();

            for (Polity p : residentPolities()) {
               liveIds.add(p.id());
            }

            this.farmPlotCountByPolity.keySet().retainAll(liveIds);
            this.farmlandCountByPolity.keySet().retainAll(liveIds);
            this.cropCountByPolity.keySet().retainAll(liveIds);
            this.lastScanAt.keySet().retainAll(liveIds);
            int farmClusters = countConnectedFarmClusters(farmlandCoords);
            this.farmPlotCountByPolity.put(polity.id(), farmClusters);
            this.farmlandCountByPolity.put(polity.id(), farmlandCoords.size());
            this.cropCountByPolity.put(polity.id(), cropBlocks);
            existing = this.pruneMissingBeds(existing, world);
            this.setHomes(polity.id(), existing);
            this.assignMissingResidents(polity, residents, leaderId);
         }
      }
   }

   public static int scanRadiusBlocks(int radiusChunks) {
      return Math.min(128, Math.max(36, radiusChunks * 16));
   }

   public int registerCompletedBeds(Polity polity, World world, List<BlockTask> plan) {
      if (polity != null && world != null && plan != null && !plan.isEmpty()) {
         List<HomeRecord> existing = new ArrayList<>(this.homesOf(polity.id()));
         Set<String> knownBeds = new HashSet<>();

         for (HomeRecord h : existing) {
            knownBeds.add(h.bedX() + ":" + h.bedY() + ":" + h.bedZ());
         }

         int added = 0;

         for (BlockTask task : plan) {
            if (Tag.BEDS.isTagged(task.material())
               && (task.blockData() == null || task.blockData().contains("part=head"))
               && world.isChunkLoaded(task.x() >> 4, task.z() >> 4)) {
               Block b = world.getBlockAt(task.x(), task.y(), task.z());
               if (Tag.BEDS.isTagged(b.getType())) {
                  String bedKey = task.x() + ":" + task.y() + ":" + task.z();
                  if (!knownBeds.contains(bedKey)) {
                     HomeRecord detected = this.buildHomeFromBed(polity, world, task.x(), task.y(), task.z());
                     if (detected != null) {
                        knownBeds.add(bedKey);

                        try {
                           HomeRecord saved = this.store.saveCitizenHome(detected);
                           existing.add(saved);
                           added++;
                        } catch (SQLException exception) {
                           this.plugin.getLogger().warning("Could not register completed bed: " + exception.getMessage());
                        }
                     }
                  }
               }
            }
         }

         if (added > 0) {
            this.setHomes(polity.id(), existing);
            this.lastScanAt.remove(polity.id());
         }

         return added;
      } else {
         return 0;
      }
   }

   public static int countBedHeadsInPlan(List<BlockTask> plan) {
      if (plan != null && !plan.isEmpty()) {
         int count = 0;

         for (BlockTask task : plan) {
            if (Tag.BEDS.isTagged(task.material()) && task.blockData() != null && task.blockData().contains("part=head")) {
               count++;
            }
         }

         return count;
      } else {
         return 0;
      }
   }

   private static long packXZ(int x, int z) {
      return (long)x << 32 ^ z & 4294967295L;
   }

   private static int countConnectedFarmClusters(Set<Long> coords) {
      if (coords.isEmpty()) {
         return 0;
      }

      Map<Long, List<Long>> buckets = new HashMap<>();

      for (long key : coords) {
         int x = (int)(key >> 32);
         int z = (int)key;
         long bk = packXZ(Math.floorDiv(x, 5), Math.floorDiv(z, 5));
         buckets.computeIfAbsent(bk, k -> new ArrayList<>()).add(key);
      }

      Set<Long> visited = new HashSet<>();
      Deque<Long> queue = new ArrayDeque<>();
      int clusters = 0;

      for (long seed : coords) {
         if (visited.add(seed)) {
            clusters++;
            queue.add(seed);

            while (!queue.isEmpty()) {
               long cur = queue.poll();
               int cx = (int)(cur >> 32);
               int cz = (int)cur;
               int bx = Math.floorDiv(cx, 5);
               int bz = Math.floorDiv(cz, 5);

               for (int dx = -1; dx <= 1; dx++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     List<Long> bucket = buckets.get(packXZ(bx + dx, bz + dz));
                     if (bucket != null) {
                        for (long cand : bucket) {
                           if (!visited.contains(cand)) {
                              int tx = (int)(cand >> 32);
                              int tz = (int)cand;
                              if (Math.abs(tx - cx) <= 4 && Math.abs(tz - cz) <= 4) {
                                 visited.add(cand);
                                 queue.add(cand);
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      return clusters;
   }

   private void assignMissingResidents(Polity polity, List<Villager> residents, UUID leaderId) {
      if (residents != null && !residents.isEmpty()) {
         Set<UUID> livingIds = new HashSet<>();

         for (Villager v : residents) {
            if (!v.isDead()) {
               livingIds.add(v.getUniqueId());
            }
         }

         List<HomeRecord> homes = new ArrayList<>(this.homesOf(polity.id()));

         for (int i = 0; i < homes.size(); i++) {
            HomeRecord h = homes.get(i);
            if (h.ownerId() != null && !livingIds.contains(h.ownerId()) && this.plugin.getServer().getEntity(h.ownerId()) == null) {
               this.homeByOwner.remove(h.ownerId());
               HomeRecord freed = h.withOwner(null);
               homes.set(i, freed);

               try {
                  this.store.updateHomeOwner(h.id(), null);
               } catch (SQLException var17) {
               }
            }
         }

         List<Villager> ordered = new ArrayList<>(residents);
         if (leaderId != null) {
            ordered.sort((a, b) -> Boolean.compare(!a.getUniqueId().equals(leaderId), !b.getUniqueId().equals(leaderId)));
         }

         for (Villager v : ordered) {
            if (!v.isDead() && !this.homeByOwner.containsKey(v.getUniqueId())) {
               int bestIdx = -1;
               double bestDistSq = Double.MAX_VALUE;

               for (int i = 0; i < homes.size(); i++) {
                  HomeRecord h = homes.get(i);
                  if (h.ownerId() == null && h.worldId().equals(v.getWorld().getUID())) {
                     double dSq = Math.pow(h.bedX() - v.getLocation().getX(), 2.0)
                        + Math.pow(h.bedZ() - v.getLocation().getZ(), 2.0)
                        + 4.0 * Math.pow(h.bedY() - v.getLocation().getY(), 2.0);
                     if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        bestIdx = i;
                     }
                  }
               }

               if (bestIdx >= 0) {
                  HomeRecord claimed = homes.get(bestIdx).withOwner(v.getUniqueId());
                  homes.set(bestIdx, claimed);
                  this.homeByOwner.put(v.getUniqueId(), claimed);

                  try {
                     this.store.updateHomeOwner(claimed.id(), v.getUniqueId());
                  } catch (SQLException var16) {
                  }
               }
            }
         }

         this.setHomes(polity.id(), homes);
      }
   }

   private List<HomeRecord> pruneMissingBeds(List<HomeRecord> homes, World world) {
      List<HomeRecord> surviving = new ArrayList<>();

      for (HomeRecord h : homes) {
         if (h.id() == 0L) {
            surviving.add(h);
            continue;
         }

         boolean keep = true;
         if (world.isChunkLoaded(h.bedX() >> 4, h.bedZ() >> 4)) {
            keep = Tag.BEDS.isTagged(world.getBlockAt(h.bedX(), h.bedY(), h.bedZ()).getType());
         }

         if (keep) {
            surviving.add(h);
         } else {
            if (h.ownerId() != null) {
               this.homeByOwner.remove(h.ownerId());
            }

            try {
               this.store.deleteCitizenHome(h.id());
            } catch (SQLException exception) {
               this.plugin.getLogger().warning("Could not remove stale home: " + exception.getMessage());
            }
         }
      }

      return surviving;
   }

   private void claimHomeChunk(Polity polity, World world, int chunkX, int chunkZ) {
      if (this.registry == null
         || this.registry.claims(polity.id(), world.getUID(), chunkX, chunkZ)
         || this.registry.isClaimed(world.getUID(), chunkX, chunkZ)) {
         return;
      }

      this.registry.loadClaim(world.getUID(), chunkX, chunkZ, polity.id(), false);

      try {
         this.store.saveChunkClaim(world.getUID(), chunkX, chunkZ, polity.id(), false, System.currentTimeMillis(), null);
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not claim village home chunk: " + exception.getMessage());
      }
   }

   private HomeRecord buildHomeFromBed(Polity polity, World world, int bx, int by, int bz) {
      int minX = bx;
      int maxX = bx;
      int minZ = bz;
      int maxZ = bz;
      int doorX = bx;
      int doorY = by;
      int doorZ = bz;
      boolean foundDoor = false;
      int bestDoorDistSq = Integer.MAX_VALUE;
      Deque<int[]> queue = new ArrayDeque<>();
      Set<Long> visited = new HashSet<>();
      int[][] dirs = new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

      for (int[] d : dirs) {
         this.enqueueStructureCell(world, bx + d[0], by + d[1], bz + d[2], bx, by, bz, queue, visited);
      }

      while (!queue.isEmpty() && visited.size() < 2048) {
         int[] cur = queue.poll();
         int x = cur[0];
         int y = cur[1];
         int z = cur[2];
         Material m = world.getBlockAt(x, y, z).getType();
         if (Tag.DOORS.isTagged(m)) {
            int dSq = (x - bx) * (x - bx) + (z - bz) * (z - bz);
            if (dSq < bestDoorDistSq) {
               bestDoorDistSq = dSq;
               doorX = x;
               doorY = y;
               doorZ = z;
               foundDoor = true;
            }
         } else if (isVanillaBuildingMaterial(m)) {
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
         }

         for (int[] d : dirs) {
            this.enqueueStructureCell(world, x + d[0], y + d[1], z + d[2], bx, by, bz, queue, visited);
         }
      }

      if (maxX - minX < 2) {
         minX = bx - 2;
         maxX = bx + 2;
      }

      if (maxZ - minZ < 2) {
         minZ = bz - 2;
         maxZ = bz + 2;
      }

      if (!foundDoor) {
         doorX = bx;
         doorZ = maxZ + 1;
         doorY = by;
      }

      return new HomeRecord(0L, polity.id(), world.getUID(), minX, minZ, maxX, maxZ, by, doorX, doorY, doorZ, bx, by, bz, null, true);
   }

   private void enqueueStructureCell(World world, int x, int y, int z, int bx, int by, int bz, Deque<int[]> queue, Set<Long> visited) {
      if (Math.abs(x - bx) > 4 || Math.abs(z - bz) > 4 || y < by - 1 || y > by + 2) {
         return;
      }

      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
         return;
      }

      long key = ((long)(x & 0xFFFFF) << 42) | ((long)(y & 0x3FFFF) << 20) | (z & 0xFFFFF);
      if (!visited.add(key)) {
         return;
      }

      Material m = world.getBlockAt(x, y, z).getType();
      if (!isVanillaBuildingMaterial(m) && !Tag.DOORS.isTagged(m)) {
         return;
      }

      queue.add(new int[]{x, y, z});
   }

   public boolean overlapsHomeOrDoorway(UUID worldId, int minX, int minZ, int maxX, int maxZ, int padding) {
      for (List<HomeRecord> list : this.homesByPolity.values()) {
         for (HomeRecord h : list) {
            if (h.worldId().equals(worldId)) {
               if (minX <= h.maxX() + padding && maxX >= h.minX() - padding && minZ <= h.maxZ() + padding && maxZ >= h.minZ() - padding) {
                  return true;
               }

               if (h.blocksDoorway(minX, minZ, maxX, maxZ)) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   public boolean hasVanillaStructureBlocks(World world, int minX, int minZ, int maxX, int maxZ, int margin) {
      return world == null ? false : this.hasVanillaStructureBlocksSnapshot(world, new HashMap<>(), minX, minZ, maxX, maxZ, margin);
   }

   public boolean hasVanillaStructureBlocksColumn(World world, int x, int z) {
      if (world == null) {
         return false;
      }

      if (!world.isChunkLoaded(x >> 4, z >> 4)) {
         return true;
      }

      int minH = world.getMinHeight() + 1;
      int maxH = world.getMaxHeight() - 1;
      int topY = Math.max(minH, Math.min(maxH - 1, world.getHighestBlockYAt(x, z)));
      int gy = ConstructionService.naturalGroundY(world, x, z);
      int yStart = Math.max(minH, gy - 1);
      int yEnd = Math.min(maxH, Math.max(topY + 1, gy + 5));

      for (int y = yStart; y <= yEnd; y++) {
         Material m = world.getBlockAt(x, y, z).getType();
         if (isVanillaBuildingMaterial(m)
            || Tag.DOORS.isTagged(m)
            || Tag.BEDS.isTagged(m)
            || Tag.FENCES.isTagged(m)
            || Tag.FENCE_GATES.isTagged(m)
            || Tag.WALLS.isTagged(m)) {
            return true;
         }
      }

      return false;
   }

   public boolean hasVanillaStructureBlocksSnapshot(World world, Map<Long, ChunkSnapshot> cache, int minX, int minZ, int maxX, int maxZ, int margin) {
      if (world == null) {
         return false;
      }

      int sx0 = minX - margin;
      int sx1 = maxX + margin;
      int sz0 = minZ - margin;
      int sz1 = maxZ + margin;
      int minH = world.getMinHeight() + 1;
      int maxH = world.getMaxHeight() - 1;

      for (int x = sx0; x <= sx1; x++) {
         int cx = x >> 4;
         int lx = x & 15;

         for (int z = sz0; z <= sz1; z++) {
            int cz = z >> 4;
            if (!world.isChunkLoaded(cx, cz)) {
               return true;
            }

            long ck = (long)cx << 32 | cz & 4294967295L;
            ChunkSnapshot snap = cache.computeIfAbsent(ck, k -> world.getChunkAt(cx, cz).getChunkSnapshot(true, false, false));
            int lz = z & 15;
            int topY = Math.max(minH, Math.min(maxH - 1, snap.getHighestBlockYAt(lx, lz)));
            int gy = ConstructionService.naturalGroundY(snap, lx, lz, minH, maxH);
            int yStart = Math.max(minH, gy - 1);
            int yEnd = Math.min(maxH, Math.max(topY + 1, gy + 5));
            int y = yStart;

            while (y <= yEnd) {
               Material m = snap.getBlockType(lx, y, lz);
               if (!isVanillaBuildingMaterial(m)
                  && !Tag.DOORS.isTagged(m)
                  && !Tag.BEDS.isTagged(m)
                  && !Tag.FENCES.isTagged(m)
                  && !Tag.FENCE_GATES.isTagged(m)
                  && !Tag.WALLS.isTagged(m)) {
                  if (x < minX
                     || x > maxX
                     || z < minZ
                     || z > maxZ
                     || m != Material.BELL && m != Material.COMPOSTER && m != Material.FARMLAND && m != Material.HAY_BLOCK) {
                     if (m == Material.DIRT_PATH && x > minX && x < maxX && z > minZ && z < maxZ) {
                        return true;
                     }

                     y++;
                     continue;
                  }

                  return true;
               }

               return true;
            }
         }
      }

      return false;
   }

   public Location findOuterBorderSite(Polity polity, World world, int claimChunkX, int claimChunkZ) {
      return this.findOuterBorderSite(polity, world, claimChunkX, claimChunkZ, List.of());
   }

   public Location findOuterBorderSite(Polity polity, World world, int claimChunkX, int claimChunkZ, List<BuildFootprint> existingFootprints) {
      if (world != null && world.isChunkLoaded(claimChunkX, claimChunkZ)) {
         int centerChunkX = polity.centerChunkX();
         int centerChunkZ = polity.centerChunkZ();
         int centerX = (centerChunkX << 4) + 8;
         int centerZ = (centerChunkZ << 4) + 8;
         int centerGround = ConstructionService.naturalGroundY(world, centerX, centerZ);
         if (Math.abs(claimChunkX - centerChunkX) <= 1 && Math.abs(claimChunkZ - centerChunkZ) <= 1) {
            return null;
         }

         int dirX = Integer.compare(claimChunkX, centerChunkX);
         int dirZ = Integer.compare(claimChunkZ, centerChunkZ);
         int baseX = (claimChunkX << 4) + (dirX > 0 ? 13 : (dirX < 0 ? 2 : 8));
         int baseZ = (claimChunkZ << 4) + (dirZ > 0 ? 13 : (dirZ < 0 ? 2 : 8));

         for (int r = 0; r <= 4; r += 2) {
            int[][] offsets = r == 0 ? new int[][]{{0, 0}} : new int[][]{{r, 0}, {-r, 0}, {0, r}, {0, -r}};

            for (int[] off : offsets) {
               int x = baseX + off[0];
               int z = baseZ + off[1];
               int distFromBellSq = (x - centerX) * (x - centerX) + (z - centerZ) * (z - centerZ);
               if (distFromBellSq >= 784) {
                  boolean nearOtherPost = false;

                  for (BuildFootprint fp : existingFootprints) {
                     if (fp.blueprint().equals("border-post")) {
                        int dx = fp.centerX() - x;
                        int dz = fp.centerZ() - z;
                        if (dx * dx + dz * dz < 576) {
                           nearOtherPost = true;
                           break;
                        }
                     }
                  }

                  if (!nearOtherPost && world.isChunkLoaded(x >> 4, z >> 4)) {
                     int topY = world.getHighestBlockYAt(x, z);
                     Material top = world.getBlockAt(x, topY, z).getType();
                     if (top != Material.WATER
                        && top != Material.LAVA
                        && top != Material.POWDER_SNOW
                        && !this.overlapsHomeOrDoorway(world.getUID(), x - 1, z - 1, x + 1, z + 1, 2)
                        && !this.hasVanillaStructureBlocks(world, x - 1, z - 1, x + 1, z + 1, 1)) {
                        int gy = ConstructionService.naturalGroundY(world, x, z);
                        if (topY - gy <= 2 && Math.abs(gy - centerGround) <= 18) {
                           return new Location(world, x, gy, z);
                        }
                     }
                  }
               }
            }
         }

         return null;
      } else {
         return null;
      }
   }

   public static boolean isVanillaBuildingMaterial(Material m) {
      if (m == null || m.isAir()) {
         return false;
      }

      if (!Tag.PLANKS.isTagged(m)
         && !Tag.WOODEN_STAIRS.isTagged(m)
         && !Tag.WOODEN_SLABS.isTagged(m)
         && !Tag.STAIRS.isTagged(m)
         && !Tag.SLABS.isTagged(m)
         && !Tag.DOORS.isTagged(m)
         && !Tag.TRAPDOORS.isTagged(m)
         && !Tag.BEDS.isTagged(m)
         && !Tag.FENCES.isTagged(m)
         && !Tag.FENCE_GATES.isTagged(m)
         && !Tag.WALLS.isTagged(m)
         && !Tag.BANNERS.isTagged(m)
         && !Tag.WOOL_CARPETS.isTagged(m)
         && !Tag.ALL_SIGNS.isTagged(m)) {
         return switch (m) {
            case COBBLESTONE, MOSSY_COBBLESTONE, STONE_BRICKS, MOSSY_STONE_BRICKS, CRACKED_STONE_BRICKS, CHISELED_STONE_BRICKS, SMOOTH_STONE, BRICKS, CUT_SANDSTONE, CHISELED_SANDSTONE, SMOOTH_SANDSTONE, TERRACOTTA, GLASS, GLASS_PANE, WHITE_STAINED_GLASS_PANE, YELLOW_TERRACOTTA, ORANGE_TERRACOTTA, WHITE_TERRACOTTA, STRIPPED_OAK_LOG, STRIPPED_SPRUCE_LOG, STRIPPED_BIRCH_LOG, STRIPPED_ACACIA_LOG, STRIPPED_JUNGLE_LOG, STRIPPED_MANGROVE_LOG, STRIPPED_CHERRY_LOG, STRIPPED_DARK_OAK_LOG, CHEST, BARREL, CRAFTING_TABLE, FURNACE, BLAST_FURNACE, SMOKER, BREWING_STAND, CARTOGRAPHY_TABLE, FLETCHING_TABLE, SMITHING_TABLE, GRINDSTONE, STONECUTTER, LOOM, LECTERN, CAULDRON, BELL, LANTERN, BOOKSHELF, TORCH, WALL_TORCH, IRON_BARS, MUD_BRICKS -> true;
            default -> false;
         };
      } else {
         return true;
      }
   }

   private void releaseHome(HomeRecord old) {
      if (old != null && old.id() != 0L) {
         this.updateLocalHome(old.withOwner(null));

         try {
            this.store.updateHomeOwner(old.id(), null);
         } catch (SQLException ignored) {
         }
      }
   }

   private void updateLocalHome(HomeRecord updated) {
      List<HomeRecord> list = this.homesByPolity.get(updated.polityId());
      if (list != null) {
         for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id() == updated.id()) {
               list.set(i, updated);
               return;
            }
         }
      }
   }
}
