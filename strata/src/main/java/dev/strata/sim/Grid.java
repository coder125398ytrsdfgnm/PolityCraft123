package dev.strata.sim;

/**
 * A square block of columns (whole chunks + a margin), seen as a height field.
 * Everything the simulation needs lives here: ground height, surface material,
 * the stack of layers under the surface, water level, and a few per-epoch fields.
 */
public final class Grid {
    public static final int LAYERS = 8;

    public final int n;
    public final int originX;
    public final int originZ;
    public final int seaLevel;
    public final int minY;
    public final int maxY;

    public final int[] top;
    public final int[] top0;
    public final byte[] cat;
    public final byte[] cat0;
    public final int[] water;
    public final int[] water0;
    public final byte[] layers;
    public final boolean[] frozen;
    public int claimProtected;

    public final double[] acc;
    public final int[] flowTo;
    public final int[] order;
    public final double[] sed;
    public final double[] waveClock;

    public Grid(int n, int originX, int originZ, int seaLevel, int minY, int maxY) {
        this.n = n;
        this.originX = originX;
        this.originZ = originZ;
        this.seaLevel = seaLevel;
        this.minY = minY;
        this.maxY = maxY;
        int total = n * n;
        this.top = new int[total];
        this.top0 = new int[total];
        this.cat = new byte[total];
        this.cat0 = new byte[total];
        this.water = new int[total];
        this.water0 = new int[total];
        this.layers = new byte[total * LAYERS];
        this.frozen = new boolean[total];
        this.acc = new double[total];
        this.flowTo = new int[total];
        this.order = new int[total];
        this.sed = new double[total];
        this.waveClock = new double[total];
    }

    public int i(int x, int z) {
        return z * n + x;
    }

    public Cat catAt(int i) {
        return Cat.ALL[cat[i] & 0xff];
    }

    public int depthAt(int i, int d) {
        int base = i * LAYERS;
        return layers[base + Math.min(d, LAYERS - 1)] & 0xff;
    }

    /** Remove the top block of a column. The new surface becomes the next layer down. */
    public void shiftUp(int i) {
        if (top[i] <= minY) return;
        int base = i * LAYERS;
        System.arraycopy(layers, base + 1, layers, base, LAYERS - 1);
        layers[base + LAYERS - 1] = (byte) Cat.STONE.ordinal();
        top[i]--;
        // Grass does not survive being uncovered: what is exposed is soil.
        if ((layers[base] & 0xff) == Cat.GRASS.ordinal()) {
            layers[base] = (byte) Cat.DIRT.ordinal();
        }
        cat[i] = layers[base];
    }

    /** Replace the material of the top block (used when water washes soil to sand). */
    public void setSurface(int i, Cat c) {
        layers[i * LAYERS] = (byte) c.ordinal();
        cat[i] = (byte) c.ordinal();
    }

    /** Put a block of material c on top of a column. */
    public void raise(int i, Cat c) {
        int base = i * LAYERS;
        System.arraycopy(layers, base, layers, base + 1, LAYERS - 1);
        layers[base] = (byte) c.ordinal();
        top[i]++;
        cat[i] = (byte) c.ordinal();
        if (water[i] >= 0 && top[i] >= water[i]) water[i] = -1;
    }

    /** Lower a column to newTop, exposing deeper layers. */
    public void lowerTo(int i, int newTop) {
        int d = top[i] - newTop;
        for (int k = 0; k < d; k++) shiftUp(i);
    }
}
