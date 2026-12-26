package dev.strata.sim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EpochTest {
    private static final long SEED = 424242L;

    private static void run(Grid g, EpochConfig cfg, int epoch) {
        new Epoch(g, cfg, SEED, epoch).run();
    }

    private static Grid hills(int n) {
        Grid g = Fixtures.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int top = 62 + (int) Math.round(6 * Math.sin(x / 4.0) + 5 * Math.cos(z / 5.0));
                int water = top < Fixtures.SEA ? Fixtures.SEA : -1;
                Fixtures.col(g, x, z, top, top < Fixtures.SEA ? Cat.SAND : Cat.GRASS, water);
            }
        }
        return g;
    }

    @Test
    void hydraulicCutsAStreamBedWithCatchment() {
        Grid g = Fixtures.grid(16);
        Fixtures.fill(g, 70, Cat.GRASS);
        int pit = g.i(8, 8);
        Fixtures.col(g, 8, 8, 66, Cat.DIRT);

        run(g, Fixtures.onlyHydraulic(10.0, 5.0), 1);

        assertEquals(65, g.top[pit], "the stream bed cuts down one block");
        double totalSed = 0;
        for (double s : g.sed) totalSed += s;
        assertEquals(1.0, totalSed, 1e-9, "the cut soil becomes sediment");
    }

    @Test
    void hydraulicLeavesLowCatchmentCellsAlone() {
        Grid g = Fixtures.grid(16);
        Fixtures.fill(g, 70, Cat.GRASS);
        int pit = g.i(8, 8);
        Fixtures.col(g, 8, 8, 66, Cat.DIRT);

        run(g, Fixtures.onlyHydraulic(10.0, 10000.0), 1);

        assertEquals(66, g.top[pit], "a cell below the river threshold does not cut");
        double totalSed = 0;
        for (double s : g.sed) totalSed += s;
        assertEquals(0.0, totalSed, 1e-9);
    }

    @Test
    void frozenColumnsAreNeverTouched() {
        Grid g = Fixtures.grid(16);
        Fixtures.fill(g, 70, Cat.GRASS);
        int pit = g.i(8, 8);
        Fixtures.col(g, 8, 8, 66, Cat.DIRT);
        g.frozen[pit] = true;

        run(g, Fixtures.onlyHydraulic(10.0, 5.0), 1);

        assertEquals(66, g.top[pit]);
        assertEquals(Cat.DIRT, g.catAt(pit));
        double totalSed = 0;
        for (double s : g.sed) totalSed += s;
        assertEquals(0.0, totalSed, 1e-9);
    }

    @Test
    void coastalBiteFloodsTheShoreAndKeepsItsSoil() {
        int n = 24;
        Grid g = Fixtures.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < 8; x++) {
                Fixtures.col(g, x, z, 55, Cat.SAND, 63);
            }
            for (int x = 8; x < n; x++) {
                Fixtures.col(g, x, z, 64, Cat.GRASS);
                int base = g.i(x, z) * Grid.LAYERS;
                g.layers[base + 1] = (byte) Cat.DIRT.ordinal();
                g.layers[base + 2] = (byte) Cat.DIRT.ordinal();
            }
        }
        int shore = g.i(8, 12);

        for (int e = 1; e <= 12; e++) {
            run(g, Fixtures.onlyCoastal(20.0), e);
        }

        assertTrue(g.top[shore] < 63, "the shore is cut to below the water line");
        assertEquals(63, g.water[shore], "the sea fills the bite at once");
        assertEquals(Cat.DIRT, g.catAt(shore), "flooded grass keeps its soil under the water column");
        assertEquals(64, g.top[g.i(n - 1, 12)], "the tile margin is never touched");
    }

    @Test
    void aStoneCliffIsCutBackToTheWaterLineInOneWaveNotShavedBlockByBlock() {
        int n = 24;
        Grid g = Fixtures.grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < 8; x++) {
                Fixtures.col(g, x, z, 55, Cat.SAND, 63);
            }
            for (int x = 8; x < n; x++) {
                Fixtures.col(g, x, z, 64, Cat.STONE);
            }
        }
        int shore = g.i(8, 12);

        for (int e = 1; e <= 12; e++) {
            run(g, Fixtures.onlyCoastal(5000.0), e);
        }
        assertEquals(62, g.top[shore], "the wave takes the cliff face back to a bench below the water line");
        assertEquals(63, g.water[shore], "the sea fills the notch at once");
        assertTrue(g.top[g.i(9, 12)] >= 62, "the cliff behind stands above the water line");
    }

    @Test
    void slopeRelaxationSlumpsLooseGroundAndHonoursTheMoveCap() {
        Grid g = Fixtures.grid(8);
        Fixtures.fill(g, 60, Cat.STONE);
        int high = g.i(3, 3);
        int low = g.i(4, 3);
        Fixtures.col(g, 3, 3, 62, Cat.SAND);

        run(g, Fixtures.onlyRelax(1), 1);

        assertEquals(61, g.top[high], "the sand column drops one block");
        assertEquals(61, g.top[low], "the block lands on the lower neighbour");
        assertEquals(Cat.SAND, g.catAt(low));
    }

    @Test
    void slumpingMovesSoilNotTurf() {
        Grid g = Fixtures.grid(8);
        Fixtures.fill(g, 60, Cat.STONE);
        int high = g.i(3, 3);
        int low = g.i(4, 3);
        Fixtures.col(g, 3, 3, 64, Cat.GRASS);
        int base = high * Grid.LAYERS;
        g.layers[base + 1] = (byte) Cat.DIRT.ordinal();

        run(g, Fixtures.onlyRelax(1), 1);

        assertEquals(63, g.top[high]);
        assertEquals(Cat.DIRT, g.catAt(high), "exposed soil reads as dirt");
        assertEquals(61, g.top[low]);
        assertEquals(Cat.DIRT, g.catAt(low), "the slumped block is soil, not grass");
    }

    @Test
    void stoneCliffsHoldTheirShape() {
        Grid g = Fixtures.grid(8);
        Fixtures.fill(g, 60, Cat.STONE);
        Fixtures.col(g, 3, 3, 66, Cat.STONE);
        int[] before = g.top.clone();

        run(g, Fixtures.onlyRelax(400), 1);

        assertArrayEquals(before, g.top);
    }

    @Test
    void allProcessesOffLeavesTheGridUnchanged() {
        Grid g = hills(20);
        int[] top = g.top.clone();
        byte[] cat = g.cat.clone();
        int[] water = g.water.clone();
        EpochConfig none = new EpochConfig(1.0, 1.0, 1.0, 1.0, 30.0, false, false, false, false, 400);

        run(g, none, 1);

        assertArrayEquals(top, g.top);
        assertArrayEquals(cat, g.cat);
        assertArrayEquals(water, g.water);
    }

    @Test
    void sameInputAndEpochGiveTheSameResult() {
        Grid a = hills(24);
        Grid b = hills(24);
        EpochConfig cfg = Fixtures.everything(1.0, 30.0, 400);

        new Epoch(a, cfg, 987654321L, 7).run();
        new Epoch(b, cfg, 987654321L, 7).run();

        assertArrayEquals(a.top, b.top);
        assertArrayEquals(a.cat, b.cat);
        assertArrayEquals(a.water, b.water);
    }

    @Test
    void aTileNeverDigsBelowTheWorldFloor() {
        Grid g = Fixtures.grid(8);
        Fixtures.fill(g, -64, Cat.SAND);
        int i = g.i(3, 3);

        g.shiftUp(i);

        assertEquals(-64, g.top[i], "the bottom of the world is bedrock");
    }
}
