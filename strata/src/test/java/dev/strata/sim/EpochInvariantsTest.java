package dev.strata.sim;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EpochInvariantsTest {

    /** A coastline with a hill, a beach, a sea to the west and mixed ground. */
    static Grid coastalHills(int n, long variant) {
        Grid g = TestTerrain.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int shore = n / 3 + (int) (2 * Math.sin(z * 0.4 + variant));
                int h = 68 + (int) (6 * Math.sin(x * 0.35 + variant) * Math.cos(z * 0.3));
                if (x < shore) {
                    int bed = TestTerrain.SEA - 3 - (shore - x) / 2;
                    TestTerrain.column(g, x, z, bed, Cat.SAND, Cat.SAND, Cat.STONE);
                    g.water[z * n + x] = TestTerrain.SEA;
                    g.water0[z * n + x] = TestTerrain.SEA;
                } else {
                    Cat c = h < 66 ? Cat.SAND : (h > 72 ? Cat.STONE : Cat.GRASS);
                    TestTerrain.column(g, x, z, h, c, Cat.DIRT, Cat.STONE);
                }
            }
        }
        return g;
    }

    @Test
    void sameGridSeedAndEpochGiveTheSameWorld() {
        int n = 32;
        Grid a = coastalHills(n, 0);
        Grid b = TestTerrain.copyForRun(a);
        TestTerrain.run(a, TestTerrain.allOn(), 123456789L, 8);
        TestTerrain.run(b, TestTerrain.allOn(), 123456789L, 8);
        assertArrayEquals(a.top, b.top);
        assertArrayEquals(a.cat, b.cat);
        assertArrayEquals(a.water, b.water);
    }

    @Test
    void differentSeedsProduceDifferentOutcomes() {
        int n = 32;
        Grid a = coastalHills(n, 0);
        Grid b = TestTerrain.copyForRun(a);
        TestTerrain.run(a, TestTerrain.allOn(), 1L, 12);
        TestTerrain.run(b, TestTerrain.allOn(), 987654321L, 12);
        boolean differed = !Arrays.equals(a.top, b.top) || !Arrays.equals(a.water, b.water);
        assertTrue(differed, "stochastic processes should vary with the seed");
    }

    @Test
    void allOnChangesARealCoastline() {
        int n = 32;
        Grid g = coastalHills(n, 0);
        int[] top0 = g.top.clone();
        int[] water0 = g.water.clone();
        TestTerrain.run(g, TestTerrain.allOn(), 42L, 10);
        int changedTop = 0;
        int changedWater = 0;
        for (int i = 0; i < n * n; i++) {
            if (g.top[i] != top0[i]) changedTop++;
            if (g.water[i] != water0[i]) changedWater++;
        }
        assertTrue(changedTop > 0, "erosion must change a real coastline");
        assertTrue(changedWater > 0, "the sea must advance into eroded land");
    }

    @Test
    void frozenColumnsAreNeverTouchedIncludingUnderwaterOnes() {
        int n = 32;
        Grid g = coastalHills(n, 1);
        for (int z = 0; z < n; z++) {
            g.frozen[g.i(0, z)] = true;
            g.frozen[g.i(1, z)] = true;
            g.frozen[g.i(n / 3 - 1, z)] = true;
            g.frozen[g.i(n / 2, z)] = true;
            if (z % 5 == 0) g.frozen[g.i(n / 2 + 3, z)] = true;
        }
        int[] top0 = g.top.clone();
        byte[] cat0 = g.cat.clone();
        int[] water0 = g.water.clone();
        for (int e = 0; e < 30; e++) {
            new Epoch(g, TestTerrain.allOn(), 77L, e + 1).run();
            for (int i = 0; i < n * n; i++) {
                if (!g.frozen[i]) continue;
                assertEquals(top0[i], g.top[i], "frozen column changed height at " + i + " on epoch " + e);
                assertEquals(cat0[i], g.cat[i], "frozen column changed material at " + i + " on epoch " + e);
                assertEquals(water0[i], g.water[i], "frozen column changed water at " + i + " on epoch " + e);
            }
        }
    }

    @Test
    void playerBlocksAreNeverErodedByAnyProcess() {
        int n = 24;
        Grid g = coastalHills(n, 2);
        for (int z = 2; z < n - 2; z++) {
            TestTerrain.column(g, n - 6, z, 72 + (z % 4), Cat.OTHER);
            g.frozen[g.i(n - 6, z)] = true;
        }
        int[] top0 = g.top.clone();
        TestTerrain.run(g, TestTerrain.allOn(), 5L, 15);
        for (int z = 2; z < n - 2; z++) {
            assertEquals(top0[g.i(n - 6, z)], g.top[g.i(n - 6, z)]);
            assertEquals(Cat.OTHER, g.catAt(g.i(n - 6, z)));
        }
    }

    @Test
    void slopeRelaxationAloneNeverChangesAFlatStonePlain() {
        int n = 16;
        Grid g = TestTerrain.flat(n, 70, Cat.STONE);
        int[] top0 = g.top.clone();
        TestTerrain.run(g, TestTerrain.onlyRelax(), 3L, 5);
        assertArrayEquals(top0, g.top);
    }

    @Test
    void stoneHoldsCliffsUnderRelaxation() {
        int n = 16;
        Grid g = TestTerrain.flat(n, 70, Cat.STONE);
        TestTerrain.column(g, 8, 8, 78, Cat.STONE);
        int[] top0 = g.top.clone();
        TestTerrain.run(g, TestTerrain.onlyRelax(), 3L, 10);
        assertArrayEquals(top0, g.top, "stone must hold its own vertical face");
    }
}
