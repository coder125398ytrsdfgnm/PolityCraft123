package dev.politycraft.model;

import java.util.UUID;

public record PolitySign(UUID worldId, int x, int y, int z, long polityId, SignRole role, String label) {
   public String key() {
      return this.worldId + ":" + this.x + ":" + this.y + ":" + this.z;
   }
}
