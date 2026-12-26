package dev.politycraft.model;

import java.util.UUID;

public record ChunkPos(UUID worldId, int chunkX, int chunkZ) {
   public long packed() {
      return pack(this.chunkX, this.chunkZ);
   }

   public static long pack(int x, int z) {
      return (long)x << 32 ^ z & 4294967295L;
   }

   public static int unpackX(long packed) {
      return (int)(packed >> 32);
   }

   public static int unpackZ(long packed) {
      return (int)packed;
   }

   public boolean adjacentTo(int otherX, int otherZ) {
      return Math.abs(this.chunkX - otherX) + Math.abs(this.chunkZ - otherZ) == 1;
   }

   public int chebyshevDistance(int otherX, int otherZ) {
      return Math.max(Math.abs(this.chunkX - otherX), Math.abs(this.chunkZ - otherZ));
   }
}
