package dev.strata.service;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Columns where a player has placed a block. Those columns are left out of the
 * simulation entirely, so builds are never eroded out from under their owners.
 * Each new column is flushed to disk as it is recorded, and save() compacts the
 * file into one line per column.
 */
public final class AuthoredStore {
    private final Path file;
    private final Map<String, Set<Long>> byWorld = new ConcurrentHashMap<>();
    private final Object lock = new Object();
    private BufferedWriter out;

    public AuthoredStore(File file) {
        this.file = file.toPath();
        load();
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /** Records a column and flushes it to the store file at once. */
    public void record(String world, int x, int z) {
        Set<Long> set = byWorld.computeIfAbsent(world, k -> ConcurrentHashMap.newKeySet());
        if (!set.add(key(x, z))) return;
        synchronized (lock) {
            try {
                if (out == null) {
                    if (file.getParent() != null) Files.createDirectories(file.getParent());
                    out = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                }
                out.write(world + " " + x + " " + z);
                out.newLine();
                out.flush();
            } catch (IOException ignored) {
            }
        }
    }

    public boolean touched(String world, int x, int z) {
        Set<Long> s = byWorld.get(world);
        return s != null && s.contains(key(x, z));
    }

    public int size() {
        int n = 0;
        for (Set<Long> s : byWorld.values()) n += s.size();
        return n;
    }

    private void load() {
        if (!Files.exists(file)) return;
        try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.trim().split(" ");
                if (p.length < 3) continue;
                try {
                    int x = Integer.parseInt(p[1]);
                    int z = Integer.parseInt(p[2]);
                    byWorld.computeIfAbsent(p[0], k -> ConcurrentHashMap.newKeySet()).add(key(x, z));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (IOException e) {
            // An unreadable protection list must not stop the plugin from starting.
        }
    }

    /** Rewrites the store compactly (one line per column), replacing the file atomically. */
    public void save() {
        synchronized (lock) {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignored) {
                }
                out = null;
            }
            try {
                if (file.getParent() != null) Files.createDirectories(file.getParent());
                Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
                try (BufferedWriter w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                    for (Map.Entry<String, Set<Long>> e : byWorld.entrySet()) {
                        for (long k : e.getValue()) {
                            w.write(e.getKey());
                            w.write(' ');
                            w.write(Integer.toString((int) (k >> 32)));
                            w.write(' ');
                            w.write(Integer.toString((int) k));
                            w.newLine();
                        }
                    }
                }
                try {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException atomicUnsupported) {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException ignored) {
            }
        }
    }
}
