package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoadStandard;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;

public final class TradeRoadService {
   private static final String STATE_NAMESPACE = "trade_road_pairs";
   private static final String PROJECTS_NAMESPACE = "trade_road_projects";
   private static final int MAX_STALL_TICKS = 1200;
   private final JavaPlugin plugin;
   private final ConstructionService construction;
   private final VanillaVillageScanner vanilla;
   private PolityStore store;
   private ChunkTicketManager tickets;
   private RoadModernizationService modernization;
   private final Map<String, TradeRoadService.RoadProject> projects = new ConcurrentHashMap<>();
   private final Set<String> completedPairs = ConcurrentHashMap.newKeySet();

   public TradeRoadService(JavaPlugin plugin, ConstructionService construction, VanillaVillageScanner vanilla) {
      this.plugin = plugin;
      this.construction = construction;
      this.vanilla = vanilla;
   }

   public void wire(PolityStore store, ChunkTicketManager tickets) {
      this.store = store;
      this.tickets = tickets;
      if (store != null) {
         try {
            this.completedPairs.addAll(store.loadRuntimeState(STATE_NAMESPACE).keySet());
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Could not load completed trade roads: " + exception.getMessage());
         }

         try {
            for (Map.Entry<String, String> entry : store.loadRuntimeState(PROJECTS_NAMESPACE).entrySet()) {
               TradeRoadService.RoadProject proj = deserializeProject(entry.getKey(), entry.getValue());
               if (proj != null && !this.completedPairs.contains(proj.key)) {
                  this.projects.put(proj.key, proj);
               }
            }
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Could not load trade road projects: " + exception.getMessage());
         }
      }
   }

   public void setModernization(RoadModernizationService modernization) {
      this.modernization = modernization;
   }

   public boolean hasCompletedRoad(long a, long b) {
      return this.completedPairs.contains(pairKey(a, b));
   }

   public int activeRoadCount() {
      return this.projects.size();
   }

   public boolean scheduleRoad(Polity a, Polity b, World world) {
      if (a != null && b != null && world != null && a.worldId().equals(b.worldId())) {
         String key = pairKey(a.id(), b.id());
         if (!this.completedPairs.contains(key) && !this.projects.containsKey(key)) {
            Location start = this.anchorOf(a, b, world);
            Location end = this.anchorOf(b, a, world);
            int dist = (int)Math.ceil(Math.hypot(end.getBlockX() - start.getBlockX(), end.getBlockZ() - start.getBlockZ()));
            if (dist >= 10 && dist <= 900) {
               Deque<int[]> steps = new ArrayDeque<>();
               double dx = (double)(end.getBlockX() - start.getBlockX()) / dist;
               double dz = (double)(end.getBlockZ() - start.getBlockZ()) / dist;
               int prevX = Integer.MIN_VALUE;
               int prevZ = Integer.MIN_VALUE;

               for (int i = 0; i <= dist; i++) {
                  int x = start.getBlockX() + (int)Math.round(dx * i);
                  int z = start.getBlockZ() + (int)Math.round(dz * i);
                  if (x != prevX || z != prevZ) {
                     prevX = x;
                     prevZ = z;
                     steps.addLast(new int[]{x, z});
                  }
               }

               if (steps.isEmpty()) {
                  return false;
               }

               TradeRoadService.RoadProject project = new TradeRoadService.RoadProject(world.getUID(), key, steps, dx, dz, corridorId(key), new long[]{a.id(), b.id()});
               this.projects.put(key, project);
               this.persistProject(project);
               return true;
            } else {
               return false;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public void tick() {
      if (!this.projects.isEmpty()) {
         for (TradeRoadService.RoadProject proj : this.projects.values()) {
            World world = this.plugin.getServer().getWorld(proj.worldId);
            if (world == null) {
               this.dropProject(proj);
               continue;
            }

            int placed = 0;
            int inspected = 0;

            while (!proj.queue.isEmpty() && placed < 3 && inspected < 12) {
               int[] xz = proj.queue.peekFirst();
               int x = xz[0];
               int z = xz[1];
               if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                  if (this.tickets != null) {
                     this.tickets.updateCorridor(proj.corridorId, proj.worldId, x >> 4, z >> 4);
                  }
                  break;
               }

               proj.queue.pollFirst();
               inspected++;
               if (this.layTerrainRoadSlice(world, x, z, proj)) {
                  placed++;
                  proj.placed++;
               }
            }

            if (proj.queue.isEmpty()) {
               if (proj.placed > 0) {
                  this.completedPairs.add(proj.key);
                  if (this.store != null) {
                     this.store.saveRuntimeState(STATE_NAMESPACE, Map.of(proj.key, String.valueOf(proj.placed)));
                     for (long ownerId : proj.ownerIds) {
                        this.store.logEvent(ownerId, "TRADE_ROAD_BUILT", proj.placed + " tiles pair=" + proj.key);
                     }
                  }
               }

               this.dropProject(proj);
            } else if (inspected > 0) {
               proj.stallTicks = 0;
               this.persistProject(proj);
            } else if (++proj.stallTicks > MAX_STALL_TICKS) {
               this.dropProject(proj);
            }
         }
      }
   }

   private void dropProject(TradeRoadService.RoadProject proj) {
      this.projects.remove(proj.key, proj);
      if (this.store != null) {
         this.store.deleteRuntimeState(PROJECTS_NAMESPACE, List.of(proj.key));
      }
      if (this.tickets != null) {
         this.tickets.releaseCorridor(proj.corridorId);
      }
   }

   private void persistProject(TradeRoadService.RoadProject proj) {
      if (this.store != null) {
         this.store.saveRuntimeState(PROJECTS_NAMESPACE, Map.of(proj.key, serializeProject(proj)));
      }
   }

   private static String serializeProject(TradeRoadService.RoadProject proj) {
      StringBuilder out = new StringBuilder();
      out.append(proj.worldId).append('|').append(proj.dx).append('|').append(proj.dz).append('|').append(proj.lastY).append('|').append(proj.placed).append('|');
      boolean first = true;

      for (int[] xz : proj.queue) {
         if (!first) {
            out.append(';');
         }

         out.append(xz[0]).append(',').append(xz[1]);
         first = false;
      }

      return out.toString();
   }

   private static TradeRoadService.RoadProject deserializeProject(String key, String raw) {
      if (key != null && raw != null) {
         String[] parts = raw.split("\\|", 6);
         if (parts.length < 6) {
            return null;
         }

         try {
            UUID worldId = UUID.fromString(parts[0]);
            double dx = Double.parseDouble(parts[1]);
            double dz = Double.parseDouble(parts[2]);
            int lastY = Integer.parseInt(parts[3]);
            int placed = Integer.parseInt(parts[4]);
            Deque<int[]> queue = new ArrayDeque<>();
            if (!parts[5].isBlank()) {
               for (String step : parts[5].split(";")) {
                  String[] xz = step.split(",");
                  if (xz.length == 2) {
                     queue.addLast(new int[]{Integer.parseInt(xz[0].trim()), Integer.parseInt(xz[1].trim())});
                  }
               }
            }

            if (queue.isEmpty()) {
               return null;
            }

            String[] pair = key.split(":");
            if (pair.length != 2) {
               return null;
            }

            long[] owners = new long[]{Long.parseLong(pair[0].trim()), Long.parseLong(pair[1].trim())};
            TradeRoadService.RoadProject proj = new TradeRoadService.RoadProject(worldId, key, queue, dx, dz, corridorId(key), owners);
            proj.lastY = lastY;
            proj.placed = placed;
            return proj;
         } catch (RuntimeException exception) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static long corridorId(String key) {
      return 0x524F414400000000L | key.hashCode() & 4294967295L;
   }

   private boolean layTerrainRoadSlice(World world, int x, int z, TradeRoadService.RoadProject proj) {
      int px = Math.abs(proj.dx) >= Math.abs(proj.dz) ? 0 : 1;
      int pz = Math.abs(proj.dx) >= Math.abs(proj.dz) ? 1 : 0;
      boolean changed = false;
      int topY = world.getHighestBlockYAt(x, z);
      Material topMat = world.getBlockAt(x, topY, z).getType();
      boolean overWater = topMat == Material.WATER || topMat == Material.ICE || topMat == Material.KELP;
      if (overWater) {
         return false;
      } else {
         int gy = ConstructionService.naturalGroundY(world, x, z);
         if (topMat == Material.LAVA) {
            return false;
         }

         if (this.construction.overlapsFootprint(world.getUID(), x, z, x, z, 0)) {
            return false;
         }

         if (this.vanilla != null && this.vanilla.overlapsHomeOrDoorway(world.getUID(), x, z, x, z, 0)) {
            return false;
         }

         int surfaceY = gy - 1;
         if (surfaceY <= world.getMinHeight()) {
            return false;
         }

         int prevY = proj.lastY;
         if (prevY > 0 && Math.abs(surfaceY - prevY) > 2) {
            return false;
         }
         int roadY = surfaceY;
         proj.lastY = roadY;

         for (int w = 0; w <= 1; w++) {
            int rx = x + px * w;
            int rz = z + pz * w;
            if (world.isChunkLoaded(rx >> 4, rz >> 4) && (this.vanilla == null || !this.vanilla.overlapsHomeOrDoorway(world.getUID(), rx, rz, rx, rz, 0))) {
               int rgy = ConstructionService.naturalGroundY(world, rx, rz) - 1;
               Block surface = world.getBlockAt(rx, rgy, rz);
               Block above = surface.getRelative(0, 1, 0);
               Material sliceMat = RoadStandard.dirtSurface();
               if (!VanillaVillageScanner.isVanillaBuildingMaterial(above.getType())
                  && !VanillaVillageScanner.isVanillaBuildingMaterial(surface.getType())
                  && !surface.getType().isAir()
                  && !surface.isLiquid()) {
                  Material roadMat = sliceMat;

                  if (!RoadStandard.isDirtRoad(surface.getType()) && !RoadStandard.isModernRoad(surface.getType())) {
                     if (Tag.LEAVES.isTagged(above.getType())
                        || Tag.FLOWERS.isTagged(above.getType())
                        || above.getType() == Material.SHORT_GRASS
                        || above.getType() == Material.TALL_GRASS) {
                        above.setType(Material.AIR, false);
                     }

                     surface.setType(roadMat, false);
                     changed = true;
                  }
                  if (RoadStandard.isDirtRoad(surface.getType()) && this.modernization != null) {
                     this.modernization.register(proj.ownerIds, world.getUID(), rx, rgy, rz);
                  }
               }
            }
         }

         if (changed) {
            Location fx = new Location(world, x + 0.5, surfaceY + 1.0, z + 0.5);
            world.spawnParticle(Particle.BLOCK, fx, 4, 0.25, 0.1, 0.25, Material.DIRT_PATH.createBlockData());
            if ((x + z) % 6 == 0) {
               world.playSound(fx, Sound.BLOCK_GRAVEL_PLACE, 0.35F, 1.0F);
            }
         }

         return changed;
      }
   }

   private Location anchorOf(Polity from, Polity toward, World world) {
      int tx = (toward.centerChunkX() << 4) + 8;
      int tz = (toward.centerChunkZ() << 4) + 8;
      Location best = null;
      double bestSq = Double.MAX_VALUE;

      for (BuildFootprint fp : this.construction.footprintsOf(from.id())) {
         if (fp.completed() && fp.blueprint().equals("town-entrance")) {
            double dSq = Math.pow(fp.centerX() - tx, 2.0) + Math.pow(fp.centerZ() - tz, 2.0);
            if (dSq < bestSq) {
               bestSq = dSq;
               int y = world.isChunkLoaded(fp.centerX() >> 4, fp.centerZ() >> 4)
                  ? ConstructionService.naturalGroundY(world, fp.centerX(), fp.centerZ())
                  : fp.baseY();
               best = new Location(world, fp.centerX(), y, fp.centerZ());
            }
         }
      }

      if (best != null) {
         return best;
      }

      int cx = (from.centerChunkX() << 4) + 8;
      int cz = (from.centerChunkZ() << 4) + 8;
      int y = world.isChunkLoaded(from.centerChunkX(), from.centerChunkZ()) ? ConstructionService.naturalGroundY(world, cx, cz) : 64;
      return new Location(world, cx, y, cz);
   }

   private static String pairKey(long a, long b) {
      return Math.min(a, b) + ":" + Math.max(a, b);
   }

   private static final class RoadProject {
      final UUID worldId;
      final String key;
      final Deque<int[]> queue;
      final double dx;
      final double dz;
      final long corridorId;
      final long[] ownerIds;
      int lastY = -1;
      int placed;
      int stallTicks;

      RoadProject(UUID worldId, String key, Deque<int[]> queue, double dx, double dz, long corridorId, long[] ownerIds) {
         this.worldId = worldId;
         this.key = key;
         this.queue = queue;
         this.dx = dx;
         this.dz = dz;
         this.corridorId = corridorId;
         this.ownerIds = ownerIds;
      }
   }
}
