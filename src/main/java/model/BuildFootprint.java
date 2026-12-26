package dev.politycraft.model;

import java.util.UUID;

public record BuildFootprint(
   long id, long polityId, UUID worldId, String blueprint, int minX, int minZ, int maxX, int maxZ, int baseY, boolean completed, int tier
) {
   public BuildFootprint(long id, long polityId, UUID worldId, String blueprint, int minX, int minZ, int maxX, int maxZ, int baseY, boolean completed) {
      this(id, polityId, worldId, blueprint, minX, minZ, maxX, maxZ, baseY, completed, 1);
   }

   public boolean overlaps(int oMinX, int oMinZ, int oMaxX, int oMaxZ, int padding) {
      return oMinX <= this.maxX + padding && oMaxX >= this.minX - padding && oMinZ <= this.maxZ + padding && oMaxZ >= this.minZ - padding;
   }

   public boolean containsXZ(int x, int z, int padding) {
      return x >= this.minX - padding && x <= this.maxX + padding && z >= this.minZ - padding && z <= this.maxZ + padding;
   }

   public BuildFootprint withTier(int nextTier) {
      return new BuildFootprint(
         this.id, this.polityId, this.worldId, this.blueprint, this.minX, this.minZ, this.maxX, this.maxZ, this.baseY, this.completed, nextTier
      );
   }

   public int centerX() {
      return (this.minX + this.maxX) / 2;
   }

   public int centerZ() {
      return (this.minZ + this.maxZ) / 2;
   }
}
