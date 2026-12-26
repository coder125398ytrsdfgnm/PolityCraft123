package dev.strata.sim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EpochErosionTest {

    /**
     * A straight, one-block-wide valley floor at y=70 walled in at y=72 on both sides.
     * The floor has the higher ground on both sides that hydraulic incision looks for.
     */
    private static Grid valley(int n, int floorX) {
        Grid g = Fixtures.grid(n);
        Fixtures.fill(g, 72, Cat.STONE);
        for (int z = 1; z < n - 1; z++) {
            Fixtures.col(g, floorX, z, 70, Cat.DIRT);
        }
        return g;
    }

    @Test
    void disabledProcessesChangeNothing() {
        Grid g = valley(16, 8);
        int[] top = Fixtures.tops(g);
        byte[] cat = Fixtures.cats(g);
        int[] water = Fixtures.waters(g);
        EpochConfig off = new EpochConfig(1.0, 1.0, 1.0, 1.0, 30.0, false, false, false, false, 0);
        for (int e = 1; e <= 5; e++) {
            new Epoch(g, off, 42L, e).run();
        }
        assertEquals(0, diff(top, g.top));
        assertEquals(0, diff(cat, g.cat));
        assertEquals(0, diff(water, g.water));
    }

    @Test
    void hydraulicCutsTheValleyFloorAndLeavesTheWallsStanding() {
        int n = 16;
        int floorX = 8;
        Grid g = valley(n, floorX);
        int[] before = Fixtures.tops(g);
        new Epoch(g, Fixtures.onlyHydraulic(100.0, 3.0), 42L, 1).run();

        int cut = 0;
        for (int z = 1; z < n - 1; z++) {
            int i = g.i(floorX, z);
            if (g.top[i] < before[i]) {
                cut++;
                assertEquals(69, g.top[i], "a groove cell drops one block per epoch");
            }
        }
        assertTrue(cut > 0, "the valley floor should have been cut somewhere");
        for (int z = 1; z < n - 1; z++) {
            assertEquals(72, g.top[g.i(floorX - 1, z)], "the wall is higher ground, never cut");
            assertEquals(72, g.top[g.i(floorX + 1, z)]);
        }
    }

    @Test
    void hydraulicNeedsCatchment() {
        Grid g = valley(16, 8);
        int[] before = Fixtures.tops(g);
        // No cell in the valley reaches this catchment, so no groove qualifies.
        new Epoch(g, Fixtures.onlyHydraulic(100.0, 10_000.0), 42L, 1).run();
        assertEquals(0, diff(before, g.top));
    }

    @Test
    void hydraulicRespectsFrozenColumns() {
        int n = 16;
        int floorX = 8;
        Grid g = valley(n, floorX);
        for (int z = 1; z < n - 1; z++) {
            g.frozen[g.i(floorX, z)] = true;
        }
        int[] before = Fixtures.tops(g);
        byte[] cats = Fixtures.cats(g);
        for (int e = 1; e <= 10; e++) {
            new Epoch(g, Fixtures.onlyHydraulic(100.0, 3.0), 42L, e).run();
        }
        for (int z = 1; z < n - 1; z++) {
            int i = g.i(floorX, z);
            assertEquals(before[i], g.top[i]);
            assertEquals(cats[i], g.cat[i]);
        }
    }

    @Test
    void hydraulicSkipsBuiltMaterial() {
        int n = 16;
        int floorX = 8;
        Grid g = Fixtures.grid(n);
        Fixtures.fill(g, 72, Cat.STONE);
        for (int z = 1; z < n - 1; z++) {
            Fixtures.col(g, floorX, z, 70, Cat.OTHER);
        }
        int[] before = Fixtures.tops(g);
        new Epoch(g, Fixtures.onlyHydraulic(100.0, 3.0), 42L, 1).run();
        assertEquals(0, diff(before, g.top));
    }

    /** Half land, half sea, one block above the water line. */
    private static Grid shore(int n) {
        Grid g = Fixtures.grid(n);
        int half = n / 2;
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                if (z < half) {
                    Fixtures.col(g, x, z, 64, Cat.GRASS);
                } else {
                    Fixtures.col(g, x, z, 60, Cat.SAND, Fixtures.SEA);
                }
            }
        }
        return g;
    }

    @Test
    void coastalTakesTheShoreDownIntoTheWaterAndKeepsItsSoil() {
        int n = 16;
        int half = n / 2;
        Grid g = shore(n);
        for (int e = 1; e <= 12; e++) {
            new Epoch(g, Fixtures.onlyCoastal(100.0), 42L, e).run();
        }

        int i = g.i(4, half - 1);
        assertEquals(Fixtures.SEA - 1, g.top[i], "the shore is cut to just below the water line");
        assertEquals(Fixtures.SEA, g.water[i], "the sea fills the bite in the same epoch");
        assertEquals(Cat.DIRT, g.catAt(i), "flooded grass keeps its soil under the water column");
    }

    @Test
    void coastalLeavesTheOpenSeaFloorAlone() {
        int n = 16;
        Grid g = shore(n);
        int deep = g.i(8, n - 2);
        int[] before = Fixtures.tops(g);
        new Epoch(g, Fixtures.onlyCoastal(100.0), 42L, 1).run();
        assertEquals(before[deep], g.top[deep], "the seabed is not a shoreline");
    }

    @Test
    void coastalRespectsFrozenColumns() {
        int n = 16;
        int half = n / 2;
        Grid g = shore(n);
        for (int x = 0; x < n; x++) {
            g.frozen[g.i(x, half - 1)] = true;
        }
        int[] before = Fixtures.tops(g);
        new Epoch(g, Fixtures.onlyCoastal(100.0), 42L, 1).run();
        for (int x = 0; x < n; x++) {
            assertEquals(before[g.i(x, half - 1)], g.top[g.i(x, half - 1)], "frozen shore stays put");
        }
    }

    @Test
    void coastalLeavesANarrowRiverChannelAlone() {
        int n = 16;
        Grid g = Fixtures.grid(n);
        Fixtures.fill(g, 64, Cat.GRASS);
        for (int z = 0; z < n; z++) {
            for (int x = 6; x <= 8; x++) {
                Fixtures.col(g, x, z, 61, Cat.SAND, Fixtures.SEA);
            }
        }
        int[] before = Fixtures.tops(g);
        new Epoch(g, Fixtures.onlyCoastal(100.0), 42L, 1).run();
        assertEquals(before[g.i(5, 8)], g.top[g.i(5, 8)], "a river bank is not a coast");
        assertEquals(-1, g.water[g.i(5, 8)], "the river bank stays dry");
    }

    /** Open sea to the west, a sandy shore at x = 14, and a hard rock headland jutting out at z = 18..25. */
    private static Grid headland(int n) {
        Grid g = Fixtures.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                if (x < 14) {
                    int depth = Math.min(10, 1 + (14 - x));
                    Fixtures.col(g, x, z, Fixtures.SEA - 3 - depth, Cat.SAND, Fixtures.SEA);
                } else {
                    Fixtures.col(g, x, z, 64, x < 18 ? Cat.SAND : Cat.GRASS);
                }
            }
        }
        for (int z = 18; z <= 25; z++) {
            for (int x = 5; x < 14; x++) {
                Fixtures.col(g, x, z, 68, Cat.STONE);
            }
        }
        return g;
    }

    private static int shoreX(Grid g, int z) {
        for (int x = 0; x < g.n; x++) {
            int i = g.i(x, z);
            if (g.water[i] <= g.top[i]) return x;
        }
        return g.n;
    }

    @Test
    void aHardHeadlandTakesTheSwellFirstAndSheltersTheShoreInItsLee() {
        int n = 48;
        Grid g = headland(n);
        Epoch e = new Epoch(g, Fixtures.onlyCoastal(1.0), 42L, 1);
        e.run();
        double open = e.lastCoastEnergy[g.i(14, 4)];
        double shelter = e.lastCoastEnergy[g.i(14, 14)];
        double pocket = e.lastCoastEnergy[g.i(14, 22)];
        double face = e.lastCoastEnergy[g.i(5, 22)];
        assertTrue(open > 0.9, "the open coast takes the full swell, was " + open);
        assertTrue(face >= open * 0.95, "the seaward face of the headland is struck first, face=" + face);
        assertTrue(shelter < open, "the shore beside the headland is sheltered, was " + shelter);
        assertTrue(pocket < shelter, "the shore behind the rock is sheltered, was " + pocket);
    }

    @Test
    void rockHoldsTerrainWhileTheShelteredBeachRunsSlowerThanTheOpenCoast() {
        int n = 48;
        Grid g = headland(n);
        for (int ep = 1; ep <= 40; ep++) {
            new Epoch(g, Fixtures.onlyCoastal(1.0), 42L, ep).run();
        }
        double open = (shoreX(g, 4) + shoreX(g, 10) + shoreX(g, 36) + shoreX(g, 42)) / 4.0 - 14;
        double sheltered = (shoreX(g, 14) + shoreX(g, 16) + shoreX(g, 17)) / 3.0 - 14;
        int rock = shoreX(g, 22) - 5;
        assertTrue(open >= 2, "the open beach retreats, was " + open);
        assertTrue(sheltered < open, "the sheltered beach runs slower, sheltered=" + sheltered + " open=" + open);
        assertTrue(rock < open, "the headland holds out, rock=" + rock + " open=" + open);
    }

    private static int diff(int[] a, int[] b) {
        int d = 0;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) d++;
        return d;
    }

    private static int diff(byte[] a, byte[] b) {
        int d = 0;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) d++;
        return d;
    }
}
