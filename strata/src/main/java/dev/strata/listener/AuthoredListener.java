package dev.strata.listener;

import dev.strata.StrataPlugin;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;

import java.util.List;

public final class AuthoredListener implements Listener {
    private final StrataPlugin plugin;

    public AuthoredListener(StrataPlugin plugin) {
        this.plugin = plugin;
    }

    private void record(Block b) {
        plugin.authored().record(b.getWorld().getName(), b.getX(), b.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!plugin.strataConfig().respectPlayerBlocks) return;
        record(event.getBlockPlaced());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!plugin.strataConfig().respectPlayerBlocks) return;
        recordMoved(event.getBlocks(), event.getDirection());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!plugin.strataConfig().respectPlayerBlocks) return;
        recordMoved(event.getBlocks(), event.getDirection().getOppositeFace());
    }

    private void recordMoved(List<Block> blocks, BlockFace travel) {
        for (Block b : blocks) {
            record(b);
            record(b.getRelative(travel));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (!plugin.strataConfig().respectPlayerBlocks) return;
        record(event.getBlock().getRelative(event.getBlockFace()));
    }
}
