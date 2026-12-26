package dev.politycraft.service;

import dev.politycraft.model.ChunkPos;
import dev.politycraft.model.Polity;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.World;

public final class PolityRegistry {
   private final Map<Long, Polity> byId = new ConcurrentHashMap<>();
   private final Map<UUID, Map<Long, Long>> worldChunks = new ConcurrentHashMap<>();
   private final Map<Long, Set<Long>> polityChunks = new ConcurrentHashMap<>();
   private final Map<Long, Long> capitals = new ConcurrentHashMap<>();

   public synchronized void add(Polity polity) {
      this.byId.put(polity.id(), polity);
      this.polityChunks.computeIfAbsent(polity.id(), ignored -> ConcurrentHashMap.newKeySet());
   }

   public synchronized void replace(Polity polity) {
      this.byId.put(polity.id(), polity);
   }

   public synchronized void loadClaim(UUID worldId, int chunkX, int chunkZ, long polityId, boolean isCapital) {
      long packed = ChunkPos.pack(chunkX, chunkZ);
      Long previous = this.worldChunks.computeIfAbsent(worldId, ignored -> new ConcurrentHashMap<>()).put(packed, polityId);
      if (previous != null && previous != polityId) {
         Set<Long> prevSet = this.polityChunks.get(previous);
         if (prevSet != null) {
            prevSet.remove(packed);
         }
      }

      this.polityChunks.computeIfAbsent(polityId, ignored -> ConcurrentHashMap.newKeySet()).add(packed);
      if (isCapital) {
         this.capitals.put(polityId, packed);
      }
   }

   public synchronized void transferClaim(UUID worldId, int chunkX, int chunkZ, long fromPolityId, long toPolityId) {
      long packed = ChunkPos.pack(chunkX, chunkZ);
      this.worldChunks.computeIfAbsent(worldId, ignored -> new ConcurrentHashMap<>()).put(packed, toPolityId);
      Set<Long> oldSet = this.polityChunks.get(fromPolityId);
      if (oldSet != null) {
         oldSet.remove(packed);
      }

      this.polityChunks.computeIfAbsent(toPolityId, ignored -> ConcurrentHashMap.newKeySet()).add(packed);
   }

   public synchronized boolean releaseClaim(UUID worldId, int chunkX, int chunkZ, long polityId) {
      long packed = ChunkPos.pack(chunkX, chunkZ);
      Map<Long, Long> chunks = this.worldChunks.get(worldId);
      if (chunks == null || !chunks.remove(packed, polityId)) {
         return false;
      }

      Set<Long> owned = this.polityChunks.get(polityId);
      if (owned != null) {
         owned.remove(packed);
      }

      return true;
   }

   public synchronized int releaseClaims(long polityId) {
      Set<Long> owned = this.polityChunks.remove(polityId);
      if (owned == null || owned.isEmpty()) {
         this.capitals.remove(polityId);
         return 0;
      }

      for (Map<Long, Long> chunks : this.worldChunks.values()) {
         chunks.values().removeIf(id -> id == polityId);
      }

      this.capitals.remove(polityId);
      return owned.size();
   }

   public Optional<ChunkPos> reclaimCandidate(Polity reclaimant, java.util.function.LongPredicate ruinedOwner) {
      ChunkPos best = null;
      long bestDist = Long.MAX_VALUE;
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

      for (ChunkPos border : this.borderChunksOf(reclaimant)) {
         for (int[] d : dirs) {
            int nx = border.chunkX() + d[0];
            int nz = border.chunkZ() + d[1];
            Optional<Polity> owner = this.ownerOfChunk(reclaimant.worldId(), nx, nz);
            if (owner.isEmpty()) {
               continue;
            }

            Polity neighbour = owner.get();
            if (neighbour.id() == reclaimant.id() || !ruinedOwner.test(neighbour.id()) || this.isCapital(neighbour.id(), nx, nz)) {
               continue;
            }

            long dx = (long)nx - reclaimant.centerChunkX();
            long dz = (long)nz - reclaimant.centerChunkZ();
            long dist = dx * dx + dz * dz;
            if (dist < bestDist) {
               bestDist = dist;
               best = new ChunkPos(reclaimant.worldId(), nx, nz);
            }
         }
      }

      return Optional.ofNullable(best);
   }

   public Optional<Polity> byId(long id) {
      return Optional.ofNullable(this.byId.get(id));
   }

   public Optional<Polity> named(String name) {
      return this.byId.values().stream().filter(polity -> polity.name().equalsIgnoreCase(name)).findFirst();
   }

   public Optional<Polity> ownerOfChunk(UUID worldId, int chunkX, int chunkZ) {
      Map<Long, Long> chunks = this.worldChunks.get(worldId);
      if (chunks == null) {
         return Optional.empty();
      }

      Long id = chunks.get(ChunkPos.pack(chunkX, chunkZ));
      return id == null ? Optional.empty() : this.byId(id);
   }

   public boolean isClaimed(UUID worldId, int chunkX, int chunkZ) {
      Map<Long, Long> chunks = this.worldChunks.get(worldId);
      return chunks != null && chunks.containsKey(ChunkPos.pack(chunkX, chunkZ));
   }

   public boolean claims(long polityId, UUID worldId, int chunkX, int chunkZ) {
      Map<Long, Long> chunks = this.worldChunks.get(worldId);
      if (chunks == null) {
         return false;
      }

      Long id = chunks.get(ChunkPos.pack(chunkX, chunkZ));
      return id != null && id == polityId;
   }

   public boolean isCapital(long polityId, int chunkX, int chunkZ) {
      Long capital = this.capitals.get(polityId);
      return capital != null && capital == ChunkPos.pack(chunkX, chunkZ);
   }

   public Set<Long> chunksOf(long polityId) {
      Set<Long> set = this.polityChunks.get(polityId);
      return set == null ? Collections.emptySet() : Set.copyOf(set);
   }

   public int chunkCount(long polityId) {
      Set<Long> set = this.polityChunks.get(polityId);
      return set == null ? 0 : set.size();
   }

   public List<ChunkPos> borderChunksOf(Polity polity) {
      List<ChunkPos> borders = new ArrayList<>();
      Set<Long> owned = this.chunksOf(polity.id());
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

      for (long packed : owned) {
         int cx = ChunkPos.unpackX(packed);
         int cz = ChunkPos.unpackZ(packed);
         boolean border = false;

         for (int[] d : dirs) {
            if (!owned.contains(ChunkPos.pack(cx + d[0], cz + d[1]))) {
               border = true;
               break;
            }
         }

         if (border) {
            borders.add(new ChunkPos(polity.worldId(), cx, cz));
         }
      }

      return borders;
   }

   public List<ChunkPos> expansionCandidates(Polity polity, int maxRadius) {
      Set<Long> owned = this.chunksOf(polity.id());
      Set<Long> seen = new HashSet<>();
      List<ChunkPos> candidates = new ArrayList<>();
      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

      for (long packed : owned) {
         int cx = ChunkPos.unpackX(packed);
         int cz = ChunkPos.unpackZ(packed);

         for (int[] d : dirs) {
            int nx = cx + d[0];
            int nz = cz + d[1];
            int dist = Math.max(Math.abs(nx - polity.centerChunkX()), Math.abs(nz - polity.centerChunkZ()));
            if (dist <= maxRadius) {
               long np = ChunkPos.pack(nx, nz);
               if (!owned.contains(np) && seen.add(np) && !this.isClaimed(polity.worldId(), nx, nz)) {
                  candidates.add(new ChunkPos(polity.worldId(), nx, nz));
               }
            }
         }
      }

      candidates.sort(Comparator.comparingInt(pos -> {
         int dx = pos.chunkX() - polity.centerChunkX();
         int dz = pos.chunkZ() - polity.centerChunkZ();
         return dx * dx + dz * dz;
      }));
      return candidates;
   }

   public Optional<ChunkPos> findAnnexCandidate(Polity defender, Polity attacker) {
      if (!defender.worldId().equals(attacker.worldId())) {
         return Optional.empty();
      }

      List<ChunkPos> borders = this.borderChunksOf(defender);
      return borders.stream().filter(pos -> !this.isCapital(defender.id(), pos.chunkX(), pos.chunkZ())).min(Comparator.comparingLong(pos -> {
         long dx = (long)pos.chunkX() - attacker.centerChunkX();
         long dz = (long)pos.chunkZ() - attacker.centerChunkZ();
         return dx * dx + dz * dz;
      }));
   }

   public Optional<Polity> at(Location location) {
      return location != null && location.getWorld() != null
         ? this.ownerOfChunk(location.getWorld().getUID(), location.getBlockX() >> 4, location.getBlockZ() >> 4)
         : Optional.empty();
   }

   public Optional<Polity> near(Location location, int bufferBlocks) {
      if (location != null && location.getWorld() != null) {
         World world = location.getWorld();
         Optional<Polity> exact = this.at(location);
         if (exact.isPresent()) {
            return exact;
         }

         int chunkRadius = Math.max(1, bufferBlocks + 15 >> 4);
         int baseX = location.getBlockX() >> 4;
         int baseZ = location.getBlockZ() >> 4;
         Polity nearest = null;
         double bestDist = bufferBlocks + 0.001;

         for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
               Optional<Polity> candidate = this.ownerOfChunk(world.getUID(), baseX + dx, baseZ + dz);
               if (!candidate.isEmpty()) {
                  int minX = baseX + dx << 4;
                  int maxX = minX + 15;
                  int minZ = baseZ + dz << 4;
                  int maxZ = minZ + 15;
                  double distX = Math.max(Math.max(minX - location.getX(), 0.0), location.getX() - maxX);
                  double distZ = Math.max(Math.max(minZ - location.getZ(), 0.0), location.getZ() - maxZ);
                  double dist = Math.hypot(distX, distZ);
                  if (dist < bestDist) {
                     bestDist = dist;
                     nearest = candidate.get();
                  }
               }
            }
         }

         return Optional.ofNullable(nearest);
      } else {
         return Optional.empty();
      }
   }

   public Collection<Polity> all() {
      return List.copyOf(this.byId.values());
   }

   public Set<String> existingHeraldrySignatures(UUID worldId) {
      Set<String> signatures = new HashSet<>();

      for (Polity polity : this.byId.values()) {
         if (polity.worldId().equals(worldId)) {
            signatures.add(polity.heraldry().signature());
         }
      }

      return signatures;
   }

   public boolean touchesWorld(UUID worldId, int chunkX, int chunkZ, int gapChunks) {
      for (int dx = -gapChunks; dx <= gapChunks; dx++) {
         for (int dz = -gapChunks; dz <= gapChunks; dz++) {
            if (this.isClaimed(worldId, chunkX + dx, chunkZ + dz)) {
               return true;
            }
         }
      }

      return false;
   }
}
