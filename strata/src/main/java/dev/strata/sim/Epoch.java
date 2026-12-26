package dev.strata.sim;

/**
 * One geological epoch over a grid: water finds its way downhill, streams cut,
 * river bends shift, coastlines retreat, loose ground slumps, sediment settles.
 */
public final class Epoch {
    private static final int[] DX4 = {1, -1, 0, 0};
    private static final int[] DZ4 = {0, 0, 1, -1};

    private final Grid g;
    private final EpochConfig cfg;
    private final long seed;
    private final int epoch;
    public int lastBanks;
    public int lastBars;

    public Epoch(Grid g, EpochConfig cfg, long seed, int epoch) {
        this.g = g;
        this.cfg = cfg;
        this.seed = seed;
        this.epoch = epoch;
    }

    public void run() {
        Hydro.compute(g);
        if (cfg.hydraulic()) hydraulic();
        if (cfg.meander()) meander();
        if (cfg.meander()) oxbow();
        if (cfg.coastal()) coastal();
        if (cfg.slopeRelaxation()) relax();
    }

    /** Deterministic per-cell coin flip, stable for a given seed/epoch. */
    private double rnd(int i, int salt) {
        long z = seed ^ (epoch * 0x9E3779B97F4A7C15L) ^ ((long) i * 0xBF58476D1CE4E5B9L)
                ^ ((long) salt * 0x94D049BB133111EBL);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= (z >>> 31);
        return (z >>> 11) * 0x1.0p-53;
    }

    /** Smooth value noise in [0,1] over tile coordinates; wavelength is cell blocks. */
    private double wave(int x, int z, int cell, int salt) {
        int gx = Math.floorDiv(x, cell);
        int gz = Math.floorDiv(z, cell);
        double fx = (x - gx * cell) / (double) cell;
        double fz = (z - gz * cell) / (double) cell;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = coin(gx, gz, salt);
        double b = coin(gx + 1, gz, salt);
        double c = coin(gx, gz + 1, salt);
        double d = coin(gx + 1, gz + 1, salt);
        double topRow = a + (b - a) * fx;
        double botRow = c + (d - c) * fx;
        return topRow + (botRow - topRow) * fz;
    }

    /** Value noise that does not change from epoch to epoch: the seed for where a straight reach bends. */
    private double waveFixed(int x, int z, int cell, int salt) {
        int gx = Math.floorDiv(x, cell);
        int gz = Math.floorDiv(z, cell);
        double fx = (x - gx * cell) / (double) cell;
        double fz = (z - gz * cell) / (double) cell;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = fixedCoin(gx, gz, salt);
        double b = fixedCoin(gx + 1, gz, salt);
        double c = fixedCoin(gx, gz + 1, salt);
        double d = fixedCoin(gx + 1, gz + 1, salt);
        double topRow = a + (b - a) * fx;
        double botRow = c + (d - c) * fx;
        return topRow + (botRow - topRow) * fz;
    }

    private double fixedCoin(int gx, int gz, int salt) {
        long z = seed ^ ((long) gx * 0xBF58476D1CE4E5B9L)
                ^ ((long) gz * 0x94D049BB133111EBL) ^ ((long) salt * 0x2545F4914F6CDD1DL);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= (z >>> 31);
        return (z >>> 11) * 0x1.0p-53;
    }

    private double coin(int gx, int gz, int salt) {
        long z = seed ^ (epoch * 0x9E3779B97F4A7C15L) ^ ((long) gx * 0xBF58476D1CE4E5B9L)
                ^ ((long) gz * 0x94D049BB133111EBL) ^ ((long) salt * 0x2545F4914F6CDD1DL);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= (z >>> 31);
        return (z >>> 11) * 0x1.0p-53;
    }

    /** A spatially coherent strike: same rate as a coin flip, but neighbouring cells move together. */
    private boolean strikes(int x, int z, double p, int cell, int salt) {
        if (p <= 0) return false;
        if (p >= 1) return true;
        double u = (wave(x, z, cell, salt) - 0.5) * 3.0 + 0.5;
        return u < p;
    }

    /** Loose ground gives way readily; rock is an order of magnitude more stubborn than soil. */
    private static double softness(Cat c) {
        double loose = 1.0 - c.resistance;
        return 1.1 * Math.pow(loose, 1.6);
    }

    /**
     * A freshly flooded surface keeps its material under the water column; only the
     * grass dies, to soil.
     */
    private void drowned(int i) {
        if (g.water[i] <= g.top[i]) return;
        if (g.catAt(i) == Cat.GRASS) {
            g.setSurface(i, Cat.DIRT);
        }
    }

    /** True when the column is under water: the water surface stands above its ground. */
    private boolean wet(int i) {
        return g.water[i] > g.top[i];
    }

    /** If a neighbour's water surface is above this cell's new ground, water moves in. */
    private void flood(int i) {
        if (wet(i)) return;
        int n = g.n;
        int x = i % n;
        int z = i / n;
        int t = g.top[i];
        int best = -1;
        for (int k = 0; k < 4; k++) {
            int nx = x + DX4[k];
            int nz = z + DZ4[k];
            if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
            int ni = nz * n + nx;
            if (g.water[ni] > g.top[ni] && g.water[ni] > t) best = Math.max(best, g.water[ni]);
        }
        if (best > t) {
            g.water[i] = best;
            drowned(i);
        }
    }

    // ---------------------------------------------------------------- hydraulic

    private void hydraulic() {
        int n = g.n;
        for (int z = 1; z < n - 1; z++) {
            for (int x = 1; x < n - 1; x++) {
                int i = z * n + x;
                if (g.frozen[i] || wet(i)) continue;
                Cat c = g.catAt(i);
                if (c == Cat.OTHER) continue;
                if (g.top[i] <= g.seaLevel - 6) continue;
                double a = g.acc[i];
                if (a < cfg.riverThreshold()) continue;

                // A stream bed sits in a groove: both banks rise above it across the flow.
                // The downstream neighbour is allowed to be lower - that is where the water runs.
                int t = g.top[i];
                int f = g.flowTo[i];
                if (f < 0) continue;
                int fx = (f % n) - x;
                int fz = (f / n) - z;
                int lx = (fx != 0 && fz != 0) ? fx : -fz;
                int lz = (fx != 0 && fz != 0) ? -fz : fx;
                int b1x = x + lx;
                int b1z = z + lz;
                int b2x = x - lx;
                int b2z = z - lz;
                if (b1x < 0 || b1z < 0 || b2x < 0 || b2z < 0 || b1x >= n || b1z >= n || b2x >= n || b2z >= n) continue;
                if (g.top[b1z * n + b1x] <= t || g.top[b2z * n + b2x] <= t) continue;

                double flow = Math.min(1.0, a / (cfg.riverThreshold() * 3.0));
                double p = 0.40 * cfg.strength() * cfg.hydraulicStrength() * softness(c)
                        * (0.25 + 0.75 * flow);
                if (strikes(x, z, p, 6, 11)) {
                    g.shiftUp(i);
                    g.sed[i] += 1.0;
                    flood(i);
                }
            }
        }
        transport();
    }

    /** Move suspended sediment downstream; it settles where the water is shallow. */
    private void transport() {
        int deposits = 0;
        int maxDeposits = Math.max(1, g.n / 8);
        for (int k = g.n * g.n - 1; k >= 0; k--) {
            int i = g.order[k];
            double s = g.sed[i];
            if (s <= 0) continue;
            if (wet(i)) {
                if (g.frozen[i]) {
                    g.sed[i] = 0;
                    if (g.flowTo[i] >= 0) g.sed[g.flowTo[i]] += s;
                    continue;
                }
                // Deposition builds a few small bars in water that was already there, and only at
                // the mouth of a stream (dry ground draining straight into it); freshly flooded
                // ground and open shorelines are left alone so a cut bank is not refilled.
                if (g.water0[i] > g.top0[i] && deposits < maxDeposits && g.water[i] - g.top[i] <= 1 && s >= 1.0
                        && atChannelMouth(i) && strikes(i % g.n, i / g.n, 0.34, 6, 44)) {
                    g.raise(i, Cat.SAND);
                    s -= 1.0;
                    deposits++;
                }
                g.sed[i] = 0;
                if (s > 0 && wet(i) && g.flowTo[i] >= 0) {
                    g.sed[g.flowTo[i]] += s;
                }
                continue;
            }
            int f = g.flowTo[i];
            if (f >= 0) {
                g.sed[f] += s;
                g.sed[i] = 0;
            }
        }
    }

    /** True when a dry neighbour drains straight into this water cell: the mouth of a stream. */
    private boolean atChannelMouth(int i) {
        int n = g.n;
        int x = i % n;
        int z = i / n;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dz == 0) continue;
                int nx = x + dx;
                int nz = z + dz;
                if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
                int ni = nz * n + nx;
                if (g.water[ni] < 0 && g.flowTo[ni] == i) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ meander

    private static final int[] DXN = {1, 0, -1, 0, 1, 1, -1, -1};
    private static final int[] DZN = {0, 1, 0, -1, 1, -1, 1, -1};
    private static final int[] EMPTY = new int[0];

    /**
     * The river's centre line, ordered from one end to the other: the largest connected body of
     * narrow, river-sized water (a channel that carries a real catchment), walked end to end.
     */
    private int[] channelStem() {
        int n = g.n;
        boolean[] narrow = new boolean[n * n];
        for (int z = 1; z < n - 1; z++) {
            for (int x = 1; x < n - 1; x++) {
                int i = z * n + x;
                if (!wet(i) || g.frozen[i]) continue;
                if (!narrowWater(x, z)) continue;
                narrow[i] = true;
            }
        }
        boolean[] seen = new boolean[n * n];
        int[] q = new int[n * n];
        int[] comp = new int[n * n];
        int[] best = EMPTY;
        for (int s = 0; s < n * n; s++) {
            if (!narrow[s] || seen[s]) continue;
            int head = 0;
            int tail = 0;
            q[tail++] = s;
            seen[s] = true;
            boolean river = false;
            while (head < tail) {
                int c = q[head++];
                if (g.acc[c] >= cfg.riverThreshold()) river = true;
                int cx = c % n;
                int cz = c / n;
                for (int k = 0; k < 8; k++) {
                    int nx = cx + DXN[k];
                    int nz = cz + DZN[k];
                    if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
                    int ni = nz * n + nx;
                    if (!narrow[ni] || seen[ni]) continue;
                    seen[ni] = true;
                    q[tail++] = ni;
                }
            }
            if (!river || tail < 12) continue;
            int[] path = walkComponent(narrow, q[0], comp);
            if (path.length > best.length) best = path;
        }
        return best;
    }

    /** Double breadth-first sweep through one channel component: the path from one end to the other. */
    private int[] walkComponent(boolean[] river, int start, int[] prev) {
        int n = g.n;
        int[] dist = new int[n * n];
        int[] q = new int[n * n];
        int far = sweep(river, start, dist, prev, q);
        int far2 = sweep(river, far, dist, prev, q);
        int len = dist[far2] + 1;
        int[] path = new int[len];
        int c = far2;
        for (int k = len - 1; k >= 0; k--) {
            path[k] = c;
            c = prev[c];
        }
        return path;
    }

    private int sweep(boolean[] river, int start, int[] dist, int[] prev, int[] q) {
        int n = g.n;
        java.util.Arrays.fill(dist, -1);
        java.util.Arrays.fill(prev, -1);
        int head = 0;
        int tail = 0;
        q[tail++] = start;
        dist[start] = 0;
        int far = start;
        while (head < tail) {
            int c = q[head++];
            int cx = c % n;
            int cz = c / n;
            for (int k = 0; k < 8; k++) {
                int nx = cx + DXN[k];
                int nz = cz + DZN[k];
                if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
                int ni = nz * n + nx;
                if (!river[ni] || dist[ni] >= 0) continue;
                dist[ni] = dist[c] + 1;
                prev[ni] = c;
                q[tail++] = ni;
                if (dist[ni] > dist[far]) far = ni;
            }
        }
        return far;
    }

    /** Fill the 4-connected staircase between two cells, marking each cell with its channel water level. */
    private static void drawLine(int ax, int az, int bx, int bz, int wa, int wb, int n, boolean[] set, int[] wlAt) {
        int dx = bx - ax;
        int dz = bz - az;
        int steps = Math.max(Math.abs(dx), Math.abs(dz));
        double errX = steps == 0 ? 0 : Math.abs((double) dx / steps);
        double errZ = steps == 0 ? 0 : Math.abs((double) dz / steps);
        double ex = 0;
        double ez = 0;
        int x = ax;
        int z = az;
        for (int t = 0; t <= steps; t++) {
            int i = z * n + x;
            set[i] = true;
            wlAt[i] = Math.max(wlAt[i], (int) Math.round(wa + (wb - wa) * (steps == 0 ? 0 : (double) t / steps)));
            if (t == steps) break;
            double tx = (errX == 0) ? 2 : ex / errX;
            double tz = (errZ == 0) ? 2 : ez / errZ;
            if (tx <= tz) {
                x += Integer.signum(dx);
                ex += errX;
            }
            if (tz <= tx) {
                z += Integer.signum(dz);
                ez += errZ;
            }
        }
    }

    /**
     * Meander migration. The river's centre line is walked from end to end and its curvature
     * measured; bends are the stretches where the curve turns one way. Each bend that is ready to
     * swing moves its whole outer arc out one cell: the outer bank is cut to the water line and the
     * inside of the bend is left behind as a sand point bar. How often a bend moves grows with how
     * tight it is; straight water only wanders where coherent noise starts a new bend.
     */
    private void meander() {
        int n = g.n;
        int[] p = channelStem();
        int m = p.length;
        lastBanks = 0;
        lastBars = 0;
        if (m < 16) return;
        double base = 0.02 * cfg.strength() * cfg.meanderStrength();
        if (base <= 0) return;
        int[] pwl = new int[m];
        for (int s = 0; s < m; s++) pwl[s] = g.water[p[s]];

        double[] kappa = new double[m];
        double[] tx = new double[m];
        double[] tz = new double[m];
        for (int s = 3; s < m - 3; s++) {
            double dx1 = (p[s] % n) - (p[s - 3] % n);
            double dz1 = (p[s] / n) - (p[s - 3] / n);
            double dx2 = (p[s + 3] % n) - (p[s] % n);
            double dz2 = (p[s + 3] / n) - (p[s] / n);
            double l1 = Math.hypot(dx1, dz1);
            double l2 = Math.hypot(dx2, dz2);
            if (l1 < 1e-9 || l2 < 1e-9) continue;
            double cross = dx1 * dz2 - dz1 * dx2;
            double dot = dx1 * dx2 + dz1 * dz2;
            kappa[s] = Math.atan2(cross, dot) / (0.5 * (l1 + l2));
            double ux = dx1 / l1 + dx2 / l2;
            double uz = dz1 / l1 + dz2 / l2;
            double ul = Math.hypot(ux, uz);
            if (ul > 1e-9) {
                tx[s] = ux / ul;
                tz[s] = uz / ul;
            }
        }
        double[] kb = new double[m];
        for (int s = 0; s < m; s++) {
            double sum = 0;
            int c = 0;
            for (int q = Math.max(0, s - 4); q <= Math.min(m - 1, s + 4); q++) {
                sum += kappa[q];
                c++;
            }
            kb[s] = sum / c;
        }
        int[] plan = new int[m];
        for (int s = 0; s < m; s++) plan[s] = p[s];
        boolean[] used = new boolean[n * n];
        int st0 = 5;
        while (st0 < m - 5) {
            int lo = st0;
            int hi = st0;
            if (Math.abs(kb[st0]) >= 0.02) {
                int sign = kb[st0] > 0 ? 1 : -1;
                while (hi + 1 < m - 5 && kb[hi + 1] * sign >= 0.02) hi++;
                int apex = lo;
                for (int q = lo; q <= hi; q++) {
                    if (Math.abs(kb[q]) > Math.abs(kb[apex])) apex = q;
                }
                double rate = base * Math.min(1.5, Math.abs(kb[apex]) / 0.05);
                if (phaseHit(p[apex] % n, p[apex] / n, rate, 12, 22)) {
                    swing(n, p, pwl, tx, tz, lo, hi, sign, plan, used);
                }
            } else {
                double u = wave(p[st0] % n, p[st0] / n, 8, 77) - 0.5;
                if (Math.abs(u) >= 0.15) {
                    int sign = u > 0 ? 1 : -1;
                    while (hi + 1 < m - 5 && Math.abs(kb[hi + 1]) < 0.02
                            && (wave(p[hi + 1] % n, p[hi + 1] / n, 8, 77) - 0.5) * sign > 0.15) {
                        hi++;
                    }
                    if (phaseHit(p[st0] % n, p[st0] / n, base * 0.5, 12, 22)) {
                        swing(n, p, pwl, tx, tz, lo, hi, sign, plan, used);
                    }
                }
            }
            st0 = hi + 1;
        }

        boolean[] set = new boolean[n * n];
        int lastX = plan[0] % n;
        int lastZ = plan[0] / n;
        set[lastX + lastZ * n] = true;
        for (int s = 1; s < m; s++) {
            int cx = plan[s] % n;
            int cz = plan[s] / n;
            if (Math.abs(cx - lastX) > 1 || Math.abs(cz - lastZ) > 1) {
                int[] wlAt = new int[n * n];
                drawLine(lastX, lastZ, cx, cz, pwl[s - 1], pwl[s], n, set, wlAt);
            }
            set[cz * n + cx] = true;
            lastX = cx;
            lastZ = cz;
        }
        for (int i = 0; i < n * n; i++) {
            if (!set[i]) continue;
            if (g.frozen[i] || g.catAt(i) == Cat.OTHER) return;
            int wl = pwl[nearestStation(p, i, n)];
            if (!wet(i) && g.top[i] > wl + 4) return;
        }
        for (int s = 0; s < m; s++) {
            int old = p[s];
            if (set[old] || g.frozen[old]) continue;
            int wl = pwl[s];
            while (g.top[old] < wl) g.raise(old, Cat.SAND);
            g.water[old] = -1;
            g.setSurface(old, Cat.SAND);
            lastBars++;
        }
        for (int i = 0; i < n * n; i++) {
            if (!set[i] || wet(i)) continue;
            int wl = pwl[nearestStation(p, i, n)];
            g.lowerTo(i, Math.min(g.top[i], wl - 1));
            g.water[i] = wl;
            g.setSurface(i, Cat.SAND);
            lastBanks++;
        }
        // the channel is the path: stray water beside it silts up, as long as the river stays one piece
        int wetCount = 0;
        for (int i = 0; i < n * n; i++) if (wet(i)) wetCount++;
        int[] q = new int[n * n];
        boolean[] seen = new boolean[n * n];
        for (int i = 0; i < n * n; i++) {
            if (!wet(i) || set[i] || g.frozen[i]) continue;
            int keep = g.water[i];
            g.water[i] = -1;
            int reached = 0;
            java.util.Arrays.fill(seen, false);
            int head = 0;
            int tail = 0;
            q[tail++] = p[0];
            seen[p[0]] = true;
            while (head < tail) {
                int c = q[head++];
                reached++;
                int cx = c % n;
                int cz = c / n;
                for (int k = 0; k < 8; k++) {
                    int nx = cx + DXN[k];
                    int nz = cz + DZN[k];
                    if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
                    int ni = nz * n + nx;
                    if (!wet(ni) || seen[ni]) continue;
                    seen[ni] = true;
                    q[tail++] = ni;
                }
            }
            if (reached < wetCount - 1) {
                g.water[i] = keep;
            } else {
                wetCount--;
            }
        }
    }

    /** Swing the bend arc lo..hi one cell toward its outer side. */
    private void swing(int n, int[] p, int[] pwl, double[] tx, double[] tz, int lo, int hi, int sign,
                       int[] plan, boolean[] used) {
        for (int q = lo; q <= hi; q++) {
            int i = p[q];
            int wl = pwl[q];
            int x = i % n;
            int z = i / n;
            int qnx = (int) Math.round(sign * tz[q]);
            int qnz = (int) Math.round(-sign * tx[q]);
            if (qnx == 0 && qnz == 0) continue;
            int bank = -1;
            int px = x;
            int pz = z;
            for (int step = 1; step <= 4; step++) {
                px += qnx;
                pz += qnz;
                if (px < 1 || pz < 1 || px >= n - 1 || pz >= n - 1) break;
                int pi = pz * n + px;
                if (used[pi] || wet(pi)) break;
                bank = pi;
                break;
            }
            if (bank < 0 || g.frozen[bank]) continue;
            Cat bc = g.catAt(bank);
            if (bc == Cat.OTHER) continue;
            if (bc == Cat.STONE && !phaseHit(x, z, 0.25 * cfg.meanderStrength(), 12, 91)) continue;
            if (g.top[bank] > wl + 4) continue;
            if (used[bank] || used[i]) continue;
            plan[q] = bank;
            used[bank] = true;
            used[i] = true;
        }
    }

    /** The station of the centre line nearest a cell. */
    private static int nearestStation(int[] p, int i, int n) {
        int x = i % n;
        int z = i / n;
        int best = 0;
        int bd = Integer.MAX_VALUE;
        for (int s = 0; s < p.length; s++) {
            int d = Math.abs(p[s] % n - x) + Math.abs(p[s] / n - z);
            if (d < bd) {
                bd = d;
                best = s;
            }
        }
        return best;
    }

    /**
     * Neck cut-off. When two arms of the same river come within a cell or two of each other but
     * are far apart along the channel, the river breaks straight through the neck: the breach is
     * flooded to the channel level, the abandoned loop is sealed with a sand plug at both ends and
     * left standing beside the new channel as an oxbow lake.
     */
    private void oxbow() {
        int n = g.n;
        lastOxbows = 0;
        int[] p = channelStem();
        int m = p.length;
        if (m < 20) return;
        int bestA = -1;
        int bestB = -1;
        double bestD = 6.0;
        for (int a = 2; a < m - 2; a++) {
            for (int b = a + 16; b < m - 2; b++) {
                int ax = p[a] % n;
                int az = p[a] / n;
                int bx = p[b] % n;
                int bz = p[b] / n;
                double d = Math.hypot(ax - bx, az - bz);
                if (d > bestD) continue;
                int wl = Math.min(g.water[p[a]], g.water[p[b]]);
                int steps = (int) Math.ceil(d);
                boolean ok = true;
                for (int k = 0; k <= steps && ok; k++) {
                    double t = steps == 0 ? 0 : (double) k / steps;
                    int x = (int) Math.round(ax + (bx - ax) * t);
                    int z = (int) Math.round(az + (bz - az) * t);
                    if (x < 1 || z < 1 || x >= n - 1 || z >= n - 1) {
                        ok = false;
                        break;
                    }
                    int i = z * n + x;
                    if (g.frozen[i] || g.catAt(i) == Cat.OTHER) ok = false;
                    if (!wet(i) && g.top[i] > wl + 2) ok = false;
                }
                if (!ok) continue;
                bestD = d;
                bestA = a;
                bestB = b;
            }
        }
        if (bestA < 0) return;
        double rate = Math.min(1.0, 0.45 * cfg.strength() * cfg.meanderStrength());
        if (!phaseHit(p[bestA] % n, p[bestA] / n, rate, 10, 55)) return;
        int a = bestA;
        int b = bestB;
        int wl = Math.min(g.water[p[a]], g.water[p[b]]);
        int ax = p[a] % n;
        int az = p[a] / n;
        int bx = p[b] % n;
        int bz = p[b] / n;
        int steps = (int) Math.ceil(Math.hypot(ax - bx, az - bz));
        boolean[] set = new boolean[n * n];
        int[] wlAt = new int[n * n];
        drawLine(ax, az, bx, bz, wl, wl, n, set, wlAt);
        for (int i = 0; i < n * n; i++) {
            if (!set[i] || wet(i)) continue;
            g.lowerTo(i, wl - 1);
            g.water[i] = wl;
            g.setSurface(i, Cat.SAND);
        }
        for (int k : new int[]{a + 1, b - 1}) {
            int c = p[k];
            if (g.frozen[c]) continue;
            while (g.top[c] < wl) g.raise(c, Cat.SAND);
            g.water[c] = -1;
            g.setSurface(c, Cat.SAND);
        }
        for (int k = a + 2; k < b - 1; k++) {
            int c = p[k];
            if (g.frozen[c]) continue;
            if (g.top[c] >= wl) g.lowerTo(c, wl - 1);
            g.water[c] = wl;
        }
        lastOxbows = 1;
    }

    /** Number of necks breached this epoch. */
    public int lastOxbows;

    private boolean narrowWater(int x, int z) {
        int n = g.n;
        int wet = 0, tot = 0;
        for (int dz = -2; dz <= 2; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                int nx = x + dx, nz = z + dz;
                if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
                tot++;
                if (g.water[nz * n + nx] > g.top[nz * n + nx]) wet++;
            }
        }
        return wet * 10 < tot * 7;
    }

    // ------------------------------------------------------------------ coastal

    /** How readily the sea eats a material at the shore: sand fast, rock stubborn. */
    private static double shoreHardness(Cat c) {
        return switch (c) {
            case SAND -> 1.6;
            case SNOW, ICE -> 1.5;
            case GRASS, DIRT, CLAY -> 1.35;
            case GRAVEL -> 1.2;
            case STONE -> 0.15;
            default -> 0.12;
        };
    }

    private static final int OPEN_REACH = 4;
    private static final int[] DX8 = {1, 0, -1, 0, 1, 1, -1, -1};
    private static final int[] DZ8 = {0, 1, 0, -1, 1, -1, 1, -1};

    /** Deepest column a single wave can take: the shore is cut down to just below the water line. */
    private static final int COAST_MAX_BITE = 64;
    /** Wave rays fan out to sea from the water in front of each shore column. */
    private static final int RAY_FAN = 11;
    private static final double RAY_SPREAD = Math.toRadians(30.0);
    private static final double RAY_STEP = 0.5;
    private static final double RAY_LENGTH = 44.0;
    private static final double RAY_REFRACT = 0.6;
    /** Base bite rate per epoch at full wave energy on the softest shore. */
    private static final double COAST_RATE = 0.13;

    /** Wave energy that reached each shore column this epoch (0 = sheltered, 1 = fully exposed). */
    public double[] lastCoastEnergy;
    /** Wave source direction this epoch: index into DX8/DZ8, direction from the shore out to sea. */
    public int lastCoastDir = -1;

    /** True when water at (x,z) is open sea or lake: water runs OPEN_REACH cells in at least half the directions. */
    private boolean openWater(int x, int z) {
        int n = g.n;
        int open = 0;
        for (int k = 0; k < 8; k++) {
            int px = x;
            int pz = z;
            int run = 0;
            for (int step = 1; step <= OPEN_REACH; step++) {
                px += DX8[k];
                pz += DZ8[k];
                if (px < 0 || pz < 0 || px >= n || pz >= n) break;
                int pi = pz * n + px;
                if (g.water[pi] < 0 || g.top[pi] >= g.water[pi]) break;
                run++;
            }
            if (run >= OPEN_REACH) open++;
        }
        return open >= 4;
    }

    /** Fractional-phase strike: each cell moves once every 1/rate epochs, phased by smooth noise so neighbours move together. */
    private boolean phaseHit(int x, int z, double rate, int cell, int salt) {
        if (rate <= 0) return false;
        if (rate >= 1) return true;
        double u = epoch * rate + wave(x, z, cell, salt);
        return (u - Math.floor(u)) < rate;
    }

    /** Water depth at a fractional position; 0 over land or outside the tile. */
    private double depthAt(double px, double pz, int n) {
        int cx = (int) Math.floor(px);
        int cz = (int) Math.floor(pz);
        if (cx < 0 || cz < 0 || cx >= n || cz >= n) return 0;
        int ci = cz * n + cx;
        if (g.water[ci] <= g.top[ci]) return 0;
        return g.water[ci] - g.top[ci];
    }

    /**
     * A wave ray traced back out to sea from a shore point along (dx,dz). It turns toward the
     * shallows as it goes (depth-limited refraction: Snell's law on c ~ sqrt(depth)), so a ray
     * leaving a shore point obliquely is bent round the tip of a headland into its lee. Returns
     * the share of the ray that gets out into open water: 1 when it runs unobstructed to deep
     * water, and a decaying tail when it breaks on land after a long run, because swell wraps
     * around the tip of whatever stopped it.
     */
    private double rayReach(double px, double pz, double dx, double dz, int n) {
        int steps = (int) (RAY_LENGTH / RAY_STEP);
        for (int s = 0; s < steps; s++) {
            px += dx * RAY_STEP;
            pz += dz * RAY_STEP;
            if (px < 0 || pz < 0 || px >= n || pz >= n) return 1.0;
            int cx = (int) px;
            int cz = (int) pz;
            int ci = cz * n + cx;
            if (g.water[ci] <= g.top[ci]) {
                double d = (s + 1) * RAY_STEP;
                return 0.40 * (d / 6.0) * Math.exp(1.0 - d / 6.0);
            }
            double h = g.water[ci] - g.top[ci];
            if (h > 0 && s > 0) {
                double hx = depthAt(px + 0.6, pz, n) - depthAt(px - 0.6, pz, n);
                double hz = depthAt(px, pz + 0.6, n) - depthAt(px, pz - 0.6, n);
                double gx = 0.5 * hx / (1.2 * h);
                double gz = 0.5 * hz / (1.2 * h);
                double dot = gx * dx + gz * dz;
                dx -= RAY_STEP * RAY_REFRACT * (gx - dot * dx);
                dz -= RAY_STEP * RAY_REFRACT * (gz - dot * dz);
                double l = Math.hypot(dx, dz);
                if (l > 0) {
                    dx /= l;
                    dz /= l;
                }
            }
        }
        return 1.0;
    }

    /** Share of the incoming swell that reaches a shore point: a cos^2-weighted fan of refracted rays. */
    private double waveEnergy(double ox, double oz, double sx, double sz, int n) {
        double sum = 0;
        double tot = 0;
        for (int r = 0; r < RAY_FAN; r++) {
            double a = (-1.0 + 2.0 * r / (RAY_FAN - 1)) * RAY_SPREAD;
            double w = Math.cos(a);
            w *= w;
            tot += w;
            double dx = sx * Math.cos(a) - sz * Math.sin(a);
            double dz = sz * Math.cos(a) + sx * Math.sin(a);
            sum += w * rayReach(ox, oz, dx, dz, n);
        }
        return sum / tot;
    }

    /**
     * The sea eats the shore from the open-water side. The swell comes from the direction with
     * the longest open-water fetch off the shore. For each shore column a fan of rays is traced
     * out to sea from the water in front of it, turning toward the shallows as it goes: the
     * share that gets out to open water is the wave energy arriving here. The open coast and
     * the seaward face of a headland take the full swell, so the rock is hit first and holds on
     * through its hardness; rays that bend around the headland tip carry redirected energy on
     * to the sand in its lee, which runs on a slower clock than the exposed beach. A struck
     * column gives way as a whole - cut down to just below the water line - so a cliff steps
     * back one column at a time and a beach retreats into a new curve.
     */
    private void coastal() {
        int n = g.n;
        int dir = -1;
        long best = 0;
        for (int d = 0; d < 8; d++) {
            int dx = DX8[d];
            int dz = DZ8[d];
            long score = 0;
            for (int z = 1; z < n - 1; z++) {
                for (int x = 1; x < n - 1; x++) {
                    int i = z * n + x;
                    if (wet(i) || g.frozen[i]) continue;
                    if (g.top[i] <= g.seaLevel - 8) continue;
                    if (g.catAt(i) == Cat.OTHER) continue;
                    int px = x;
                    int pz = z;
                    for (int step = 0; step < 48; step++) {
                        px += dx;
                        pz += dz;
                        if (px < 0 || pz < 0 || px >= n || pz >= n) break;
                        int pi = pz * n + px;
                        if (g.water[pi] <= g.top[pi]) break;
                        score++;
                    }
                }
            }
            if (score > best) {
                best = score;
                dir = d;
            }
        }
        lastCoastDir = dir;
        if (best == 0) {
            lastCoastEnergy = new double[n * n];
            transport();
            return;
        }
        double sx = DX8[dir];
        double sz = DZ8[dir];
        double sl = Math.hypot(sx, sz);
        sx /= sl;
        sz /= sl;

        double[] energy = new double[n * n];
        int[] wlAt = new int[n * n];
        for (int z = 1; z < n - 1; z++) {
            for (int x = 1; x < n - 1; x++) {
                int i = z * n + x;
                if (wet(i) || g.frozen[i]) continue;
                Cat c = g.catAt(i);
                if (c == Cat.OTHER) continue;
                if (g.top[i] <= g.seaLevel - 8) continue;
                // The open-water cell in front of the shore: prefer the one that faces the swell.
                int fx = -1;
                int fz = -1;
                double face = -2;
                for (int k = 0; k < 8; k++) {
                    int px = x + DX8[k];
                    int pz = z + DZ8[k];
                    if (px < 0 || pz < 0 || px >= n || pz >= n) continue;
                    int pi = pz * n + px;
                    if (g.water[pi] <= g.top[pi] || !openWater(px, pz)) continue;
                    double dot = (DX8[k] * sx + DZ8[k] * sz) / Math.hypot(DX8[k], DZ8[k]);
                    if (dot > face) {
                        face = dot;
                        fx = px;
                        fz = pz;
                        wlAt[i] = g.water[pi];
                    }
                }
                if (fx < 0) continue;
                energy[i] = waveEnergy(fx + 0.5, fz + 0.5, sx, sz, n);
            }
        }
        lastCoastEnergy = energy;
        for (int z = 1; z < n - 1; z++) {
            for (int x = 1; x < n - 1; x++) {
                int i = z * n + x;
                double e = energy[i];
                if (e <= 0) continue;
                Cat c = g.catAt(i);
                int wl = wlAt[i] > 0 ? wlAt[i] : g.seaLevel;

                double rate = COAST_RATE * Math.pow(e, 1.5) * cfg.strength() * cfg.coastalStrength() * shoreHardness(c);
                if (!phaseHit(x, z, rate, 12, 33)) continue;

                int target = wl - 1;
                int bites = 0;
                while (g.top[i] > target && bites < COAST_MAX_BITE) {
                    g.shiftUp(i);
                    bites++;
                }
                g.sed[i] += 1.0;
                if (g.top[i] < wl) {
                    g.water[i] = wl;
                }
            }
        }
        buildNewLand();
        transport();
    }

    /**
     * Deposition builds land back: sand carried along the shore settles where the water is
     * shallow next to the shore, raising bars, spits and beaches out of the water.
     */
    private void buildNewLand() {
        int built = 0;
        int maxBuilt = Math.max(1, g.n / 6);
        for (int z = 1; z < g.n - 1 && built < maxBuilt; z++) {
            for (int x = 1; x < g.n - 1 && built < maxBuilt; x++) {
                int i = z * g.n + x;
                if (!wet(i) || g.frozen[i]) continue;
                if (g.sed[i] < 0.5) continue;
                if (g.water[i] - g.top[i] > 1) continue;
                boolean shore = false;
                for (int k = 0; k < 8; k++) {
                    int nx = x + DX8[k];
                    int nz = z + DZ8[k];
                    if (nx < 0 || nz < 0 || nx >= g.n || nz >= g.n) continue;
                    if (!wet(nz * g.n + nx)) {
                        shore = true;
                        break;
                    }
                }
                if (!shore) continue;
                if (!phaseHit(x, z, 0.30 * cfg.strength() * cfg.coastalStrength(), 17, 88)) continue;
                g.raise(i, Cat.SAND);
                g.sed[i] = Math.max(0.0, g.sed[i] - 1.0);
                built++;
            }
        }
    }

    // -------------------------------------------------------------------- relax

    private void relax() {
        int n = g.n;
        int moves = 0;
        int max = cfg.maxSlopeMoves();
        for (int iter = 0; iter < 12 && moves < max; iter++) {
            boolean any = false;
            for (int z = 1; z < n - 1; z++) {
                for (int x = 1; x < n - 1; x++) {
                    int i = z * n + x;
                    if (g.frozen[i] || wet(i)) continue;
                    Cat c = g.catAt(i);
                    if (c.repose >= 8) continue;
                    for (int k = 0; k < 4; k++) {
                        int ni = (z + DZ4[k]) * n + (x + DX4[k]);
                        if (g.frozen[ni] || wet(ni)) continue;
                        if (g.top[i] - g.top[ni] > c.repose) {
                            // Slumping moves soil, not turf: the grass stays behind, dead.
                            Cat movedCat = (c == Cat.GRASS) ? Cat.DIRT : c;
                            Cat into = g.catAt(ni);
                            g.shiftUp(i);
                            g.raise(ni, movedCat);
                            if (into == Cat.GRASS) g.setSurface(ni, Cat.GRASS);
                            if (into == Cat.DIRT && movedCat == Cat.SAND) g.setSurface(ni, Cat.DIRT);
                            moves++;
                            any = true;
                            break;
                        }
                    }
                    if (moves >= max) break;
                }
            }
            if (!any) break;
        }
    }
}
