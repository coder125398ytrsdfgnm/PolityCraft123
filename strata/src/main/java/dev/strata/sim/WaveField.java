package dev.strata.sim;

/**
 * Incident wave energy at the shore. A ray carries the swell from the open sea to
 * the coast; over the depth field it refracts (shallow water slows a wave, so a
 * ray bends towards the shallows and lines up with the shore), which makes rays
 * wrap round a headland and converge on its flanks. Each shore column receives a
 * fan of rays rather than a single one, so a headland cannot switch the water
 * behind it off completely: the lee is reached by the rays that clear the tip,
 * and its energy grows with distance from the shadow. The result is an energy
 * per shore column, 1.0 = an open coast with a clear fetch, ~0 = deep shelter.
 */
public final class WaveField {
    /** A connected body of water of at least this many cells is open water; a river channel is not. */
    public static final int OPEN_MIN = 64;
    /** Half-width of the ray fan in degrees; the fan is the diffraction spread. */
    public static final double HALF_DEG = 12.0;
    private static final double[] ANGLE_DEG = {0.0, 5.0, -5.0, 12.0, -12.0};
    private static final double[] ANGLE_W = {1.0, 0.85, 0.85, 0.50, 0.50};
    private static final double SUM_W = 3.70;
    /** A ray has reached open water once it is this many cells off the shore. */
    private static final int OPEN_FETCH = 8;
    /** Share of full energy a ray carries when it is cut short before reaching open water. */
    private static final double BLOCKED_SHARE = 0.35;
    private static final int MAX_STEPS = 90;
    private static final double STEP = 0.6;
    /** How hard the depth gradient bends a ray. */
    private static final double KAPPA = 0.15;
    /** Bottom friction over the shallow shelf: fraction of energy lost per step in one block of water. */
    private static final double FRICTION = 0.055;

    private static final int[] DX4 = {1, -1, 0, 0};
    private static final int[] DZ4 = {0, 0, 1, -1};
    public static final int[] DX8 = {1, 0, -1, 0, 1, 1, -1, -1};
    public static final int[] DZ8 = {0, 1, 0, -1, 1, -1, 1, -1};

    /** Direction from land towards the sea (index into the 8-neighbour ring). */
    public final int dir;
    /** Incident energy per column, 0..~1. Defined on dry land columns only. */
    public final double[] energy;
    /** The sea level the waves arrive at for a column, -1 when it receives none. */
    public final int[] wlAt;
    /** Water cells in open bodies the size of a sea. */
    public final boolean[] sea;

    private WaveField(int dir, double[] energy, int[] wlAt, boolean[] sea) {
        this.dir = dir;
        this.energy = energy;
        this.wlAt = wlAt;
        this.sea = sea;
    }

    private static boolean wet(Grid g, int i) {
        return g.water[i] >= 0 && g.water[i] > g.top[i];
    }

    /** Open water: a connected body of at least OPEN_MIN cells. */
    private static boolean[] openSea(Grid g) {
        int n = g.n;
        int total = n * n;
        boolean[] sea = new boolean[total];
        boolean[] seen = new boolean[total];
        int[] stack = new int[total];
        int[] comp = new int[total];
        for (int s = 0; s < total; s++) {
            if (seen[s] || !wet(g, s)) continue;
            int sz = 0;
            int sp = 0;
            stack[sp++] = s;
            seen[s] = true;
            while (sp > 0) {
                int i = stack[--sp];
                comp[sz++] = i;
                int x = i % n;
                int z = i / n;
                for (int k = 0; k < 4; k++) {
                    int nx = x + DX4[k];
                    int nz = z + DZ4[k];
                    if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
                    int ni = nz * n + nx;
                    if (!seen[ni] && wet(g, ni)) {
                        seen[ni] = true;
                        stack[sp++] = ni;
                    }
                }
            }
            if (sz >= OPEN_MIN) {
                for (int k = 0; k < sz; k++) sea[comp[k]] = true;
            }
        }
        return sea;
    }

    public static WaveField compute(Grid g) {
        int n = g.n;
        int total = n * n;
        boolean[] sea = openSea(g);

        // The swell comes from the direction with the most shore facing open water.
        int dir = 0;
        int best = 0;
        for (int d = 0; d < 8; d++) {
            int dx = DX8[d];
            int dz = DZ8[d];
            int score = 0;
            for (int z = 1; z < n - 1; z++) {
                for (int x = 1; x < n - 1; x++) {
                    int i = z * n + x;
                    if (wet(g, i) || g.frozen[i]) continue;
                    int px = x + dx;
                    int pz = z + dz;
                    if (px < 0 || pz < 0 || px >= n || pz >= n) continue;
                    if (sea[pz * n + px]) score++;
                }
            }
            if (score > best) {
                best = score;
                dir = d;
            }
        }

        double[] energy = new double[total];
        int[] wlAt = new int[total];
        java.util.Arrays.fill(wlAt, -1);
        if (best == 0) return new WaveField(dir, energy, wlAt, sea);

        // Water depth field: positive over water, 0 on land. Rays refract on its gradient.
        double[] depth = new double[total];
        for (int i = 0; i < total; i++) {
            if (wet(g, i)) depth[i] = g.water[i] - g.top[i];
        }
        // Distance (cells) every cell lies offshore, by BFS from the dry ground.
        int[] off = new int[total];
        java.util.Arrays.fill(off, -1);
        int[] queue = new int[total];
        int qh = 0, qt = 0;
        for (int i = 0; i < total; i++) {
            if (!wet(g, i)) {
                off[i] = 0;
                queue[qt++] = i;
            }
        }
        while (qh < qt) {
            int i = queue[qh++];
            int x = i % n;
            int z = i / n;
            for (int k = 0; k < 4; k++) {
                int nx = x + DX4[k];
                int nz = z + DZ4[k];
                if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
                int ni = nz * n + nx;
                if (off[ni] < 0) {
                    off[ni] = off[i] + 1;
                    queue[qt++] = ni;
                }
            }
        }

        // Cast out towards the sea: dir points from land to open water.
        double bx = DX8[dir];
        double bz = DZ8[dir];
        for (int z = 1; z < n - 1; z++) {
            for (int x = 1; x < n - 1; x++) {
                int i = z * n + x;
                if (wet(g, i) || g.frozen[i]) continue;
                Cat c = g.catAt(i);
                if (c == Cat.OTHER) continue;
                if (g.top[i] <= g.seaLevel - 8) continue;

                double sum = 0;
                int wl = -1;
                for (int a = 0; a < ANGLE_DEG.length; a++) {
                    double th = Math.toRadians(ANGLE_DEG[a]);
                    double cs = Math.cos(th);
                    double sn = Math.sin(th);
                    double vx = bx * cs - bz * sn;
                    double vz = bx * sn + bz * cs;
                    double px = x;
                    double pz = z;
                    double len = 0;
                    double att = 1.0;
                    boolean open = false;
                    for (int step = 0; step < MAX_STEPS; step++) {
                        px += vx * STEP;
                        pz += vz * STEP;
                        int ix = (int) Math.round(px);
                        int iz = (int) Math.round(pz);
                        if (ix < 0 || iz < 0 || ix >= n || iz >= n) {
                            open = true;
                            break;
                        }
                        int ci = iz * n + ix;
                        if (!wet(g, ci)) break;
                        if (wl < 0) wl = g.water[ci];
                        att *= 1.0 - FRICTION * Math.max(0.0, 4.0 - depth[ci]) / 4.0;
                        len += STEP;
                        if (off[ci] >= OPEN_FETCH) {
                            open = true;
                            break;
                        }
                        if (KAPPA > 0) {
                            // Refraction: bend the ray towards deeper water (Snell, c ~ sqrt(depth)).
                            double dl = depth[iz * n + Math.max(0, ix - 1)];
                            double dr = depth[iz * n + Math.min(n - 1, ix + 1)];
                            double du = depth[Math.max(0, iz - 1) * n + ix];
                            double dd = depth[Math.min(n - 1, iz + 1) * n + ix];
                            double gx = (dr - dl) * 0.5;
                            double gz = (dd - du) * 0.5;
                            double d = Math.max(1.0, depth[ci]);
                            gx /= d;
                            gz /= d;
                            double along = vx * gx + vz * gz;
                            vx += KAPPA * (gx - along * vx);
                            vz += KAPPA * (gz - along * vz);
                            double m = Math.hypot(vx, vz);
                            if (m > 1e-9) {
                                vx /= m;
                                vz /= m;
                            }
                        }
                    }
                    double share = open ? 1.0 : BLOCKED_SHARE * Math.min(1.0, len / OPEN_FETCH);
                    sum += ANGLE_W[a] * share * att;
                }
                double e = sum / SUM_W;
                if (e > 0) {
                    energy[i] = e;
                    wlAt[i] = wl;
                }
            }
        }

        // A shore column does not stand alone: spread a little along the shore so the
        // penumbra edge is soft rather than a knife line.
        for (int pass = 0; pass < 1; pass++) {
            double[] next = energy.clone();
            for (int z = 1; z < n - 1; z++) {
                for (int x = 1; x < n - 1; x++) {
                    int i = z * n + x;
                    if (energy[i] <= 0) continue;
                    double bestN = 0;
                    for (int k = 0; k < 8; k++) {
                        int nx = x + DX8[k];
                        int nz = z + DZ8[k];
                        if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
                        double e = energy[nz * n + nx];
                        if (e > bestN) bestN = e;
                    }
                    if (bestN * 0.60 > next[i]) next[i] = bestN * 0.60;
                }
            }
            energy = next;
        }
        return new WaveField(dir, energy, wlAt, sea);
    }
}
