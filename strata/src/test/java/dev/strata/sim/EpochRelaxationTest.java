package dev.strata.sim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EpochRelaxationTest {

    /** A raised slab of one material beside a lower plain of the same material. */
    private static Grid slab(int n, int splitX, int high, int low, Cat surface) {
        Grid g = Fixtures.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                Fixtures.col(g, x, z, x < splitX ? high : low, surface);
            }
        }
        return g;
    }

    private static int raisedBlocks(Grid g, int[] before) {
        int moved = 0;
        for (int i = 0; i < before.length; i++) {
            if (g.top[i] > before[i]) moved += g.top[i] - before[i];
        }
        return moved;
    }

    @Test
    void sandSlumpsToOneBlockPerStep() {
        int n = 12;
        Grid g = slab(n, 6, 70, 64, Cat.SAND);
        for (int e = 1; e <= 30; e++) {
            new Epoch(g, Fixtures.onlyRelax(10_000), 42L, e).run();
        }
        assertTrue(Fixtures.maxDrop(g) <= Cat.SAND.repose + 1,
                "after slumping, the sand surface holds no cliff beyond its repose; max drop " + Fixtures.maxDrop(g));
        assertTrue(g.top[g.i(5, 6)] < 70, "the edge of the slab has slumped away");
    }

    @Test
    void stoneCliffStands() {
        int n = 12;
        Grid g = slab(n, 6, 80, 70, Cat.STONE);
        int[] before = Fixtures.tops(g);
        new Epoch(g, Fixtures.onlyRelax(10_000), 42L, 1).run();
        for (int i = 0; i < before.length; i++) {
            assertEquals(before[i], g.top[i], "stone holds a ten block cliff");
        }
    }

    @Test
    void dirtSlumpsButHoldsAShortBank() {
        int n = 12;
        Grid g = slab(n, 6, 70, 64, Cat.DIRT);
        for (int e = 1; e <= 40; e++) {
            new Epoch(g, Fixtures.onlyRelax(10_000), 42L, e).run();
        }
        assertTrue(Fixtures.maxDrop(g) <= Cat.DIRT.repose + 1);
        assertTrue(g.top[g.i(5, 6)] < 70);
    }

    @Test
    void slumpingMovesSoilNotTurf() {
        int n = 12;
        Grid g = slab(n, 6, 70, 64, Cat.GRASS);
        new Epoch(g, Fixtures.onlyRelax(10_000), 42L, 1).run();
        int moved = 0;
        for (int i = 0; i < n * n; i++) {
            if (g.top[i] > 64 && g.top[i] <= 70 && g.catAt(i) == Cat.DIRT) moved++;
        }
        assertTrue(moved > 0, "slumped material is soil, not turf");
        for (int i = 0; i < n * n; i++) {
            assertTrue(g.top[i] <= 70);
        }
    }

    @Test
    void slopeMoveCapIsHonoured() {
        int n = 12;
        Grid g = slab(n, 6, 70, 64, Cat.SAND);
        int[] before = Fixtures.tops(g);
        new Epoch(g, Fixtures.onlyRelax(3), 42L, 1).run();
        assertEquals(3, raisedBlocks(g, before), "no more than max-slope-moves blocks slide in one epoch");
    }

    @Test
    void relaxationSkipsFrozenColumnsAsSourcesAndTargets() {
        int n = 12;
        Grid g = slab(n, 6, 70, 64, Cat.SAND);
        for (int z = 0; z < n; z++) {
            g.frozen[g.i(5, z)] = true;
            g.frozen[g.i(6, z)] = true;
        }
        int[] before = Fixtures.tops(g);
        for (int e = 1; e <= 20; e++) {
            new Epoch(g, Fixtures.onlyRelax(10_000), 42L, e).run();
        }
        for (int z = 0; z < n; z++) {
            assertEquals(before[g.i(5, z)], g.top[g.i(5, z)], "frozen source stays");
            assertEquals(before[g.i(6, z)], g.top[g.i(6, z)], "frozen target stays");
        }
    }

    @Test
    void levelledGroundDoesNotMove() {
        Grid g = Fixtures.grid(10);
        Fixtures.fill(g, 70, Cat.SAND);
        int[] before = Fixtures.tops(g);
        new Epoch(g, Fixtures.onlyRelax(10_000), 42L, 1).run();
        for (int i = 0; i < before.length; i++) assertEquals(before[i], g.top[i]);
    }

    @Test
    void waterColumnsAreNotSlumped() {
        int n = 12;
        Grid g = slab(n, 6, 70, 64, Cat.SAND);
        for (int z = 0; z < n; z++) {
            Fixtures.col(g, 5, z, 70, Cat.SAND, 71);
        }
        int[] before = Fixtures.tops(g);
        new Epoch(g, Fixtures.onlyRelax(10_000), 42L, 1).run();
        for (int z = 0; z < n; z++) {
            assertEquals(before[g.i(5, z)], g.top[g.i(5, z)], "a wet column is not a slump source");
        }
    }
}
