package dev.strata.sim;

import java.util.Arrays;
import java.util.PriorityQueue;

/**
 * Priority-flood drainage: every cell gets a downstream neighbour and an
 * upstream catchment size. This is what turns a height field into a river network.
 */
public final class Hydro {
    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1};
    private static final int[] DZ = {0, 0, 1, -1, 1, -1, 1, -1};

    private Hydro() {
    }

    public static void compute(Grid g) {
        int n = g.n;
        int total = n * n;
        Arrays.fill(g.flowTo, -1);
        Arrays.fill(g.acc, 1.0);
        Arrays.fill(g.sed, 0.0);

        boolean[] done = new boolean[total];
        int[] elev = new int[total];
        PriorityQueue<Long> open = new PriorityQueue<>();

        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                if (x == 0 || z == 0 || x == n - 1 || z == n - 1) {
                    int i = z * n + x;
                    done[i] = true;
                    elev[i] = g.top[i] + 512;
                    open.add(((long) elev[i] << 20) | i);
                }
            }
        }

        int filled = 0;
        while (!open.isEmpty()) {
            long key = open.poll();
            int i = (int) (key & 0xFFFFF);
            g.order[filled++] = i;
            int x = i % n;
            int z = i / n;
            for (int k = 0; k < 8; k++) {
                int nx = x + DX[k];
                int nz = z + DZ[k];
                if (nx < 0 || nz < 0 || nx >= n || nz >= n) continue;
                int ni = nz * n + nx;
                if (done[ni]) continue;
                done[ni] = true;
                int e = Math.max(elev[i], g.top[ni] + 512);
                elev[ni] = e;
                g.flowTo[ni] = i;
                open.add(((long) e << 20) | ni);
            }
        }

        for (int k = total - 1; k >= 0; k--) {
            int i = g.order[k];
            int f = g.flowTo[i];
            if (f >= 0) g.acc[f] += g.acc[i];
        }
    }
}
