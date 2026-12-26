package dev.politycraft.bridge;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.ChunkPos;
import dev.politycraft.model.Polity;
import dev.politycraft.model.StructureBlock;
import dev.politycraft.model.StructureKind;
import dev.politycraft.service.BlueprintPlanner;
import dev.politycraft.service.ConstructionService;
import dev.politycraft.service.PolityRegistry;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Two-way bridge with the Strata geology plugin.
 *
 * PolityCraft -> Strata: publishes every settlement's claimed chunks (T),
 * structure footprints (S) and farmland footprints (F) so Strata keeps erosion
 * off them.
 *
 * Strata -> PolityCraft: registers a terrain listener (through a reflection
 * proxy, so the two plugins stay independent jars). When erosion changes a
 * column inside a settlement, PolityCraft records an EROSION_STRUCK event for
 * the chronicle and queues repairs for any registered structure blocks that
 * were removed.
 */
public final class StrataBridge {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final ConstructionService construction;
   private final long repairCooldownMillis;
   private Object strata;
   private Method publishClaimsMethod;
   private int publishTaskId = -1;
   private volatile boolean hooked;
   private volatile boolean listenerRegistered;
   private volatile String lastPublished = "never";
   private volatile int lastClaimLines;
   private volatile String lastStrike = "none";
   private volatile String hookError = "none";
   private final AtomicLong strikes = new AtomicLong();
   private final AtomicLong repairsQueued = new AtomicLong();

   public StrataBridge(JavaPlugin plugin, PolityStore store, PolityRegistry registry, ConstructionService construction) {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.construction = construction;
      this.repairCooldownMillis = Math.max(5L, plugin.getConfig().getLong("bridge.erosion-repair-cooldown-seconds", 20L)) * 1000L;
   }

   public void start() {
      if (this.hooked) {
         return;
      }

      if (!this.plugin.getConfig().getBoolean("bridge.enabled", true)) {
         this.plugin.getLogger().info("[Bridge] disabled by config.");
         return;
      }

      Plugin strataPlugin = Bukkit.getPluginManager().getPlugin("Strata");
      if (strataPlugin == null || !strataPlugin.isEnabled()) {
         this.plugin.getLogger().info("[Bridge] Strata not enabled; terrain bridge idle.");
         return;
      }

      try {
         ClassLoader loader = strataPlugin.getClass().getClassLoader();
         Class<?> listenerClass = Class.forName("dev.strata.bridge.TerrainListener", true, loader);
         Object listener = Proxy.newProxyInstance(loader, new Class<?>[]{listenerClass}, (proxy, method, args) -> {
            if ("onTerrainChanged".equals(method.getName()) && args != null && args.length == 1) {
               this.onTerrainBatch(args[0]);
            }

            return null;
         });
         strataPlugin.getClass().getMethod("addTerrainListener", String.class, listenerClass).invoke(strataPlugin, "PolityCraft", listener);
         this.strata = strataPlugin;
         this.listenerRegistered = true;
         this.publishClaimsMethod = strataPlugin.getClass().getMethod("publishClaims", String.class, String.class);
         this.hooked = true;
         this.hookError = "none";
         this.publishClaims();
         long interval = Math.max(20L, this.plugin.getConfig().getLong("bridge.publish-interval-ticks", 200L));
         this.publishTaskId = Bukkit.getScheduler().runTaskTimer(this.plugin, this::publishClaims, interval, interval).getTaskId();
         this.plugin.getLogger().info("[Bridge] Strata hooked: settlement claims published, terrain listener registered.");
      } catch (Throwable t) {
         this.hooked = false;
         this.hookError = String.valueOf(t);
         this.plugin.getLogger().warning("[Bridge] Could not hook Strata: " + t);
      }
   }

   public void stop() {
      if (this.publishTaskId >= 0) {
         Bukkit.getScheduler().cancelTask(this.publishTaskId);
         this.publishTaskId = -1;
      }

      if (this.listenerRegistered && this.strata != null) {
         try {
            this.strata.getClass().getMethod("removeTerrainListener", String.class).invoke(this.strata, "PolityCraft");
         } catch (Throwable ignored) {
         }
      }

      this.listenerRegistered = false;
      this.strata = null;
      this.publishClaimsMethod = null;
      this.hooked = false;
   }

   public boolean hooked() {
      return this.hooked;
   }

   public String status() {
      if (!this.hooked) {
         String reason = "none".equals(this.hookError) ? "Strata not enabled" : "hook failed: " + this.hookError;
         return "hooked=false (" + reason + ") strikes=" + this.strikes.get() + " repairsQueued=" + this.repairsQueued.get();
      }

      return "hooked=true claims=[" + this.lastPublished + "] publishLines=" + this.lastClaimLines
         + " erosionStrikes=" + this.strikes.get() + " repairsQueued=" + this.repairsQueued.get() + " lastStrike=" + this.lastStrike;
   }

   public void publishClaims() {
      if (!this.hooked || this.strata == null || this.publishClaimsMethod == null) {
         return;
      }

      StringBuilder payload = new StringBuilder();
      int territory = 0;
      int boxes = 0;

      for (Polity polity : this.registry.all()) {
         World world = Bukkit.getWorld(polity.worldId());
         if (world == null) {
            continue;
         }

         String worldName = world.getName();

         for (long packed : this.registry.chunksOf(polity.id())) {
            payload.append("T ").append(worldName).append(' ')
               .append(ChunkPos.unpackX(packed)).append(' ').append(ChunkPos.unpackZ(packed))
               .append(' ').append(polity.id()).append(' ').append(token(polity.name())).append('\n');
            territory++;
         }

         for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
            World fpWorld = Bukkit.getWorld(fp.worldId());
            if (fpWorld == null) {
               continue;
            }

            char kind = claimKind(fp.blueprint());
            payload.append(kind).append(' ').append(fpWorld.getName()).append(' ')
               .append(fp.minX() - 1).append(' ').append(fp.minZ() - 1).append(' ')
               .append(fp.maxX() + 1).append(' ').append(fp.maxZ() + 1).append(' ')
               .append(polity.id()).append(' ').append(token(fp.blueprint() + "#" + fp.id())).append('\n');
            boxes++;
         }
      }

      try {
         this.publishClaimsMethod.invoke(this.strata, "PolityCraft", payload.toString());
         this.lastClaimLines = territory + boxes;
         this.lastPublished = territory + " chunks, " + boxes + " boxes";
      } catch (Throwable t) {
         this.plugin.getLogger().warning("[Bridge] publishClaims failed: " + t);
      }
   }

   private void onTerrainBatch(Object batch) {
      if (!Bukkit.isPrimaryThread()) {
         Bukkit.getScheduler().runTask(this.plugin, () -> this.onTerrainBatch(batch));
         return;
      }

      try {
         Class<?> type = batch.getClass();
         String worldName = (String)type.getMethod("world").invoke(batch);
         int tileCx = (Integer)type.getMethod("tileChunkX").invoke(batch);
         int tileCz = (Integer)type.getMethod("tileChunkZ").invoke(batch);
         int protectedColumns = (Integer)type.getMethod("protectedClaimColumns").invoke(batch);
         List<?> columns = (List<?>)type.getMethod("columns").invoke(batch);
         this.handleColumns(worldName, tileCx, tileCz, protectedColumns, columns);
      } catch (Throwable t) {
         this.plugin.getLogger().warning("[Bridge] terrain batch handling failed: " + t);
      }
   }

   private void handleColumns(String worldName, int tileCx, int tileCz, int protectedColumns, List<?> columns) throws ReflectiveOperationException {
      if (protectedColumns > 0) {
         this.plugin.getLogger().info("[Bridge] Strata left " + protectedColumns + " protected settlement columns untouched in tile "
            + tileCx + "," + tileCz + " (" + worldName + ")");
      }

      World world = Bukkit.getWorld(worldName);
      if (world == null || columns == null || columns.isEmpty()) {
         return;
      }

      Map<Long, Integer> columnsByPolity = new LinkedHashMap<>();
      Map<Long, Integer> repairsByPolity = new LinkedHashMap<>();

      for (Object column : columns) {
         Class<?> type = column.getClass();
         int x = (Integer)type.getMethod("x").invoke(column);
         int z = (Integer)type.getMethod("z").invoke(column);
         int oldTop = (Integer)type.getMethod("oldTop").invoke(column);
         int newTop = (Integer)type.getMethod("newTop").invoke(column);
         Optional<Polity> owner = this.registry.ownerOfChunk(world.getUID(), x >> 4, z >> 4);
         if (owner.isEmpty()) {
            continue;
         }

         long polityId = owner.get().id();
         columnsByPolity.merge(polityId, 1, Integer::sum);
         if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            continue;
         }

         int low = Math.min(oldTop, newTop);
         int high = Math.max(oldTop, newTop);

         for (int y = low; y <= high; y++) {
            try {
               StructureBlock structure = this.store.structureBlock(world.getUID(), x, y, z);
               if (structure != null && world.getBlockAt(x, y, z).getType() != structure.material()) {
                  this.construction.queueRepair(new Location(world, x, y, z), this.repairCooldownMillis);
                  repairsByPolity.merge(polityId, 1, Integer::sum);
               }
            } catch (SQLException exception) {
               this.plugin.getLogger().warning("[Bridge] structure lookup failed: " + exception.getMessage());
            }
         }
      }

      for (Map.Entry<Long, Integer> entry : columnsByPolity.entrySet()) {
         long polityId = entry.getKey();
         int cols = entry.getValue();
         int repairs = repairsByPolity.getOrDefault(polityId, 0);
         Polity polity = this.registry.byId(polityId).orElse(null);
         String label = polity == null ? "#" + polityId : polity.name() + " #" + polityId;
         String payload = "Strata eroded " + cols + " columns in tile " + tileCx + "," + tileCz
            + (repairs > 0 ? " (" + repairs + " repairs queued)" : "");
         this.store.logEvent(polityId, "EROSION_STRUCK", payload);
         if (repairs > 0) {
            this.store.logEvent(polityId, "EROSION_REPAIR_QUEUED", repairs + " block repairs queued in tile " + tileCx + "," + tileCz);
            this.repairsQueued.addAndGet(repairs);
         }

         this.strikes.incrementAndGet();
         this.lastStrike = label + " tile " + tileCx + "," + tileCz + " columns=" + cols + " repairs=" + repairs;
         this.plugin.getLogger().info("[Bridge] EROSION_STRUCK " + label + ": " + payload);
      }
   }

   static char claimKind(String blueprint) {
      return blueprint != null && BlueprintPlanner.kindOf(blueprint) == StructureKind.FARM ? 'F' : 'S';
   }

   static String token(String value) {
      if (value == null || value.isBlank()) {
         return "unknown";
      }

      return value.trim().replaceAll("\\s+", "_");
   }
}
