package dev.strata.sim;

/** Small synthetic heightfields for simulation tests. */
final class TestTerrain {
    static final int SEA = 63;

    private TestTerrain() {
    }

    static Grid grid(int n) {
        Grid g = new Grid(n, 0, 0, SEA, -64, 320);
        java.util.Arrays.fill(g.water, -1);
        return g;
    }

    static void column(Grid g, int x, int z, int top, Cat surface, Cat... under) {
        int i = z * g.n + x;
        g.top[i] = top;
        g.top0[i] = top;
        g.cat[i] = (byte) surface.ordinal();
        g.cat0[i] = (byte) surface.ordinal();
        int base = i * Grid.LAYERS;
        g.layers[base] = (byte) surface.ordinal();
        for (int d = 1; d < Grid.LAYERS; d++) {
            Cat c = (d - 1) < under.length ? under[d - 1] : Cat.STONE;
            g.layers[base + d] = (byte) c.ordinal();
        }
        g.water[i] = -1;
        g.water0[i] = -1;
    }

    /** A column made entirely of one material, so slumping never uncovers rock. */
    static void mono(Grid g, int x, int z, int top, Cat material) {
        int i = z * g.n + x;
        g.top[i] = top;
        g.top0[i] = top;
        g.cat[i] = (byte) material.ordinal();
        g.cat0[i] = (byte) material.ordinal();
        int base = i * Grid.LAYERS;
        for (int d = 0; d < Grid.LAYERS; d++) g.layers[base + d] = (byte) material.ordinal();
        g.water[i] = -1;
        g.water0[i] = -1;
    }

    static Grid flat(int n, int top, Cat surface) {
        Grid g = grid(n);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                column(g, x, z, top, surface, Cat.DIRT, Cat.STONE);
            }
        }
        return g;
    }

    /** Copy the mutable state of a grid so two runs can be compared. */
    static Grid copyForRun(Grid src) {
        Grid g = new Grid(src.n, src.originX, src.originZ, src.seaLevel, src.minY, src.maxY);
        System.arraycopy(src.top, 0, g.top, 0, src.top.length);
        System.arraycopy(src.top0, 0, g.top0, 0, src.top.length);
        System.arraycopy(src.cat, 0, g.cat, 0, src.cat.length);
        System.arraycopy(src.cat0, 0, g.cat0, 0, src.cat.length);
        System.arraycopy(src.water, 0, g.water, 0, src.water.length);
        System.arraycopy(src.water0, 0, g.water0, 0, src.water.length);
        System.arraycopy(src.layers, 0, g.layers, 0, src.layers.length);
        System.arraycopy(src.frozen, 0, g.frozen, 0, src.frozen.length);
        return g;
    }

    static EpochConfig config(double strength, double hydraulic, double meander, double coastal,
                              double threshold, boolean h, boolean m, boolean c, boolean r, int maxMoves) {
        return new EpochConfig(strength, hydraulic, meander, coastal, threshold, h, m, c, r, maxMoves);
    }

    static EpochConfig allOn() {
        return config(1.0, 1.0, 1.0, 1.0, 30.0, true, true, true, true, 400);
    }

    static EpochConfig onlyHydraulic() {
        return config(1.0, 1.0, 0.0, 0.0, 30.0, true, false, false, false, 400);
    }

    static EpochConfig onlyMeander() {
        return config(1.0, 0.0, 1.0, 0.0, 30.0, false, true, false, false, 400);
    }

    static EpochConfig onlyCoastal() {
        return config(1.0, 0.0, 0.0, 1.0, 30.0, false, false, true, false, 400);
    }

    static EpochConfig onlyRelax() {
        return config(1.0, 0.0, 0.0, 0.0, 30.0, false, false, false, true, 400);
    }

    static void run(Grid g, EpochConfig cfg, long seed, int epochs) {
        for (int e = 0; e < epochs; e++) {
            new Epoch(g, cfg, seed, e + 1).run();
        }
    }
}
