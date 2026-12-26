package dev.strata.sim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EpochProcessTest {

    @Test
    void aSandSpireSlumpsToItsAngleOfRepose() {
        int n = 16;
        Grid g = TestTerrain.flat(n, 70, Cat.SAND);
        TestTerrain.mono(g, 8, 8, 76, Cat.SAND);

        TestTerrain.run(g, TestTerrain.onlyRelax(), 11L, 40);

        for (int z = 2; z < n - 2; z++) {
            for (int x = 2; x < n - 2; x++) {
                int i = g.i(x, z);
                for (int k = 0; k < 4; k++) {
                    int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0);
                    int nz = z + (k == 2 ? 1 : k == 3 ? -1 : 0);
                    int ni = g.i(nx, nz);
                    assertTrue(g.top[i] - g.top[ni] <= Cat.SAND.repose,
                            "sand at " + x + "," + z + " still stands " + (g.top[i] - g.top[ni]) + " blocks proud");
                }
            }
        }
        assertTrue(g.top[g.i(8, 8)] < 76, "the spire must lose height");
    }

    @Test
    void slumpingDropsTurfAndMovesSoilNotGrass() {
        int n = 14;
        Grid g = TestTerrain.flat(n, 70, Cat.GRASS);
        TestTerrain.mono(g, 7, 7, 76, Cat.GRASS);

        TestTerrain.run(g, TestTerrain.onlyRelax(), 11L, 30);

        int movedDirt = 0;
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int i = g.i(x, z);
                if (g.top[i] > 70 && g.catAt(i) == Cat.DIRT) movedDirt++;
            }
        }
        assertTrue(movedDirt > 0, "slumped material is soil, never turf");
        assertEquals(Cat.DIRT, g.catAt(g.i(7, 7)), "the uncovered summit is bare soil");
    }

    @Test
    void theShorelineRetreatsAndTheBiteBecomesSandUnderWater() {
        int n = 24;
        Grid g = TestTerrain.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                if (x < 12) {
                    TestTerrain.column(g, x, z, TestTerrain.SEA - 2, Cat.SAND, Cat.SAND, Cat.STONE);
                    g.water[g.i(x, z)] = TestTerrain.SEA;
                    g.water0[g.i(x, z)] = TestTerrain.SEA;
                } else {
                    TestTerrain.column(g, x, z, TestTerrain.SEA + 1, Cat.GRASS,
                            Cat.DIRT, Cat.DIRT, Cat.DIRT, Cat.DIRT, Cat.DIRT, Cat.STONE);
                }
            }
        }
        int land0 = 0;
        for (int z = 1; z < n - 1; z++) {
            for (int x = 12; x < n - 1; x++) if (g.water[g.i(x, z)] < 0) land0++;
        }

        TestTerrain.run(g, TestTerrain.onlyCoastal(), 21L, 30);

        int land1 = 0;
        int soilBites = 0;
        for (int z = 1; z < n - 1; z++) {
            for (int x = 12; x < n - 1; x++) {
                int i = g.i(x, z);
                if (g.water[i] < 0) {
                    land1++;
                } else if (g.catAt(i) == Cat.DIRT) {
                    soilBites++;
                    assertEquals(TestTerrain.SEA, g.water[i], "a bite fills to the sea surface");
                    assertTrue(g.top[i] < g.water[i]);
                }
            }
        }
        assertTrue(land1 < land0, "the coast must retreat");
        assertTrue(soilBites > 0, "newly flooded grass keeps its soil under the water column");
    }

    @Test
    void softCoastRetreatsFurtherThanStoneCoast() {
        int soft = retreat(Cat.GRASS);
        int hard = retreat(Cat.STONE);
        assertTrue(soft > hard, "a soil coast retreats faster than a stone coast (soft=" + soft + ", stone=" + hard + ")");
    }

    private static int retreat(Cat material) {
        int n = 24;
        Grid g = TestTerrain.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                if (x < 12) {
                    TestTerrain.column(g, x, z, TestTerrain.SEA - 2, Cat.SAND, Cat.SAND, Cat.STONE);
                    g.water[g.i(x, z)] = TestTerrain.SEA;
                    g.water0[g.i(x, z)] = TestTerrain.SEA;
                } else {
                    if (material == Cat.STONE) {
                        TestTerrain.mono(g, x, z, TestTerrain.SEA + 1, Cat.STONE);
                    } else {
                        TestTerrain.column(g, x, z, TestTerrain.SEA + 1, Cat.GRASS,
                                Cat.DIRT, Cat.DIRT, Cat.DIRT, Cat.DIRT, Cat.DIRT, Cat.STONE);
                    }
                }
            }
        }
        TestTerrain.run(g, TestTerrain.onlyCoastal(), 21L, 20);
        int lost = 0;
        for (int z = 1; z < n - 1; z++) {
            for (int x = 12; x < n - 1; x++) {
                if (g.water[g.i(x, z)] >= 0) lost++;
            }
        }
        return lost;
    }

    @Test
    void aStreamCutsItsBed() {
        int n = 24;
        Grid g = TestTerrain.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int h = 76 + 3 * Math.abs(x - 12);
                TestTerrain.column(g, x, z, h, h > 76 ? Cat.STONE : Cat.GRASS, Cat.STONE);
            }
        }
        int[] top0 = g.top.clone();
        TestTerrain.run(g, TestTerrain.onlyHydraulic(), 31L, 25);
        int cut = 0;
        for (int i = 0; i < n * n; i++) cut += Math.max(0, top0[i] - g.top[i]);
        assertTrue(cut > 0, "a valley floor with enough catchment must be incised");
    }


    @Test
    void aStreamOnAGradientCutsItsBed() {
        int n = 32;
        Grid g = TestTerrain.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int h = 110 - z + 3 * Math.abs(x - 16);
                TestTerrain.column(g, x, z, h, Cat.GRASS, Cat.DIRT, Cat.DIRT, Cat.STONE);
            }
        }
        int[] top0 = g.top.clone();
        TestTerrain.run(g, TestTerrain.onlyHydraulic(), 777L, 60);
        int cut = 0;
        for (int i = 0; i < n * n; i++) cut += Math.max(0, top0[i] - g.top[i]);
        assertTrue(cut > 0, "a valley floor that runs downhill must still be incised");
        assertEquals(0, changedOnBank(g, top0, 16 + 3), "the bank outside the groove is left alone");
    }

    private static int changedOnBank(Grid g, int[] top0, int x) {
        int c = 0;
        for (int z = 4; z < g.n - 4; z++) if (g.top[g.i(x, z)] != top0[g.i(x, z)]) c++;
        return c;
    }

    @Test
    void aFrozenShallowWaterColumnIsNotBuriedBySediment() {
        int n = 24;
        Grid g = TestTerrain.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int h = (x < 16) ? 90 - x + 2 * Math.abs(z - 12) : 70 + 2 * Math.abs(z - 12);
                TestTerrain.column(g, x, z, h, Cat.GRASS, Cat.DIRT, Cat.DIRT, Cat.STONE);
            }
        }
        for (int x = 2; x <= 15; x++) TestTerrain.mono(g, x, 12, 90 - x - 1, Cat.DIRT);
        for (int x = 16; x <= 20; x++) {
            TestTerrain.mono(g, x, 12, 60, Cat.SAND);
            g.water[g.i(x, 12)] = 61;
            g.water0[g.i(x, 12)] = 61;
        }
        int frozen = g.i(18, 12);
        g.frozen[frozen] = true;
        TestTerrain.run(g, TestTerrain.onlyHydraulic(), 12345L, 60);
        assertEquals(60, g.top[frozen], "sediment must not deposit on a frozen column");
        for (int z = 10; z <= 14; z++) assertEquals(Cat.SAND, g.catAt(frozen), "frozen surface stays");
    }

    @Test
    void erosionOnlyEverMovesMaterialDownOrSidewaysNotUpIntoTheSky() {
        int n = 24;
        Grid g = EpochInvariantsTest.coastalHills(n, 3);
        int max0 = 0;
        for (int v : g.top) max0 = Math.max(max0, v);
        TestTerrain.run(g, TestTerrain.allOn(), 9L, 10);
        for (int z = 2; z < n - 2; z++) {
            for (int x = 2; x < n - 2; x++) {
                assertTrue(g.top[g.i(x, z)] <= max0 + 8, "no column piles up without bound");
            }
        }
    }
}
