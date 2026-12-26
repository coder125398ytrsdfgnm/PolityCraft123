package dev.politycraft.model;

import java.util.UUID;

public record PolityContainer(UUID worldId, int x, int y, int z, long polityId, ContainerRole role) {
   public String key() {
      return this.worldId + ":" + this.x + ":" + this.y + ":" + this.z;
   }
}
