package dev.strata.sim;

/** Small synthetic height fields for the simulation tests. */
final class Fixtures {
    static final int SEA = 63;

    private Fixtures() {
    }

    static Grid grid(int n) {
        return new Grid(n, 0, 0, SEA, -64, 320);
    }

    /** Writes a column: ground surface, its stack, and its water surface (-1 = dry). */
    static void col(Grid g, int x, int z, int top, Cat surface, int water) {
        int i = g.i(x, z);
        g.top[i] = top;
        g.top0[i] = top;
        g.cat[i] = (byte) surface.ordinal();
        g.cat0[i] = (byte) surface.ordinal();
        g.water[i] = water;
        g.water0[i] = water;
        int base = i * Grid.LAYERS;
        g.layers[base] = (byte) surface.ordinal();
        Cat below = switch (surface) {
            case STONE, OTHER -> Cat.STONE;
            case GRASS -> Cat.DIRT;
            default -> surface;
        };
        for (int d = 1; d < Grid.LAYERS; d++) {
            g.layers[base + d] = (byte) (d <= 4 ? below : Cat.STONE).ordinal();
        }
    }

    static void col(Grid g, int x, int z, int top, Cat surface) {
        col(g, x, z, top, surface, -1);
    }

    static void fill(Grid g, int top, Cat surface) {
        for (int z = 0; z < g.n; z++) {
            for (int x = 0; x < g.n; x++) {
                col(g, x, z, top, surface);
            }
        }
    }

    static EpochConfig onlyHydraulic(double strength, double threshold) {
        return new EpochConfig(strength, 1.0, 1.0, 1.0, threshold, true, false, false, false, 0);
    }

    static EpochConfig onlyCoastal(double strength) {
        return new EpochConfig(strength, 1.0, 1.0, 1.0, 30.0, false, false, true, false, 0);
    }

    static EpochConfig onlyRelax(int maxMoves) {
        return new EpochConfig(1.0, 1.0, 1.0, 1.0, 30.0, false, false, false, true, maxMoves);
    }

    static EpochConfig onlyMeander(double strength, double threshold) {
        return new EpochConfig(strength, 1.0, 1.0, 1.0, threshold, false, true, false, false, 0);
    }

    static EpochConfig everything(double strength, double threshold, int maxMoves) {
        return new EpochConfig(strength, 1.0, 1.0, 1.0, threshold, true, true, true, true, maxMoves);
    }

    static int[] tops(Grid g) {
        return g.top.clone();
    }

    static byte[] cats(Grid g) {
        return g.cat.clone();
    }

    static int[] waters(Grid g) {
        return g.water.clone();
    }

    /** Steepest drop between neighbouring columns that relaxation can actually move (the rim is fixed). */
    static int maxDrop(Grid g) {
        int n = g.n;
        int worst = 0;
        for (int z = 1; z < n - 1; z++) {
            for (int x = 1; x < n - 1; x++) {
                int i = g.i(x, z);
                if (x + 2 < n) worst = Math.max(worst, g.top[i] - g.top[g.i(x + 1, z)]);
                if (z + 2 < n) worst = Math.max(worst, g.top[i] - g.top[g.i(x, z + 1)]);
            }
        }
        return worst;
    }
}
