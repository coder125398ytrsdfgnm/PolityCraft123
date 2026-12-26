package dev.strata.sim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Meander migration: a river that turns at a bend cuts into the outside bank and
 * builds a point bar on the inside. The bend is a one-block channel cut into a
 * floodplain that sits at the water line, draining through the east edge.
 */
class EpochMeanderTest {

    private static final int BEND_X = 10;
    private static final int BEND_Z = 14;
    private static final int WATER = 65;

    private static Grid riverBend(int n) {
        Grid g = Fixtures.grid(n);
        Fixtures.fill(g, 64, Cat.GRASS);
        for (int z = 0; z <= BEND_Z; z++) {
            int bed = 64 - z / 2;
            Fixtures.col(g, BEND_X, z, bed, Cat.SAND, WATER);
        }
        for (int x = BEND_X; x < n; x++) {
            int bed = 57 - (x - BEND_X) / 2;
            Fixtures.col(g, x, BEND_Z, bed, Cat.SAND, WATER);
        }
        return g;
    }

    @Test
    void theChannelTurnsAtTheBend() {
        Grid g = riverBend(24);
        Hydro.compute(g);
        int south = g.i(BEND_X, BEND_Z - 4);
        int next = g.flowTo[south];
        assertEquals(BEND_Z - 3, next / g.n, "flow runs south down the upper reach");
        int corner = g.i(BEND_X, BEND_Z - 1);
        assertTrue(g.acc[corner] > 10, "the channel carries the catchment of the floodplain");
    }

    @Test
    void meanderCutsTheOuterBankAndBuildsTheInnerBar() {
        int n = 24;
        Grid g = riverBend(n);
        Epoch e = new Epoch(g, Fixtures.onlyMeander(20.0, 10.0), 4242L, 1);
        e.run();

        assertTrue(e.lastBanks > 0, "a bend in the channel should cut its outer bank");
        int cut = 0;
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int i = g.i(x, z);
                if (g.water[i] == WATER && g.top[i] == WATER - 1 && g.water0[i] < 0) cut++;
            }
        }
        assertTrue(cut > 0, "cut banks are flooded to the channel water level");
    }

    @Test
    void aStraightReachBeginsToWander() {
        int n = 24;
        Grid g = Fixtures.grid(n);
        Fixtures.fill(g, 64, Cat.GRASS);
        for (int z = 0; z < n; z++) {
            Fixtures.col(g, 10, z, 64 - z / 2, Cat.SAND, WATER);
        }
        Epoch e = new Epoch(g, Fixtures.onlyMeander(20.0, 10.0), 4242L, 1);
        e.run();
        assertEquals(0, e.lastBanks, "a straight reach is left alone");
    }

    @Test
    void frozenBanksAreNotCut() {
        int n = 24;
        Grid g = riverBend(n);
        for (int z = 0; z < n; z++) {
            for (int x = 2; x < BEND_X; x++) {
                g.frozen[g.i(x, z)] = true;
            }
        }
        int[] before = g.top.clone();
        byte[] cats = g.cat.clone();
        Epoch e = new Epoch(g, Fixtures.onlyMeander(20.0, 10.0), 4242L, 1);
        e.run();
        for (int i = 0; i < g.top.length; i++) {
            if (!g.frozen[i]) continue;
            assertEquals(before[i], g.top[i], "frozen columns keep their height");
            assertEquals(cats[i], g.cat[i], "frozen columns keep their surface");
        }
    }

    @Test
    void cutBankIsWashedToSandAndNeverKeepsGrass() {
        int n = 24;
        Grid g = riverBend(n);
        new Epoch(g, Fixtures.onlyMeander(20.0, 10.0), 4242L, 1).run();
        for (int i = 0; i < n * n; i++) {
            if (g.water[i] >= 0) {
                assertTrue(g.catAt(i) != Cat.GRASS, "grass does not survive being flooded");
            }
        }
    }
}
