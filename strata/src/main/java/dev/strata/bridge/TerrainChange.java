package dev.strata.bridge;

/**
 * One column that erosion changed during a tile pass.
 */
public record TerrainChange(
        int x,
        int z,
        int oldTop,
        int newTop,
        int oldWater,
        int newWater,
        String oldSurface,
        String newSurface,
        int blocks
) {
}
