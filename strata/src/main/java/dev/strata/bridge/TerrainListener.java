package dev.strata.bridge;

/**
 * Callback for plugins that do not compile against Strata's event class (for
 * example plugins loaded by a separate class loader). Bukkit events also fire:
 * see {@link TerrainChangedEvent}.
 */
@FunctionalInterface
public interface TerrainListener {
    void onTerrainChanged(TerrainChangeBatch batch);
}
