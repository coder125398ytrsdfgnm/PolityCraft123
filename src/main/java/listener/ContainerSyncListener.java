package dev.politycraft.listener;

import dev.politycraft.model.Polity;
import dev.politycraft.model.PolityContainer;
import dev.politycraft.service.PolityRegistry;
import dev.politycraft.service.SignBoardService;
import dev.politycraft.service.StorageService;
import java.sql.SQLException;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.World;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class ContainerSyncListener implements Listener {
   private final JavaPlugin plugin;
   private final PolityRegistry registry;
   private final StorageService storage;
   private final SignBoardService signBoard;

   public ContainerSyncListener(JavaPlugin plugin, PolityRegistry registry, StorageService storage, SignBoardService signBoard) {
      this.plugin = plugin;
      this.registry = registry;
      this.storage = storage;
      this.signBoard = signBoard;
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onContainerBreak(BlockBreakEvent event) {
      this.forgetBlock(event.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onEntityExplode(EntityExplodeEvent event) {
      this.forgetContainers(event.blockList());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBlockExplode(BlockExplodeEvent event) {
      this.forgetContainers(event.blockList());
   }

   private void forgetContainers(List<Block> blocks) {
      for (Block block : blocks) {
         this.forgetBlock(block);
      }
   }

   private void forgetBlock(Block block) {
      if (Tag.ALL_SIGNS.isTagged(block.getType())) {
         this.signBoard.unregister(block.getLocation());
      } else {
         this.forgetContainer(block);
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onPistonExtend(BlockPistonExtendEvent event) {
      this.forgetContainers(event.getBlocks());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onPistonRetract(BlockPistonRetractEvent event) {
      this.forgetContainers(event.getBlocks());
   }

   public void sweepOrphans() {
      for (Polity polity : this.registry.all()) {
         for (PolityContainer container : this.storage.containersOf(polity.id())) {
            World world = this.plugin.getServer().getWorld(container.worldId());
            if (world != null && world.isChunkLoaded(container.x() >> 4, container.z() >> 4)) {
               Block block = world.getBlockAt(container.x(), container.y(), container.z());
               if (!(block.getState(false) instanceof Container)) {
                  try {
                     this.storage.unregister(block.getLocation());
                  } catch (SQLException exception) {
                     this.plugin.getLogger().warning("Could not unregister stale container: " + exception.getMessage());
                  }
               }
            }
         }
      }
   }

   private void forgetContainer(Block block) {
      PolityContainer container = this.storage.at(block.getLocation()).orElse(null);
      if (container != null) {
         Polity polity = this.registry.byId(container.polityId()).orElse(null);
         if (polity != null && block.getState(false) instanceof Container c) {
            for (ItemStack item : c.getInventory().getContents()) {
               this.storage.deductLooted(polity, item);
            }
         }

         try {
            this.storage.unregister(block.getLocation());
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Could not unregister broken container: " + exception.getMessage());
         }
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onHopperDrain(InventoryMoveItemEvent event) {
      Location loc = event.getSource().getLocation();
      if (loc != null) {
         if (this.storage.at(loc).isPresent()) {
            event.setCancelled(true);
         }
      }
   }
}
