package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Polity;
import dev.politycraft.model.StructureBlock;
import dev.politycraft.model.StructureKind;
import java.sql.SQLException;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Banner;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;

public final class HeraldryService {
   private final JavaPlugin plugin;
   private final PolityStore store;

   public HeraldryService(JavaPlugin plugin, PolityStore store) {
      this.plugin = plugin;
      this.store = store;
   }

   public boolean applyBannerBlock(Block block, Polity polity) {
      Material bannerMat = polity.heraldry().bannerMaterial();
      block.setType(bannerMat, false);
      if (block.getState() instanceof Banner banner) {
         banner.setPatterns(polity.heraldry().resolvePatterns());
         return banner.update(true, false);
      } else {
         return false;
      }
   }

   public void recolorStandards(Polity polity) {
      try {
         for (StructureBlock structure : this.store.loadStructures(polity.id())) {
            if (structure.material().name().endsWith("_BANNER")) {
               World world = this.plugin.getServer().getWorld(structure.worldId());
               if (world != null) {
                  int chunkX = structure.x() >> 4;
                  int chunkZ = structure.z() >> 4;
                  if (!world.isChunkLoaded(chunkX, chunkZ)) {
                     world.getChunkAt(chunkX, chunkZ).load(true);
                  }

                  Block block = world.getBlockAt(structure.x(), structure.y(), structure.z());
                  if (block.getState() instanceof Banner && this.applyBannerBlock(block, polity)) {
                     this.registerBanner(polity.id(), structure, polity.heraldry().bannerMaterial());
                  }
               }
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().severe("Could not recolor banners for " + polity.name() + ": " + exception.getMessage());
      }
   }

   private void registerBanner(long polityId, StructureBlock structure, Material material) throws SQLException {
      this.store
         .registerStructureBlock(
            new StructureBlock(
               polityId,
               structure.worldId(),
               structure.x(),
               structure.y(),
               structure.z(),
               material,
               structure.blockData(),
               StructureKind.BANNER,
               structure.blueprintId(),
               structure.maxIntegrity(),
               structure.breached()
            )
         );
   }

   public void recolorBannersInChunk(UUID worldId, int chunkX, int chunkZ, Polity newOwner) {
      World world = this.plugin.getServer().getWorld(worldId);
      if (world != null && world.isChunkLoaded(chunkX, chunkZ)) {
         try {
            for (StructureBlock structure : this.store.structuresInChunk(worldId, chunkX, chunkZ)) {
               if (structure.material().name().endsWith("_BANNER")) {
                  Block block = world.getBlockAt(structure.x(), structure.y(), structure.z());
                  if (block.getState() instanceof Banner && this.applyBannerBlock(block, newOwner)) {
                     this.registerBanner(newOwner.id(), structure, newOwner.heraldry().bannerMaterial());
                  }
               }
            }
         } catch (SQLException exception) {
            this.plugin.getLogger().severe("Could not swap banners in chunk " + chunkX + "," + chunkZ + ": " + exception.getMessage());
         }
      }
   }
}
