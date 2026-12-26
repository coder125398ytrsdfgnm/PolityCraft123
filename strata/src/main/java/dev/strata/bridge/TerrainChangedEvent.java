package dev.strata.bridge;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired on the main thread after Strata writes an eroded tile back to the world.
 * Listeners receive the per-column changes so other plugins can react (repairs,
 * records, effects) instead of Strata editing blocks silently.
 */
public final class TerrainChangedEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final TerrainChangeBatch batch;

    public TerrainChangedEvent(TerrainChangeBatch batch) {
        this.batch = batch;
    }

    public TerrainChangeBatch batch() {
        return batch;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
