package dev.strata.service;

import dev.strata.StrataPlugin;
import dev.strata.bridge.TerrainChange;
import dev.strata.bridge.TerrainChangeBatch;
import dev.strata.sim.Epoch;
import dev.strata.sim.Grid;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The geological clock. One tile at a time, paced by epoch-seconds, wandering a
 * square around the world spawn. Runs whether or not anyone is nearby, and only
 * ever touches chunks that already exist. Cursor, epoch counter and totals are
 * persisted by {@link ClockState}, so a restart resumes the sweep.
 */
public final class EpochWorker {
    public record Tile(int cx, int cz) {
    }

    public record Stats(int changed, int epochs) {
    }

    /** Read-only snapshot of the clock for /strata status. */
    public record ClockView(int cursor, int total, int sweeps, int nextCx, int nextCz, int waitSeconds,
                            boolean busy, int lastCx, int lastCz, int lastWrites, long lastMs,
                            long lastFinishedAt) {
    }

    private static final int INNER_OFFSET = 16;
    private static final int MARGIN_CHUNKS = 1;
    private static final long STUCK_MS = 180_000L;

    private final StrataPlugin plugin;
    private boolean busy;
    private long busySince;
    private long busyGeneration;
    private volatile boolean paused;
    private long lastRun;
    private int worldIndex;
    private volatile Tile lastTile;
    private volatile int lastWrites;
    private volatile long lastMs;
    private volatile long lastFinishedAt;

    public EpochWorker(StrataPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 20L);
    }

    public boolean paused() {
        return paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public List<World> worlds() {
        StrataConfig cfg = plugin.strataConfig();
        List<World> out = new ArrayList<>();
        if (cfg.worlds.isEmpty()) {
            for (World w : Bukkit.getWorlds()) {
                if (w.getEnvironment() == World.Environment.NORMAL) out.add(w);
            }
        } else {
            for (String name : cfg.worlds) {
                World w = Bukkit.getWorld(name);
                if (w != null) out.add(w);
            }
        }
        return out;
    }

    private void tick() {
        StrataConfig cfg = plugin.strataConfig();
        if (!cfg.enabled || paused) return;
        long now = System.currentTimeMillis();
        if (busy) {
            if (now - busySince < STUCK_MS) return;
            plugin.getLogger().warning("Strata clock: a tile has been running for " + (now - busySince)
                    + " ms, releasing the clock");
            busy = false;
        }
        if (now - lastRun < cfg.epochSeconds * 1000L) return;

        List<World> worlds = worlds();
        if (worlds.isEmpty()) return;
        World world = worlds.get(Math.floorMod(worldIndex++, worlds.size()));
        Tile t = nextTile(world, cfg);
        if (t == null) return;
        if (plugin.protectedRegions().intersects(world, t.cx(), t.cz(), cfg.tileChunks)) return;
        if (!generated(world, t.cx(), t.cz(), cfg.tileChunks)) return;

        busy = true;
        busySince = now;
        long generation = ++busyGeneration;
        lastRun = now;
        try {
            processAsync(world, t.cx(), t.cz(), cfg.epochsPerVisit, () -> {
                if (busyGeneration == generation) busy = false;
            });
        } catch (Throwable ex) {
            busy = false;
            plugin.getLogger().warning("Strata tile " + t.cx() + "," + t.cz() + " could not start: " + ex);
        }
    }

    private Tile nextTile(World world, StrataConfig cfg) {
        int side = cfg.sides();
        int perSide = side * 2 + 1;
        int total = perSide * perSide;
        long c = plugin.clock().advance(world.getName(), total);
        plugin.clock().save();
        int ix = (int) (c % perSide) - side;
        int iz = (int) (c / perSide) - side;
        int centerCx = world.getSpawnLocation().getBlockX() >> 4;
        int centerCz = world.getSpawnLocation().getBlockZ() >> 4;
        return new Tile(centerCx + ix * cfg.tileChunks, centerCz + iz * cfg.tileChunks);
    }

    /** The clock tile that contains a chunk: same spawn-aligned grid the clock walks. */
    public static Tile tileAt(World world, int chunkX, int chunkZ, int tileChunks) {
        int centerCx = world.getSpawnLocation().getBlockX() >> 4;
        int centerCz = world.getSpawnLocation().getBlockZ() >> 4;
        int ix = Math.floorDiv(chunkX - centerCx, tileChunks);
        int iz = Math.floorDiv(chunkZ - centerCz, tileChunks);
        return new Tile(centerCx + ix * tileChunks, centerCz + iz * tileChunks);
    }

    /** Where the clock is and how the last pass went. */
    public ClockView view(World world) {
        StrataConfig cfg = plugin.strataConfig();
        int side = cfg.sides();
        int perSide = side * 2 + 1;
        int total = perSide * perSide;
        int cursor = (int) (plugin.clock().cursor(world.getName()) % total);
        int ix = cursor % perSide - side;
        int iz = cursor / perSide - side;
        int centerCx = world.getSpawnLocation().getBlockX() >> 4;
        int centerCz = world.getSpawnLocation().getBlockZ() >> 4;
        long waitMs = cfg.epochSeconds * 1000L - (System.currentTimeMillis() - lastRun);
        int wait = (int) Math.max(0L, (waitMs + 999L) / 1000L);
        Tile lt = lastTile;
        return new ClockView(cursor, total, plugin.clock().sweeps(world.getName()),
                centerCx + ix * cfg.tileChunks, centerCz + iz * cfg.tileChunks, wait, busy,
                lt == null ? 0 : lt.cx(), lt == null ? 0 : lt.cz(), lastWrites, lastMs, lastFinishedAt);
    }

    private boolean generated(World w, int cx, int cz, int tileChunks) {
        for (int dz = -MARGIN_CHUNKS; dz <= tileChunks; dz++) {
            for (int dx = -MARGIN_CHUNKS; dx <= tileChunks; dx++) {
                if (!w.isChunkGenerated(cx + dx, cz + dz)) return false;
            }
        }
        return true;
    }

    private void processAsync(World world, int tileCx, int tileCz, int epochs, Runnable done) {
        int chunks = plugin.strataConfig().tileChunks + 2 * MARGIN_CHUNKS;
        int originCx = tileCx - MARGIN_CHUNKS;
        int originCz = tileCz - MARGIN_CHUNKS;

        List<int[]> coords = new ArrayList<>(chunks * chunks);
        for (int dz = 0; dz < chunks; dz++) {
            for (int dx = 0; dx < chunks; dx++) {
                coords.add(new int[]{originCx + dx, originCz + dz});
            }
        }
        for (int[] c : coords) world.addPluginChunkTicket(c[0], c[1], plugin);

        List<CompletableFuture<Chunk>> futures = new ArrayList<>(coords.size());
        for (int[] c : coords) futures.add(world.getChunkAtAsync(c[0], c[1], false));

        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).whenComplete((v, err) -> {
            if (!plugin.isEnabled()) {
                for (int[] c : coords) world.removePluginChunkTicket(c[0], c[1], plugin);
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                try {
                    if (err != null) {
                        plugin.getLogger().warning("Strata tile " + tileCx + "," + tileCz
                                + " failed to load: " + err.getMessage());
                    } else {
                        Stats s = runTile(world, tileCx, tileCz, chunks, epochs);
                        plugin.record(s);
                    }
                } catch (Throwable t) {
                    plugin.getLogger().warning("Strata tile " + tileCx + "," + tileCz + " failed: " + t);
                } finally {
                    for (int[] c : coords) world.removePluginChunkTicket(c[0], c[1], plugin);
                    done.run();
                }
            });
        });
    }

    /** Runs one tile synchronously. Call on the main thread. */
    public Stats processNow(World world, int tileCx, int tileCz, int epochs) {
        int chunks = plugin.strataConfig().tileChunks + 2 * MARGIN_CHUNKS;
        int originCx = tileCx - MARGIN_CHUNKS;
        int originCz = tileCz - MARGIN_CHUNKS;
        int[][] coords = new int[chunks * chunks][2];
        int k = 0;
        for (int dz = 0; dz < chunks; dz++) {
            for (int dx = 0; dx < chunks; dx++) {
                coords[k++] = new int[]{originCx + dx, originCz + dz};
            }
        }
        for (int[] c : coords) world.addPluginChunkTicket(c[0], c[1], plugin);
        try {
            for (int[] c : coords) world.getChunkAt(c[0], c[1]);
            return runTile(world, tileCx, tileCz, chunks, epochs);
        } finally {
            for (int[] c : coords) world.removePluginChunkTicket(c[0], c[1], plugin);
        }
    }

    private Stats runTile(World world, int tileCx, int tileCz, int chunks, int epochs) {
        long started = System.nanoTime();
        StrataConfig cfg = plugin.strataConfig();
        int originCx = tileCx - MARGIN_CHUNKS;
        int originCz = tileCz - MARGIN_CHUNKS;
        Grid g = TerrainIO.read(world, originCx, originCz, chunks,
                cfg.respectPlayerBlocks ? plugin.authored() : null,
                plugin.claims(), cfg.protectTerritory, cfg.protectStructures);
        long seed = world.getSeed() ^ 0x5DEECE66DL;
        for (int e = 0; e < epochs; e++) {
            new Epoch(g, cfg.epochConfig(), seed, plugin.clock().nextEpoch()).run();
        }
        if (plugin.journalEnabled()) {
            try {
                int captured = plugin.journal().capture(world, g, INNER_OFFSET, INNER_OFFSET,
                        g.n - INNER_OFFSET, g.n - INNER_OFFSET, tileCx, tileCz);
                if (captured > 0) {
                    plugin.getLogger().info("Strata journal: tile " + tileCx + "," + tileCz
                            + " recorded " + captured + " original column(s)");
                }
            } catch (Throwable t) {
                plugin.getLogger().warning("Strata journal: capture failed for tile " + tileCx + "," + tileCz
                        + ": " + t);
            }
        }
        List<TerrainChange> changes = new ArrayList<>();
        int changed = TerrainIO.apply(world, g, INNER_OFFSET, INNER_OFFSET, g.n - INNER_OFFSET, g.n - INNER_OFFSET, changes);
        long ms = (System.nanoTime() - started) / 1_000_000L;
        lastTile = new Tile(tileCx, tileCz);
        lastWrites = changed;
        lastMs = ms;
        lastFinishedAt = System.currentTimeMillis();
        plugin.getLogger().info("Strata: tile " + tileCx + "," + tileCz + " epochs=" + epochs
                + " changed=" + changed + " protectedColumns=" + g.claimProtected + " (" + ms + " ms)");
        TerrainChangeBatch batch = new TerrainChangeBatch(world.getName(), tileCx, tileCz, epochs,
                changed, g.claimProtected, List.copyOf(changes));
        plugin.fireTerrainChanged(batch);
        return new Stats(changed, epochs);
    }
}
