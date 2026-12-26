package dev.strata.service;

import dev.strata.bridge.SettlementClaims;
import dev.strata.bridge.TerrainChange;
import dev.strata.sim.Cat;
import dev.strata.sim.Grid;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class TerrainIO {
    public static final int MARGIN = 1;

    private static final Map<Cat, BlockData> BLOCKS = new EnumMap<>(Cat.class);

    private static BlockData blockData(Cat c) {
        BlockData d = BLOCKS.get(c);
        if (d == null) {
            d = c.block.createBlockData();
            BLOCKS.put(c, d);
        }
        return d;
    }

    private TerrainIO() {
    }

    /**
     * Reads a square block of chunks from the world into a grid. Must be called
     * on the main thread with the chunks loaded.
     */
    public static Grid read(World world, int originChunkX, int originChunkZ, int chunks, AuthoredStore authored,
                            SettlementClaims claims, boolean protectTerritory, boolean protectStructures) {
        int n = chunks * 16;
        Grid g = new Grid(n, originChunkX * 16, originChunkZ * 16, world.getSeaLevel(),
                world.getMinHeight(), world.getMaxHeight());

        ChunkSnapshot[] snaps = new ChunkSnapshot[chunks * chunks];
        for (int cz = 0; cz < chunks; cz++) {
            for (int cx = 0; cx < chunks; cx++) {
                Chunk chunk = world.getChunkAt(originChunkX + cx, originChunkZ + cz);
                snaps[cz * chunks + cx] = chunk.getChunkSnapshot(true, false, false);
            }
        }

        String wname = world.getName();
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int i = z * n + x;
                ChunkSnapshot snap = snaps[(z >> 4) * chunks + (x >> 4)];
                int lx = x & 15;
                int lz = z & 15;

                int top = Integer.MIN_VALUE;
                Cat topCat = Cat.STONE;
                int from = snap.getHighestBlockYAt(lx, lz);
                if (from > g.maxY - 1) from = g.maxY - 1;
                for (int y = from; y >= g.minY; y--) {
                    Material m = snap.getBlockType(lx, y, lz);
                    if (m == Material.AIR || m == Material.CAVE_AIR || m == Material.VOID_AIR
                            || m == Material.WATER || m == Material.LAVA) continue;
                    if (Cat.isVegetation(m)) continue;
                    top = y;
                    topCat = Cat.of(m);
                    break;
                }
                if (top == Integer.MIN_VALUE) {
                    top = g.minY;
                    topCat = Cat.STONE;
                }

                g.top[i] = top;
                g.top0[i] = top;
                g.cat[i] = (byte) topCat.ordinal();
                g.cat0[i] = (byte) topCat.ordinal();

                int base = i * Grid.LAYERS;
                for (int d = 0; d < Grid.LAYERS; d++) {
                    int y = top - d;
                    Cat c;
                    if (y < g.minY) {
                        c = Cat.STONE;
                    } else if (d == 0) {
                        c = topCat;
                    } else {
                        Material m = snap.getBlockType(lx, y, lz);
                        c = Cat.of(m);
                        if (c == Cat.OTHER) c = Cat.STONE;
                    }
                    g.layers[base + d] = (byte) c.ordinal();
                }

                int wy = -1;
                for (int y = top + 1; y < g.maxY; y++) {
                    Material m = snap.getBlockType(lx, y, lz);
                    if (m == Material.WATER) {
                        wy = y;
                        continue;
                    }
                    if (Cat.isVegetation(m)) continue;
                    break;
                }
                g.water[i] = wy;
                g.water0[i] = wy;

                boolean authoredColumn = authored != null && authored.touched(wname, g.originX + x, g.originZ + z);
                boolean claimColumn = claims != null
                        && claims.protectionReason(wname, g.originX + x, g.originZ + z, protectTerritory, protectStructures) != null;
                if (authoredColumn || claimColumn) {
                    g.frozen[i] = true;
                    if (claimColumn && !authoredColumn) g.claimProtected++;
                }
            }
        }
        return g;
    }

    /**
     * Writes the cells in [x0,x1) x [z0,z1) that differ from the original back
     * to the world. Returns the number of block writes.
     */
    public static int apply(World world, Grid g, int x0, int z0, int x1, int z1, List<TerrainChange> changes) {
        BlockData air = Material.AIR.createBlockData();
        BlockData waterData = Material.WATER.createBlockData();
        int writes = 0;
        for (int z = z0; z < z1; z++) {
            for (int x = x0; x < x1; x++) {
                int i = z * g.n + x;
                if (g.top[i] == g.top0[i] && g.cat[i] == g.cat0[i] && g.water[i] == g.water0[i]) continue;

                int wx = g.originX + x;
                int wz = g.originZ + z;
                int top = g.top[i];
                int top0 = g.top0[i];
                int water = g.water[i];
                int water0 = g.water0[i];

                BlockData mat = blockData(Cat.values()[g.cat[i] & 0xff]);
                BlockData topMat = mat;
                if (water >= 0 && Cat.values()[g.cat[i] & 0xff] == Cat.GRASS) {
                    topMat = blockData(Cat.DIRT);
                }

                int colWrites = 0;
                int yMax = Math.max(Math.max(top, top0), Math.max(water, water0));
                for (int y = Math.min(top, top0); y <= yMax; y++) {
                    BlockData want;
                    if (y > top) {
                        want = (water >= 0 && y <= water) ? waterData : air;
                    } else if (y == top) {
                        want = topMat;
                    } else if (y > top0) {
                        want = mat;
                    } else {
                        continue;
                    }
                    Block b = world.getBlockAt(wx, y, wz);
                    if (!b.getBlockData().equals(want)) {
                        b.setBlockData(want, false);
                        colWrites++;
                    }
                }
                // A column that lost ground or was flooded cannot keep anything standing on it:
                // the trunk, cane, grass or plant above the old surface goes with the ground.
                if (top != top0 || water != water0) {
                    for (int y = yMax + 1; y < g.maxY; y++) {
                        Block b = world.getBlockAt(wx, y, wz);
                        if (b.getType().isAir()) break;
                        b.setBlockData(air, false);
                        colWrites++;
                    }
                }
                writes += colWrites;
                if (changes != null) {
                    changes.add(new TerrainChange(wx, wz, top0, top, water0, water,
                            Cat.values()[g.cat0[i] & 0xff].name(), Cat.values()[g.cat[i] & 0xff].name(), colWrites));
                }
            }
        }
        return writes;
    }
}
