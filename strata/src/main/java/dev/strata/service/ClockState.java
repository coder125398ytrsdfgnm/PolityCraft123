package dev.strata.service;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The clock's state on disk: where each world's cursor sits in its sweep,
 * how far the epoch counter has got, and the cumulative totals. Written
 * atomically after every tile so a restart picks up where it left off.
 */
public final class ClockState {
    private final Path file;
    private long epoch;
    private long epochsRun;
    private long blocksChanged;
    private final Map<String, long[]> worlds = new LinkedHashMap<>();

    public ClockState(File file) {
        this.file = file.toPath();
        load();
    }

    /** Next epoch number for the per-cell random draw. */
    public synchronized int nextEpoch() {
        epoch++;
        return (int) epoch;
    }

    /** Cursor of the next tile to visit in this world. */
    public synchronized long cursor(String world) {
        long[] w = worlds.get(world);
        return w == null ? 0L : w[0];
    }

    /** Sweeps completed in this world. */
    public synchronized int sweeps(String world) {
        long[] w = worlds.get(world);
        return w == null ? 0 : (int) w[1];
    }

    /** Returns the cursor to visit now and moves the cursor to the next tile. */
    public synchronized long advance(String world, int total) {
        long[] w = worlds.computeIfAbsent(world, k -> new long[2]);
        long c = w[0];
        w[0] = (c + 1) % total;
        if (w[0] == 0) w[1]++;
        return c;
    }

    public synchronized void record(int epochs, int changed) {
        epochsRun += epochs;
        blocksChanged += changed;
    }

    public synchronized long epochsRun() {
        return epochsRun;
    }

    public synchronized long blocksChanged() {
        return blocksChanged;
    }

    public synchronized void save() {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            try (BufferedWriter w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                w.write("epoch " + epoch);
                w.newLine();
                w.write("epochs " + epochsRun);
                w.newLine();
                w.write("changed " + blocksChanged);
                w.newLine();
                for (Map.Entry<String, long[]> e : worlds.entrySet()) {
                    w.write("world " + e.getValue()[0] + " " + e.getValue()[1] + " " + e.getKey());
                    w.newLine();
                }
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
        }
    }

    private void load() {
        if (!Files.exists(file)) return;
        try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                String[] p = line.split(" ", 4);
                try {
                    switch (p[0]) {
                        case "epoch" -> epoch = Long.parseLong(p[1]);
                        case "epochs" -> epochsRun = Long.parseLong(p[1]);
                        case "changed" -> blocksChanged = Long.parseLong(p[1]);
                        case "world" -> {
                            if (p.length == 4) {
                                worlds.put(p[3], new long[]{Long.parseLong(p[1]), Long.parseLong(p[2])});
                            }
                        }
                        default -> {
                        }
                    }
                } catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
    }
}
