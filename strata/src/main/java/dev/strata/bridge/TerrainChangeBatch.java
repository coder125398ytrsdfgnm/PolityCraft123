package dev.strata.bridge;

import java.util.List;

/**
 * Summary of one tile pass: which columns changed, in which tile, and how many
 * settlement claim columns were skipped to protect them.
 */
public record TerrainChangeBatch(
        String world,
        int tileChunkX,
        int tileChunkZ,
        int epochs,
        int changedBlocks,
        int protectedClaimColumns,
        List<TerrainChange> columns
) {
}
