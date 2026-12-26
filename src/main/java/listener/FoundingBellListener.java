package dev.politycraft.listener;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;

public final class FoundingBellListener implements Listener {
   @EventHandler(ignoreCancelled = true)
   public void onBellPlace(BlockPlaceEvent event) {
      if (event.getBlockPlaced().getType() != Material.BELL) {
         return;
      }

      Player player = event.getPlayer();
      if (player.isOp()) {
         return;
      }

      event.setCancelled(true);
      player.sendMessage("Only an operator can place a village bell.");
   }
}
