package dev.politycraft.model;

import java.util.UUID;
import org.bukkit.Material;

public record RepairEntry(
   UUID worldId, int x, int y, int z, long polityId, Material material, String blockData, StructureKind kind, long damagedAt, long cooldownUntil, int priority
) {
   public String key() {
      return this.worldId + ":" + this.x + ":" + this.y + ":" + this.z;
   }
}
