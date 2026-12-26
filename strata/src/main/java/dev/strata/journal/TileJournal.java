package dev.strata.journal;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The original (pre-Strata) blocks of the columns erosion has changed in one tile.
 * One journal per tile; the first snapshot of a column wins, so the file always
 * holds the terrain as it was before Strata first touched it.
 */
public final class TileJournal {
    public static final String MAGIC = "STRATA-JOURNAL";
    public static final int FORMAT = 1;

    public record ColumnSnap(int x, int z, int minY, String[] states) {
        public int maxY() {
            return minY + states.length - 1;
        }
    }

    private final int tileCx;
    private final int tileCz;
    private final Map<Long, ColumnSnap> columns = new LinkedHashMap<>();

    public TileJournal(int tileCx, int tileCz) {
        this.tileCx = tileCx;
        this.tileCz = tileCz;
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    public int tileCx() {
        return tileCx;
    }

    public int tileCz() {
        return tileCz;
    }

    public boolean isEmpty() {
        return columns.isEmpty();
    }

    public int size() {
        return columns.size();
    }

    public boolean contains(int x, int z) {
        return columns.containsKey(key(x, z));
    }

    /** Adds a column snapshot unless the column is already journaled (first snapshot wins). */
    public boolean put(ColumnSnap snap) {
        if (snap == null || snap.states() == null || snap.states().length == 0) return false;
        return columns.putIfAbsent(key(snap.x(), snap.z()), snap) == null;
    }

    public Collection<ColumnSnap> columns() {
        return columns.values();
    }

    public String serialize() {
        StringBuilder sb = new StringBuilder(columns.size() * 128);
        sb.append(MAGIC).append(' ').append(FORMAT).append(' ').append(tileCx).append(' ').append(tileCz).append('\n');
        for (ColumnSnap c : columns.values()) {
            sb.append('C').append(' ').append(c.x()).append(' ').append(c.z()).append(' ').append(c.minY());
            for (String s : c.states()) sb.append(' ').append(s);
            sb.append('\n');
        }
        return sb.toString();
    }

    public static TileJournal parse(String text) {
        BufferedReader r = new BufferedReader(new java.io.StringReader(text));
        TileJournal out = null;
        try {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isBlank()) continue;
                String[] p = line.trim().split(" ");
                if (out == null) {
                    if (!MAGIC.equals(p[0]) || p.length < 4) return null;
                    out = new TileJournal(Integer.parseInt(p[2]), Integer.parseInt(p[3]));
                    continue;
                }
                if (!"C".equals(p[0]) || p.length < 5) return null;
                int x = Integer.parseInt(p[1]);
                int z = Integer.parseInt(p[2]);
                int minY = Integer.parseInt(p[3]);
                String[] states = new String[p.length - 4];
                System.arraycopy(p, 4, states, 0, states.length);
                out.put(new ColumnSnap(x, z, minY, states));
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
        return out;
    }

    public static TileJournal load(Path file) {
        if (!Files.exists(file)) return null;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return parse(sb.toString());
        } catch (IOException e) {
            return null;
        }
    }

    public void save(Path file) throws IOException {
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(
                new GZIPOutputStream(Files.newOutputStream(tmp)), StandardCharsets.UTF_8))) {
            w.write(serialize());
        }
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static List<ColumnSnap> copy(Collection<ColumnSnap> in) {
        return new ArrayList<>(in);
    }
}
