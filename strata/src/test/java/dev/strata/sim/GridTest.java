package dev.strata.sim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GridTest {

    @Test
    void shiftUpRemovesTheSurfaceAndExposesTheLayerBelow() {
        Grid g = Fixtures.grid(4);
        int i = g.i(1, 2);
        int base = i * Grid.LAYERS;
        g.layers[base] = (byte) Cat.GRASS.ordinal();
        g.layers[base + 1] = (byte) Cat.DIRT.ordinal();
        g.layers[base + 2] = (byte) Cat.STONE.ordinal();
        g.top[i] = 64;
        g.cat[i] = (byte) Cat.GRASS.ordinal();

        g.shiftUp(i);

        assertEquals(63, g.top[i]);
        assertEquals(Cat.DIRT, g.catAt(i));
        assertEquals(Cat.DIRT.ordinal(), g.depthAt(i, 0));
        assertEquals(Cat.STONE.ordinal(), g.depthAt(i, 1));
    }

    @Test
    void grassNeverSurvivesExposure() {
        Grid g = Fixtures.grid(4);
        int i = g.i(0, 0);
        g.layers[i * Grid.LAYERS] = (byte) Cat.GRASS.ordinal();
        g.layers[i * Grid.LAYERS + 1] = (byte) Cat.GRASS.ordinal();
        g.top[i] = 70;
        g.cat[i] = (byte) Cat.GRASS.ordinal();

        g.shiftUp(i);

        assertEquals(Cat.DIRT, g.catAt(i));
    }

    @Test
    void raiseAddsToTheTopAndDrainsWaterItReaches() {
        Grid g = Fixtures.grid(4);
        int i = g.i(2, 2);
        Fixtures.col(g, 2, 2, 62, Cat.SAND, 63);

        g.raise(i, Cat.SAND);

        assertEquals(63, g.top[i]);
        assertEquals(-1, g.water[i]);
        assertEquals(Cat.SAND, g.catAt(i));
    }

    @Test
    void raiseUnderDeepWaterKeepsTheWater() {
        Grid g = Fixtures.grid(4);
        int i = g.i(2, 2);
        Fixtures.col(g, 2, 2, 60, Cat.SAND, 63);

        g.raise(i, Cat.SAND);

        assertEquals(61, g.top[i]);
        assertEquals(63, g.water[i]);
    }

    @Test
    void lowerToRemovesOneBlockPerDrop() {
        Grid g = Fixtures.grid(4);
        int i = g.i(3, 1);
        Fixtures.col(g, 3, 1, 70, Cat.SAND);
        int base = i * Grid.LAYERS;
        g.layers[base + 1] = (byte) Cat.GRAVEL.ordinal();
        g.layers[base + 2] = (byte) Cat.CLAY.ordinal();
        g.layers[base + 3] = (byte) Cat.STONE.ordinal();

        g.lowerTo(i, 68);

        assertEquals(68, g.top[i]);
        assertEquals(Cat.CLAY, g.catAt(i));
        assertEquals(Cat.STONE.ordinal(), g.depthAt(i, 1));
    }

    @Test
    void setSurfaceReplacesOnlyTheTopBlock() {
        Grid g = Fixtures.grid(4);
        int i = g.i(1, 1);
        Fixtures.col(g, 1, 1, 64, Cat.GRASS);
        g.layers[i * Grid.LAYERS + 1] = (byte) Cat.DIRT.ordinal();

        g.setSurface(i, Cat.SAND);

        assertEquals(Cat.SAND, g.catAt(i));
        assertEquals(Cat.SAND.ordinal(), g.depthAt(i, 0));
        assertEquals(Cat.DIRT.ordinal(), g.depthAt(i, 1));
        assertEquals(64, g.top[i]);
    }

    @Test
    void newGridStartsUnfrozen() {
        Grid g = Fixtures.grid(8);
        for (int i = 0; i < 64; i++) {
            assertTrue(!g.frozen[i]);
        }
        assertEquals(0, g.claimProtected);
    }

    @Test
    void depthAtClampsToTheStack() {
        Grid g = Fixtures.grid(4);
        int i = g.i(1, 1);
        Fixtures.col(g, 1, 1, 64, Cat.SAND);
        assertEquals(Cat.STONE.ordinal(), g.depthAt(i, Grid.LAYERS + 5));
    }
}
