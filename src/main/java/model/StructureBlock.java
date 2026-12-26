package dev.politycraft.model;

import java.util.UUID;
import org.bukkit.Material;

public record StructureBlock(
   long polityId,
   UUID worldId,
   int x,
   int y,
   int z,
   Material material,
   String blockData,
   StructureKind kind,
   long blueprintId,
   int maxIntegrity,
   boolean breached
) {
   public StructureBlock(long polityId, UUID worldId, int x, int y, int z, Material material) {
      this(polityId, worldId, x, y, z, material, null, StructureKind.BUILDING, 0L, StructureKind.BUILDING.defaultIntegrity(), false);
   }
}
