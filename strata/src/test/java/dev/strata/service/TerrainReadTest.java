package dev.strata.service;

import dev.strata.bridge.SettlementClaims;
import dev.strata.sim.Cat;
import dev.strata.sim.Grid;
import net.kyori.adventure.key.Key;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reads a synthetic world through TerrainIO and checks what it extracts and how much it looks up. */
class TerrainReadTest {
    private static final int MIN_Y = -64;
    private static final int MAX_Y = 320;
    private static final int SEA = 63;

    static final class FakeSnapshot implements ChunkSnapshot {
        final int cx;
        final int cz;
        final Material[] blocks = new Material[16 * 16 * (MAX_Y - MIN_Y)];
        final int[] heights = new int[16 * 16];
        int blockLookups;
        int heightLookups;
        boolean requestedHeightmap;

        FakeSnapshot(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
            java.util.Arrays.fill(blocks, Material.AIR);
            java.util.Arrays.fill(heights, MIN_Y);
        }

        void set(int x, int y, int z, Material m) {
            if (y < MIN_Y || y >= MAX_Y) return;
            blocks[idx(x, y, z)] = m;
            int h = heights[x + z * 16];
            if (y > h) heights[x + z * 16] = y;
        }

        /** Fill a column from MIN_Y up to and including top with the first material, then the second above it. */
        void column(int x, int z, int top, Material ground, Material fill, int fillTo) {
            for (int y = MIN_Y; y <= top; y++) set(x, y, z, ground);
            for (int y = top + 1; y <= fillTo; y++) set(x, y, z, fill);
        }

        private int idx(int x, int y, int z) {
            return ((y - MIN_Y) * 16 + z) * 16 + x;
        }

        @Override
        public Material getBlockType(int x, int y, int z) {
            blockLookups++;
            if (y < MIN_Y || y >= MAX_Y) return Material.AIR;
            return blocks[idx(x, y, z)];
        }

        @Override
        public int getHighestBlockYAt(int x, int z) {
            heightLookups++;
            return heights[x + z * 16];
        }

        @Override
        public int getX() {
            return cx;
        }

        @Override
        public int getZ() {
            return cz;
        }

        @Override
        public String getWorldName() {
            return "test";
        }

        @Override
        public Key getWorldKey() {
            return Key.key("test", "test");
        }

        @Override
        public BlockData getBlockData(int x, int y, int z) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int getData(int x, int y, int z) {
            return 0;
        }

        @Override
        public int getBlockSkyLight(int x, int y, int z) {
            return 0;
        }

        @Override
        public int getBlockEmittedLight(int x, int y, int z) {
            return 0;
        }

        @Override
        public Biome getBiome(int x, int z) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Biome getBiome(int x, int y, int z) {
            throw new UnsupportedOperationException();
        }

        @Override
        public double getRawBiomeTemperature(int x, int z) {
            return 0;
        }

        @Override
        public double getRawBiomeTemperature(int x, int y, int z) {
            return 0;
        }

        @Override
        public long getCaptureFullTime() {
            return 0;
        }

        @Override
        public boolean isSectionEmpty(int y) {
            return true;
        }

        @Override
        public boolean contains(BlockData data) {
            return false;
        }

        @Override
        public boolean contains(Biome biome) {
            return false;
        }
    }

    private static World world(FakeSnapshot snap) {
        Map<String, Object> chunks = new HashMap<>();
        Chunk chunk = (Chunk) Proxy.newProxyInstance(Chunk.class.getClassLoader(), new Class<?>[]{Chunk.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getChunkSnapshot")) {
                        Object[] flags = (Object[]) args;
                        snap.requestedHeightmap = flags != null && flags.length > 0 && Boolean.TRUE.equals(flags[0]);
                        return snap;
                    }
                    if (method.getName().equals("toString")) return "FakeChunk";
                    throw new UnsupportedOperationException(method.getName());
                });
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getSeaLevel" -> SEA;
                    case "getMinHeight" -> MIN_Y;
                    case "getMaxHeight" -> MAX_Y;
                    case "getName" -> "test";
                    case "getChunkAt" -> chunk;
                    case "toString" -> "FakeWorld";
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static FakeSnapshot populated() {
        FakeSnapshot s = new FakeSnapshot(0, 0);
        s.column(3, 4, 64, Material.STONE, Material.AIR, 0);
        s.set(3, 62, 4, Material.DIRT);
        s.set(3, 63, 4, Material.DIRT);
        s.set(3, 64, 4, Material.GRASS_BLOCK);
        s.column(5, 6, 55, Material.STONE, Material.WATER, 62);
        s.set(5, 55, 6, Material.SAND);
        s.column(7, 8, 64, Material.DIRT, Material.AIR, 0);
        s.set(7, 64, 8, Material.GRASS_BLOCK);
        s.set(7, 65, 8, Material.SHORT_GRASS);
        s.set(7, 68, 8, Material.OAK_LEAVES);
        s.column(9, 10, 80, Material.STONE, Material.AIR, 0);
        s.column(11, 12, 61, Material.CLAY, Material.WATER, 63);
        s.column(13, 14, 62, Material.SAND, Material.AIR, 0);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                if (s.getBlockType(x, MIN_Y, z) == Material.AIR) {
                    for (int y = MIN_Y; y <= 60; y++) s.set(x, y, z, Material.STONE);
                    if (s.heights[x + z * 16] < 60) s.heights[x + z * 16] = 60;
                }
            }
        }
        s.blockLookups = 0;
        s.heightLookups = 0;
        return s;
    }

    private static Grid read(FakeSnapshot snap) {
        return TerrainIO.read(world(snap), 0, 0, 1, null, null, true, true);
    }

    @Test
    void surfaceGrassIsFoundAboveTheStone() {
        Grid g = read(populated());
        int i = g.i(3, 4);
        assertEquals(64, g.top[i]);
        assertEquals(Cat.GRASS, g.catAt(i));
        assertEquals(Cat.DIRT.ordinal(), g.depthAt(i, 1), "the soil under the grass is recorded");
        assertEquals(Cat.STONE.ordinal(), g.depthAt(i, 3));
    }

    @Test
    void waterSurfaceAndSeabedAreBothRecorded() {
        Grid g = read(populated());
        int i = g.i(5, 6);
        assertEquals(55, g.top[i]);
        assertEquals(62, g.water[i]);
        assertEquals(Cat.SAND, g.catAt(i));
    }

    @Test
    void vegetationAndLeavesAreNotGround() {
        Grid g = read(populated());
        int i = g.i(7, 8);
        assertEquals(64, g.top[i], "a tree over the column is not the surface");
        assertEquals(Cat.GRASS, g.catAt(i));
        assertEquals(-1, g.water[i]);
    }

    @Test
    void aHighMountainIsReadAtItsTrueHeight() {
        Grid g = read(populated());
        assertEquals(80, g.top[g.i(9, 10)]);
        assertEquals(Cat.STONE, g.catAt(g.i(9, 10)));
    }

    @Test
    void shallowClayWaterAndDrySandAreRead() {
        Grid g = read(populated());
        int clay = g.i(11, 12);
        assertEquals(61, g.top[clay]);
        assertEquals(Cat.CLAY, g.catAt(clay));
        assertEquals(63, g.water[clay]);
        assertEquals(62, g.top[g.i(13, 14)]);
        assertEquals(-1, g.water[g.i(13, 14)]);
    }

    @Test
    void columnsWithNoGroundFallBackToTheWorldFloor() {
        FakeSnapshot snap = new FakeSnapshot(0, 0);
        Grid g = read(snap);
        assertEquals(MIN_Y, g.top[g.i(0, 0)]);
        assertEquals(Cat.STONE, g.catAt(g.i(0, 0)));
        assertEquals(-1, g.water[g.i(0, 0)]);
    }

    @Test
    void lookupsStayNearTheSurfaceInsteadOfScanningTheWholeColumn() {
        FakeSnapshot snap = populated();
        read(snap);
        int columns = 256;
        assertTrue(snap.requestedHeightmap,
                "the snapshot must be taken with includeMaxblocky=true or getHighestBlockYAt throws on Paper");
        assertTrue(snap.heightLookups == columns, "one height lookup per column, was " + snap.heightLookups);
        assertTrue(snap.blockLookups < columns * 16,
                "block lookups should be bounded by the surface stack, not the world height: " + snap.blockLookups);
    }

    @Test
    void claimedAndAuthoredColumnsAreFrozen() {
        FakeSnapshot snap = populated();
        AuthoredStore authored = new AuthoredStore(new java.io.File(System.getProperty("java.io.tmpdir"), "strata-authored-test-none.txt"));
        authored.record("test", 3, 4);
        SettlementClaims claims = new SettlementClaims();
        claims.publish("p", "S test 5 6 5 6 1 house");
        Grid g = TerrainIO.read(world(snap), 0, 0, 1, authored, claims, true, true);
        assertTrue(g.frozen[g.i(3, 4)], "authored column is frozen");
        assertTrue(g.frozen[g.i(5, 6)], "claimed structure column is frozen");
        assertTrue(!g.frozen[g.i(7, 8)], "open ground stays free");
        assertEquals(1, g.claimProtected);
    }
}
