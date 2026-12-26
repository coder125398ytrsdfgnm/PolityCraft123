package dev.strata.sim;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HydroTest {

    private static Grid hills(int n, long seed) {
        Grid g = Fixtures.grid(n);
        Random r = new Random(seed);
        double[][] h = new double[n][n];
        for (int k = 0; k < 6; k++) {
            double cx = r.nextDouble() * n;
            double cz = r.nextDouble() * n;
            double amp = 4 + r.nextDouble() * 12;
            double rad = 4 + r.nextDouble() * 10;
            for (int z = 0; z < n; z++) {
                for (int x = 0; x < n; x++) {
                    double d2 = (x - cx) * (x - cx) + (z - cz) * (z - cz);
                    h[z][x] += amp * Math.exp(-d2 / (2 * rad * rad));
                }
            }
        }
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                Fixtures.col(g, x, z, 64 + (int) Math.round(h[z][x]), Cat.GRASS);
            }
        }
        return g;
    }

    @Test
    void everyCellDrainsToTheBorder() {
        int n = 32;
        Grid g = hills(n, 7L);
        Hydro.compute(g);
        int total = n * n;
        int borderAcc = 0;
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int i = g.i(x, z);
                boolean border = x == 0 || z == 0 || x == n - 1 || z == n - 1;
                if (border) {
                    assertEquals(-1, g.flowTo[i], "border is an outlet");
                    borderAcc += (int) g.acc[i];
                    continue;
                }
                assertTrue(g.flowTo[i] >= 0, "interior cell has a downstream neighbour");
                assertTrue(g.acc[i] >= 1.0);
                int f = g.flowTo[i];
                assertTrue(Math.abs((f % n) - x) <= 1 && Math.abs((f / n) - z) <= 1, "flow reaches a neighbour");
                assertTrue(g.acc[f] >= g.acc[i], "catchment grows downstream");
            }
        }
        assertEquals(total, borderAcc, "every cell is accounted for at the outlets");
    }

    @Test
    void noInteriorCellIsASinkAndEveryPathTerminates() {
        int n = 24;
        Grid g = hills(n, 11L);
        Hydro.compute(g);
        int limit = n * n;
        for (int i = 0; i < n * n; i++) {
            int c = i;
            int steps = 0;
            while (c >= 0 && steps <= limit) {
                c = g.flowTo[c];
                steps++;
            }
            assertTrue(c == -1 && steps <= limit, "flow path from " + i + " terminates at the border");
        }
    }

    @Test
    void orderCoversEveryCellOnce() {
        int n = 20;
        Grid g = hills(n, 3L);
        Hydro.compute(g);
        boolean[] seen = new boolean[n * n];
        for (int k = 0; k < n * n; k++) {
            int i = g.order[k];
            assertTrue(i >= 0 && i < n * n);
            assertTrue(!seen[i], "cell listed twice: " + i);
            seen[i] = true;
        }
        for (boolean b : seen) assertTrue(b);
    }

    @Test
    void flowRunsDownhillOnATiltedPlane() {
        int n = 16;
        Grid g = Fixtures.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                Fixtures.col(g, x, z, 90 - x, Cat.GRASS);
            }
        }
        Hydro.compute(g);
        for (int z = 1; z < n - 1; z++) {
            for (int x = 1; x < n - 1; x++) {
                int i = g.i(x, z);
                int f = g.flowTo[i];
                assertTrue(g.top[f] <= g.top[i], "flow never climbs");
            }
        }
        double low = 0;
        double high = 0;
        for (int z = 0; z < n; z++) {
            low += g.acc[g.i(n - 1, z)];
            high += g.acc[g.i(0, z)];
        }
        assertTrue(low > high, "the low edge collects the plane");
    }

    @Test
    void computeResetsPreviousEpochState() {
        Grid g = hills(16, 5L);
        Hydro.compute(g);
        g.sed[0] = 99.0;
        Hydro.compute(g);
        assertEquals(0.0, g.sed[0]);
        assertNotNull(g.order);
    }
}
