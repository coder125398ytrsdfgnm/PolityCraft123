package dev.politycraft.model;

import org.bukkit.Material;

public record BlockTask(int x, int y, int z, Material material, String blockData, StructureKind kind, ContainerRole containerRole, SignRole signRole) {
   public BlockTask(int x, int y, int z, Material material) {
      this(x, y, z, material, null, StructureKind.BUILDING, null, null);
   }

   public BlockTask(int x, int y, int z, Material material, StructureKind kind) {
      this(x, y, z, material, null, kind, null, null);
   }

   public BlockTask(int x, int y, int z, Material material, String blockData, StructureKind kind) {
      this(x, y, z, material, blockData, kind, null, null);
   }

   public BlockTask(int x, int y, int z, Material material, String blockData, StructureKind kind, ContainerRole containerRole) {
      this(x, y, z, material, blockData, kind, containerRole, null);
   }
}
