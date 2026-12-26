package dev.strata.service;

import org.bukkit.World;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Admin-marked areas the geological clock leaves alone. Stored as chunk squares:
 * "world chunkX chunkZ radiusChunks".
 */
public final class ProtectedRegions {
    public record Region(String world, int cx, int cz, int radius) {
    }

    private final Path file;
    private final List<Region> regions = new ArrayList<>();

    public ProtectedRegions(File file) {
        this.file = file.toPath();
        load();
    }

    public synchronized void add(String world, int cx, int cz, int radius) {
        regions.add(new Region(world, cx, cz, radius));
        save();
    }

    public synchronized int clear(String world) {
        int before = regions.size();
        regions.removeIf(r -> world == null || r.world().equals(world));
        int removed = before - regions.size();
        save();
        return removed;
    }

    public synchronized List<Region> all() {
        return List.copyOf(regions);
    }

    public synchronized boolean intersects(World world, int tileCx, int tileCz, int tileChunks) {
        String w = world.getName();
        for (Region r : regions) {
            if (!r.world().equals(w)) continue;
            int x0 = tileCx;
            int x1 = tileCx + tileChunks - 1;
            int z0 = tileCz;
            int z1 = tileCz + tileChunks - 1;
            int rx0 = r.cx() - r.radius();
            int rx1 = r.cx() + r.radius();
            int rz0 = r.cz() - r.radius();
            int rz1 = r.cz() + r.radius();
            if (x0 <= rx1 && x1 >= rx0 && z0 <= rz1 && z1 >= rz0) return true;
        }
        return false;
    }

    public synchronized int size() {
        return regions.size();
    }

    private void load() {
        if (!Files.exists(file)) return;
        try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.trim().split(" ");
                if (p.length < 4) continue;
                try {
                    regions.add(new Region(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                            Integer.parseInt(p[3])));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
    }

    private void save() {
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            try (BufferedWriter w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                for (Region r : regions) {
                    w.write(r.world() + " " + r.cx() + " " + r.cz() + " " + r.radius());
                    w.newLine();
                }
            }
        } catch (IOException ignored) {
        }
    }
}
