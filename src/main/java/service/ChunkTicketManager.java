package dev.politycraft.service;

import dev.politycraft.model.ChunkPos;
import dev.politycraft.model.Polity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;

public final class ChunkTicketManager {
   private final JavaPlugin plugin;
   private final PolityRegistry registry;
   private final RelationsLedger relations;
   private final Map<Long, Long> lastVisitedAt = new HashMap<>();
   private final Set<Long> activePolityIds = new HashSet<>();
   private final Map<ChunkPos, Integer> ticketRefs = new HashMap<>();
   private final Map<Long, Set<ChunkPos>> polityTickets = new HashMap<>();
   private final Map<Long, Set<ChunkPos>> routeTickets = new HashMap<>();

   public ChunkTicketManager(JavaPlugin plugin, PolityRegistry registry, RelationsLedger relations) {
      this.plugin = plugin;
      this.registry = registry;
      this.relations = relations;
   }

   public boolean isEnabled() {
      return this.plugin.getConfig().getBoolean("chunk-tickets.enabled", true);
   }

   public void recordVisit(long polityId) {
      this.lastVisitedAt.put(polityId, System.currentTimeMillis());
   }

   public synchronized void rebalance() {
      if (!this.isEnabled()) {
         this.releaseAll();
      } else {
         int maxActive = Math.max(1, this.plugin.getConfig().getInt("chunk-tickets.max-active-polities", 8));
         int ticketRadius = Math.max(1, Math.min(4, this.plugin.getConfig().getInt("chunk-tickets.ticket-radius-chunks", 2)));
         long recentWindow = Math.max(60L, this.plugin.getConfig().getLong("chunk-tickets.recent-visit-seconds", 1800L)) * 1000L;
         long now = System.currentTimeMillis();
         List<Polity> ranked = new ArrayList<>(this.registry.all());
         ranked.sort(Comparator.<Polity>comparingInt(p -> this.priorityScore(p, now, recentWindow)).reversed());
         Set<Long> desired = new HashSet<>();

         for (Polity polity : ranked) {
            if (desired.size() >= maxActive) {
               break;
            }

            if (this.plugin.getServer().getWorld(polity.worldId()) != null) {
               desired.add(polity.id());
            }
         }

         for (Long oldId : new HashSet<>(this.activePolityIds)) {
            if (!desired.contains(oldId)) {
               this.releasePolity(oldId);
            }
         }

         for (Long id : desired) {
            this.registry.byId(id).ifPresent(polity -> this.ensurePolityTickets(polity, ticketRadius));
         }
      }
   }

   private int priorityScore(Polity polity, long now, long recentWindow) {
      int score = 0;
      boolean atWar = this.relations.all().stream().anyMatch(r -> r.atWar() && (r.firstPolityId() == polity.id() || r.secondPolityId() == polity.id()));
      if (atWar) {
         score += 1000;
      }

      World world = this.plugin.getServer().getWorld(polity.worldId());
      if (world != null) {
         Location spawn = world.getSpawnLocation();
         int dx = (spawn.getBlockX() >> 4) - polity.centerChunkX();
         int dz = (spawn.getBlockZ() >> 4) - polity.centerChunkZ();
         if (dx * dx + dz * dz <= 256) {
            score += 500;
         }
      }

      long visited = this.lastVisitedAt.getOrDefault(polity.id(), 0L);
      if (visited > 0L && now - visited <= recentWindow) {
         score += 300;
      }

      score += polity.tier().level() * 40;
      return score + Math.min(100, this.registry.chunkCount(polity.id()));
   }

   public synchronized void ensurePolityTickets(Polity polity, int radius) {
      if (this.isEnabled()) {
         World world = this.plugin.getServer().getWorld(polity.worldId());
         if (world != null) {
            int square = (2 * radius + 1) * (2 * radius + 1);
            int maxTickets = Math.max(square, this.plugin.getConfig().getInt("chunk-tickets.max-tickets-per-polity", square));
            List<ChunkPos> wanted = new ArrayList<>();

            for (int dx = -radius; dx <= radius; dx++) {
               for (int dz = -radius; dz <= radius; dz++) {
                  wanted.add(new ChunkPos(polity.worldId(), polity.centerChunkX() + dx, polity.centerChunkZ() + dz));
               }
            }

            for (long packed : this.registry.chunksOf(polity.id())) {
               int cx = ChunkPos.unpackX(packed);
               int cz = ChunkPos.unpackZ(packed);
               if (Math.abs(cx - polity.centerChunkX()) <= radius + 1 && Math.abs(cz - polity.centerChunkZ()) <= radius + 1) {
                  wanted.add(new ChunkPos(polity.worldId(), cx, cz));
               }
            }

            wanted.sort(Comparator.comparingInt(pos -> Math.max(
               Math.abs(pos.chunkX() - polity.centerChunkX()), Math.abs(pos.chunkZ() - polity.centerChunkZ())
            )));
            Set<ChunkPos> desired = new HashSet<>();

            for (ChunkPos pos : wanted) {
               if (desired.size() >= maxTickets) {
                  break;
               }

               desired.add(pos);
            }

            Set<ChunkPos> current = this.polityTickets.computeIfAbsent(polity.id(), ignored -> new HashSet<>());

            for (ChunkPos oldPos : new HashSet<>(current)) {
               if (!desired.contains(oldPos)) {
                  this.decrement(oldPos);
                  current.remove(oldPos);
               }
            }

            for (ChunkPos pos : desired) {
               if (current.add(pos)) {
                  this.increment(pos);
               }
            }

            this.activePolityIds.add(polity.id());
         }
      }
   }

   public synchronized void releasePolity(long polityId) {
      Set<ChunkPos> set = this.polityTickets.remove(polityId);
      if (set != null) {
         for (ChunkPos pos : set) {
            this.decrement(pos);
         }
      }

      this.activePolityIds.remove(polityId);
   }

   public synchronized void updateCorridor(long routeId, UUID worldId, int centerChunkX, int centerChunkZ) {
      if (this.isEnabled() && this.plugin.getConfig().getBoolean("chunk-tickets.keep-corridor-loaded", true)) {
         int maxCorridor = Math.max(4, this.plugin.getConfig().getInt("chunk-tickets.max-corridor-tickets", 24));
         Set<ChunkPos> desired = new HashSet<>();

         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               desired.add(new ChunkPos(worldId, centerChunkX + dx, centerChunkZ + dz));
            }
         }

         Set<ChunkPos> current = this.routeTickets.computeIfAbsent(routeId, ignored -> new HashSet<>());

         for (ChunkPos oldPos : new HashSet<>(current)) {
            if (!desired.contains(oldPos)) {
               this.decrement(oldPos);
               current.remove(oldPos);
            }
         }

         for (ChunkPos pos : desired) {
            if (current.size() >= maxCorridor) {
               break;
            }

            if (current.add(pos)) {
               this.increment(pos);
            }
         }
      }
   }

   public synchronized void releaseCorridor(long routeId) {
      Set<ChunkPos> set = this.routeTickets.remove(routeId);
      if (set != null) {
         for (ChunkPos pos : set) {
            this.decrement(pos);
         }
      }
   }

   public synchronized int activePolityCount() {
      return this.activePolityIds.size();
   }

   public synchronized int totalTicketedChunks() {
      return this.ticketRefs.size();
   }

   public synchronized boolean isActive(long polityId) {
      return this.activePolityIds.contains(polityId);
   }

   public synchronized void releaseAll() {
      for (ChunkPos pos : new HashSet<>(this.ticketRefs.keySet())) {
         World world = this.plugin.getServer().getWorld(pos.worldId());
         if (world != null) {
            world.removePluginChunkTicket(pos.chunkX(), pos.chunkZ(), this.plugin);
         }
      }

      this.ticketRefs.clear();
      this.polityTickets.clear();
      this.routeTickets.clear();
      this.activePolityIds.clear();
   }

   private void increment(ChunkPos pos) {
      int next = this.ticketRefs.getOrDefault(pos, 0) + 1;
      this.ticketRefs.put(pos, next);
      if (next == 1) {
         World world = this.plugin.getServer().getWorld(pos.worldId());
         if (world != null) {
            Chunk chunk = world.getChunkAt(pos.chunkX(), pos.chunkZ());
            chunk.addPluginChunkTicket(this.plugin);
         }
      }
   }

   private void decrement(ChunkPos pos) {
      Integer count = this.ticketRefs.get(pos);
      if (count != null) {
         if (count <= 1) {
            this.ticketRefs.remove(pos);
            World world = this.plugin.getServer().getWorld(pos.worldId());
            if (world != null) {
               world.removePluginChunkTicket(pos.chunkX(), pos.chunkZ(), this.plugin);
            }
         } else {
            this.ticketRefs.put(pos, count - 1);
         }
      }
   }
}
