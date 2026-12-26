package dev.politycraft.model;

import java.util.UUID;

public record HomeRecord(
   long id,
   long polityId,
   UUID worldId,
   int minX,
   int minZ,
   int maxX,
   int maxZ,
   int baseY,
   int doorX,
   int doorY,
   int doorZ,
   int bedX,
   int bedY,
   int bedZ,
   UUID ownerId,
   boolean vanilla
) {
   public boolean containsXZ(int x, int z, int padding) {
      return x >= this.minX - padding && x <= this.maxX + padding && z >= this.minZ - padding && z <= this.maxZ + padding;
   }

   public boolean containsXYZ(int x, int y, int z) {
      return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ && y >= this.baseY - 1 && y <= this.baseY + 5;
   }

   public boolean blocksDoorway(int oMinX, int oMinZ, int oMaxX, int oMaxZ) {
      return oMinX <= this.doorX + 2 && oMaxX >= this.doorX - 2 && oMinZ <= this.doorZ + 2 && oMaxZ >= this.doorZ - 2;
   }

   public HomeRecord withOwner(UUID newOwner) {
      return new HomeRecord(
         this.id,
         this.polityId,
         this.worldId,
         this.minX,
         this.minZ,
         this.maxX,
         this.maxZ,
         this.baseY,
         this.doorX,
         this.doorY,
         this.doorZ,
         this.bedX,
         this.bedY,
         this.bedZ,
         newOwner,
         this.vanilla
      );
   }

   public int centerX() {
      return (this.minX + this.maxX) / 2;
   }

   public int centerZ() {
      return (this.minZ + this.maxZ) / 2;
   }
}
