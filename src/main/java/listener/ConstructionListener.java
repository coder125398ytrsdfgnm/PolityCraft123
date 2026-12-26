package dev.politycraft.listener;

import dev.politycraft.service.ConstructionService;
import dev.politycraft.service.JailService;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class ConstructionListener implements Listener {
   private final JavaPlugin plugin;
   private final ConstructionService construction;
   private JailService jail;

   public ConstructionListener(JavaPlugin plugin, ConstructionService construction) {
      this.plugin = plugin;
      this.construction = construction;
   }

   public void setJail(JailService jail) {
      this.jail = jail;
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBlockBreak(BlockBreakEvent event) {
      Block block = event.getBlock();
      if (this.jail == null || !this.jail.onLaborBlockBreak(event.getPlayer(), block)) {
         if (!Tag.CROPS.isTagged(block.getType())) {
            this.construction.queueDamagedBlock(block, this.repairCooldown(), false);
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onExplosion(EntityExplodeEvent event) {
      long cooldown = Math.max(8000L, this.repairCooldown() / 2L);

      for (Block block : event.blockList()) {
         this.construction.queueDamagedBlock(block, cooldown, true);
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBlockExplosion(BlockExplodeEvent event) {
      long cooldown = Math.max(8000L, this.repairCooldown() / 2L);

      for (Block block : event.blockList()) {
         this.construction.queueDamagedBlock(block, cooldown, true);
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBlockBurn(BlockBurnEvent event) {
      this.construction.queueDamagedBlock(event.getBlock(), Math.max(10000L, this.repairCooldown()), false);
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onEntityChangeBlock(EntityChangeBlockEvent event) {
      if (!(event.getEntity() instanceof Player)) {
         Block block = event.getBlock();
         if (!Tag.CROPS.isTagged(block.getType())) {
            if (!block.getType().isAir() && event.getTo().isAir()) {
               this.construction.queueDamagedBlock(block, Math.max(10000L, this.repairCooldown()), false);
            }
         }
      }
   }

   @EventHandler
   public void onChunkLoad(ChunkLoadEvent event) {
      this.construction.inspectChunk(event.getChunk());
   }

   private long repairCooldown() {
      return Math.max(5L, this.plugin.getConfig().getLong("economy.repair-cooldown-seconds", 20L)) * 1000L;
   }
}
