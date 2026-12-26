package dev.strata.sim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Long-horizon behaviour on a terrain-shaped tile: what many epochs do to a landscape. */
class EpochSystemTest {
    private static final int N = 64;
    private static final long SEED = 20261225L;

    private static Grid landscape() {
        Grid g = Fixtures.grid(N);
        for (int z = 0; z < N; z++) {
            for (int x = 0; x < N; x++) {
                int top = 64 + (int) Math.round(14 * Math.sin(x / 9.0) + 9 * Math.cos(z / 7.0)
                        + 6 * Math.sin((x + z) / 11.0)) - x / 8;
                if (Math.abs(z - 32) < 2) top -= 4;
                Cat c = top < Fixtures.SEA + 1 ? Cat.SAND : Cat.GRASS;
                int water = top < Fixtures.SEA ? Fixtures.SEA : -1;
                Fixtures.col(g, x, z, top, c, water);
                int base = g.i(x, z) * Grid.LAYERS;
                for (int d = 1; d < Grid.LAYERS; d++) {
                    g.layers[base + d] = (byte) (d < 4 ? Cat.DIRT.ordinal() : Cat.STONE.ordinal());
                }
            }
        }
        return g;
    }

    private static EpochConfig cfg() {
        return new EpochConfig(1.0, 1.0, 1.0, 1.0, 30.0, true, true, true, true, 400);
    }

    private static void run(Grid g, int epochs) {
        for (int e = 0; e < epochs; e++) new Epoch(g, cfg(), SEED, e).run();
    }

    @Test
    void manyEpochsErodeBuildAndFloodWithoutBreachingTheWorldFloor() {
        Grid g = landscape();
        int[] top0 = g.top.clone();

        run(g, 10);

        int cut = 0;
        int raised = 0;
        int flooded = 0;
        for (int i = 0; i < N * N; i++) {
            if (g.top[i] < top0[i]) cut++;
            if (g.top[i] > top0[i]) raised++;
            if (g.water0[i] < 0 && g.water[i] >= 0) flooded++;
            assertTrue(g.top[i] >= g.minY && g.top[i] < g.maxY, "height stays inside the world at " + i);
            assertTrue(g.water[i] < 0 || g.water[i] > g.top[i], "water only sits above the ground at " + i);
        }
        assertTrue(cut > 50, "erosion cuts a meaningful number of columns, was " + cut);
        assertTrue(raised > 5, "sediment and bars build somewhere, was " + raised);
        assertTrue(flooded > 5, "the sea takes land along the coast, was " + flooded);
    }

    @Test
    void theSameLandscapeEvolvesTheSameWayTwice() {
        Grid a = landscape();
        Grid b = landscape();
        run(a, 10);
        run(b, 10);
        assertArrayEquals(a.top, b.top);
        assertArrayEquals(a.cat, b.cat);
        assertArrayEquals(a.water, b.water);
    }

    @Test
    void aFrozenQuarterOfTheLandscapeNeverChanges() {
        Grid g = landscape();
        int[] top = g.top.clone();
        byte[] cat = g.cat.clone();
        for (int z = 0; z < N; z++) {
            for (int x = 0; x < N / 4; x++) g.frozen[g.i(x, z)] = true;
        }

        run(g, 10);

        for (int z = 0; z < N; z++) {
            for (int x = 0; x < N / 4; x++) {
                int i = g.i(x, z);
                assertEquals(top[i], g.top[i], "frozen column height at " + x + "," + z);
                assertEquals(cat[i], g.cat[i], "frozen column surface at " + x + "," + z);
            }
        }
    }
}
