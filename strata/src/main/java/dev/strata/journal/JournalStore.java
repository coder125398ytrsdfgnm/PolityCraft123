package dev.strata.journal;

import dev.strata.sim.Grid;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * Saves the original blocks of every column erosion is about to change and puts them
 * back on demand. Files live at journal/<world>/<tileCx>_<tileCz>.gz.
 */
public final class JournalStore {
    private static final int LOAD_MARGIN = 1;

    private final Path root;
    private final Logger log;

    public JournalStore(File root, Logger log) {
        this.root = root.toPath();
        this.log = log;
    }

    public static String safeWorld(String world) {
        return world.replaceAll("[^A-Za-z0-9_\\-]", "_");
    }

    public Path worldDir(String world) {
        return root.resolve(safeWorld(world));
    }

    public Path file(String world, int tileCx, int tileCz) {
        return worldDir(world).resolve(tileCx + "_" + tileCz + ".gz");
    }

    public TileJournal load(String world, int tileCx, int tileCz) {
        TileJournal j = TileJournal.load(file(world, tileCx, tileCz));
        return j != null ? j : new TileJournal(tileCx, tileCz);
    }

    public boolean has(String world, int tileCx, int tileCz) {
        return Files.exists(file(world, tileCx, tileCz));
    }

    /**
     * Records the current world blocks of every column the pass is about to change
     * in [x0,x1) x [z0,z1). Call before the changes are written. Columns already in
     * the journal keep their earliest snapshot. Returns the number of columns added.
     */
    public int capture(World w, Grid g, int x0, int z0, int x1, int z1, int tileCx, int tileCz) {
        List<int[]> changed = new ArrayList<>();
        for (int z = z0; z < z1; z++) {
            for (int x = x0; x < x1; x++) {
                int i = z * g.n + x;
                if (g.top[i] == g.top0[i] && g.cat[i] == g.cat0[i] && g.water[i] == g.water0[i]) continue;
                changed.add(new int[]{x, z, i});
            }
        }
        if (changed.isEmpty()) return 0;

        TileJournal journal = load(w.getName(), tileCx, tileCz);
        int added = 0;
        for (int[] c : changed) {
            int x = c[0];
            int z = c[1];
            int i = c[2];
            int wx = g.originX + x;
            int wz = g.originZ + z;
            if (journal.contains(wx, wz)) continue;
            int minY = Math.min(g.top[i], g.top0[i]);
            int maxY = Math.max(Math.max(g.top[i], g.top0[i]), Math.max(g.water[i], g.water0[i]));
            if (maxY < minY) maxY = minY;
            // TerrainIO clears whatever stands on a changed column (trunk, cane, plants), so the
            // snapshot reaches the first air block above the old surface.
            while (maxY + 1 < w.getMaxHeight() && !w.getBlockAt(wx, maxY + 1, wz).getType().isAir()) {
                maxY++;
            }
            String[] states = new String[maxY - minY + 1];
            for (int y = minY; y <= maxY; y++) {
                states[y - minY] = w.getBlockAt(wx, y, wz).getBlockData().getAsString();
            }
            if (journal.put(new TileJournal.ColumnSnap(wx, wz, minY, states))) added++;
        }
        if (added > 0) {
            try {
                journal.save(file(w.getName(), tileCx, tileCz));
            } catch (IOException e) {
                log.warning("Strata journal: could not save tile " + tileCx + "," + tileCz + " in "
                        + w.getName() + ": " + e.getMessage());
            }
        }
        return added;
    }

    /** Tile chunk coordinates that have a journal file in this world. */
    public List<int[]> tiles(String world) {
        List<int[]> out = new ArrayList<>();
        Path dir = worldDir(world);
        if (!Files.isDirectory(dir)) return out;
        try (var stream = Files.list(dir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(".gz")).forEach(p -> {
                String n = p.getFileName().toString();
                int cut = n.lastIndexOf('.');
                String[] p2 = n.substring(0, cut).split("_");
                if (p2.length != 2) return;
                try {
                    out.add(new int[]{Integer.parseInt(p2[0]), Integer.parseInt(p2[1])});
                } catch (NumberFormatException ignored) {
                }
            });
        } catch (IOException e) {
            log.warning("Strata journal: could not list " + dir + ": " + e.getMessage());
        }
        return out;
    }

    /** Total journaled columns in a world. */
    public int columns(String world) {
        int n = 0;
        for (int[] t : tiles(world)) {
            TileJournal j = TileJournal.load(file(world, t[0], t[1]));
            if (j != null) n += j.size();
        }
        return n;
    }

    /**
     * Puts the original blocks of one tile back into the world. Must run on the main
     * thread. Returns the number of blocks written, or -1 when the tile has no journal.
     */
    public int restore(World w, int tileCx, int tileCz, int tileChunks, Plugin ticketOwner) {
        TileJournal journal = TileJournal.load(file(w.getName(), tileCx, tileCz));
        if (journal == null || journal.isEmpty()) return -1;

        List<int[]> chunks = new ArrayList<>();
        for (int dz = -LOAD_MARGIN; dz <= tileChunks; dz++) {
            for (int dx = -LOAD_MARGIN; dx <= tileChunks; dx++) {
                int[] cc = {tileCx + dx, tileCz + dz};
                chunks.add(cc);
                w.addPluginChunkTicket(cc[0], cc[1], ticketOwner);
            }
        }
        try {
            for (int[] cc : chunks) w.getChunkAt(cc[0], cc[1]);
            int blocks = 0;
            for (TileJournal.ColumnSnap c : journal.columns()) {
                for (int k = 0; k < c.states().length; k++) {
                    BlockData want;
                    try {
                        want = Bukkit.createBlockData(c.states()[k]);
                    } catch (IllegalArgumentException e) {
                        continue;
                    }
                    Block b = w.getBlockAt(c.x(), c.minY() + k, c.z());
                    if (!b.getBlockData().equals(want)) {
                        b.setBlockData(want, false);
                        blocks++;
                    }
                }
            }
            return blocks;
        } finally {
            for (int[] cc : chunks) w.removePluginChunkTicket(cc[0], cc[1], ticketOwner);
        }
    }
}
