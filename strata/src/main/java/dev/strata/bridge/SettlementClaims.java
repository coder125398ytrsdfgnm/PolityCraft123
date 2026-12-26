package dev.strata.bridge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Settlement claims published by other plugins (PolityCraft is the first one).
 *
 * Wire format, one claim per line, spaces never appear inside a field:
 * <pre>
 * T &lt;world&gt; &lt;chunkX&gt; &lt;chunkZ&gt; &lt;polityId&gt; &lt;label&gt;      claimed settlement territory
 * S &lt;world&gt; &lt;minX&gt; &lt;minZ&gt; &lt;maxX&gt; &lt;maxZ&gt; &lt;polityId&gt; &lt;label&gt;  built structure footprint
 * F &lt;world&gt; &lt;minX&gt; &lt;minZ&gt; &lt;maxX&gt; &lt;maxZ&gt; &lt;polityId&gt; &lt;label&gt;  farmland footprint
 * </pre>
 * Territory is matched per chunk; structures and farmland are matched per column
 * inside their bounding box. Each source replaces its previous claims atomically.
 * Boxes are indexed per chunk so a column lookup only tests the boxes that can
 * actually contain it.
 */
public final class SettlementClaims {
    public record Box(String world, int minX, int minZ, int maxX, int maxZ, long polityId, String kind, String label) {
        public boolean contains(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }
    }

    private record SourceClaims(
            Map<String, Set<Long>> territoryChunks,
            Map<String, Map<Long, List<Box>>> boxesByChunk,
            int structureCount,
            int farmlandCount
    ) {
        static final SourceClaims EMPTY = new SourceClaims(Map.of(), Map.of(), 0, 0);
    }

    private final Map<String, SourceClaims> bySource = new ConcurrentHashMap<>();
    private volatile SourceClaims merged = SourceClaims.EMPTY;

    private static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    private static void indexBox(Map<String, Map<Long, List<Box>>> index, Box box) {
        Map<Long, List<Box>> chunks = index.computeIfAbsent(box.world(), k -> new HashMap<>());
        int cx0 = box.minX() >> 4;
        int cx1 = box.maxX() >> 4;
        int cz0 = box.minZ() >> 4;
        int cz1 = box.maxZ() >> 4;
        for (int cz = cz0; cz <= cz1; cz++) {
            for (int cx = cx0; cx <= cx1; cx++) {
                chunks.computeIfAbsent(chunkKey(cx, cz), k -> new ArrayList<>()).add(box);
            }
        }
    }

    public void publish(String source, String payload) {
        SourceClaims parsed = parse(payload);
        if (parsed == null) {
            parsed = SourceClaims.EMPTY;
        }
        bySource.put(source, parsed);
        rebuildMerged();
    }

    public void clear(String source) {
        bySource.remove(source);
        rebuildMerged();
    }

    private void rebuildMerged() {
        Map<String, Set<Long>> territory = new HashMap<>();
        Map<String, Map<Long, List<Box>>> boxesByChunk = new HashMap<>();
        int sc = 0;
        int fc = 0;
        for (SourceClaims s : bySource.values()) {
            for (Map.Entry<String, Set<Long>> e : s.territoryChunks().entrySet()) {
                territory.computeIfAbsent(e.getKey(), k -> new HashSet<>()).addAll(e.getValue());
            }
            for (Map.Entry<String, Map<Long, List<Box>>> e : s.boxesByChunk().entrySet()) {
                Map<Long, List<Box>> into = boxesByChunk.computeIfAbsent(e.getKey(), k -> new HashMap<>());
                for (Map.Entry<Long, List<Box>> c : e.getValue().entrySet()) {
                    into.computeIfAbsent(c.getKey(), k -> new ArrayList<>()).addAll(c.getValue());
                }
            }
            sc += s.structureCount();
            fc += s.farmlandCount();
        }
        merged = new SourceClaims(territory, boxesByChunk, sc, fc);
    }

    private static SourceClaims parse(String payload) {
        if (payload == null) {
            return SourceClaims.EMPTY;
        }
        Map<String, Set<Long>> territory = new HashMap<>();
        Map<String, Map<Long, List<Box>>> boxesByChunk = new HashMap<>();
        int sc = 0;
        int fc = 0;
        for (String raw : payload.split("\\R")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] p = line.split("\\s+");
            try {
                if ((p[0].equals("S") || p[0].equals("F")) && p.length >= 8) {
                    long polityId = Long.parseLong(p[6]);
                    Box box = new Box(p[1], Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                            Integer.parseInt(p[4]), Integer.parseInt(p[5]), polityId, p[0], p[7]);
                    indexBox(boxesByChunk, box);
                    if (p[0].equals("S")) sc++;
                    else fc++;
                } else if (p[0].equals("T") && p.length >= 6) {
                    int cx = Integer.parseInt(p[2]);
                    int cz = Integer.parseInt(p[3]);
                    territory.computeIfAbsent(p[1], k -> new HashSet<>()).add(chunkKey(cx, cz));
                }
            } catch (NumberFormatException ignored) {
                // A malformed line is skipped; the rest of the snapshot still applies.
            }
        }
        return new SourceClaims(territory, boxesByChunk, sc, fc);
    }

    /** True when the column is a claimed settlement chunk. */
    public boolean isTerritory(String world, int x, int z) {
        Set<Long> chunks = merged.territoryChunks.get(world);
        return chunks != null && chunks.contains(chunkKey(x >> 4, z >> 4));
    }

    private Box findBox(String world, int x, int z) {
        Map<Long, List<Box>> chunks = merged.boxesByChunk.get(world);
        if (chunks == null) {
            return null;
        }
        List<Box> candidates = chunks.get(chunkKey(x >> 4, z >> 4));
        if (candidates == null) {
            return null;
        }
        for (Box b : candidates) {
            if (b.contains(x, z)) {
                return b;
            }
        }
        return null;
    }

    /** True when the column falls inside a structure or farmland box. */
    public boolean isInBox(String world, int x, int z) {
        return findBox(world, x, z) != null;
    }

    /**
     * @return "territory", "structure", "farmland" or null if the column is not
     * protected by any settlement claim under the supplied switches.
     */
    public String protectionReason(String world, int x, int z, boolean protectTerritory, boolean protectBoxes) {
        if (protectBoxes) {
            Box box = findBox(world, x, z);
            if (box != null) {
                return box.kind().equals("F") ? "farmland" : "structure";
            }
        }
        if (protectTerritory && isTerritory(world, x, z)) {
            return "territory";
        }
        return null;
    }

    public int territoryChunks() {
        int total = 0;
        for (Set<Long> set : merged.territoryChunks.values()) {
            total += set.size();
        }
        return total;
    }

    public int structureCount() {
        return merged.structureCount;
    }

    public int farmlandCount() {
        return merged.farmlandCount;
    }

    public int sourceCount() {
        return bySource.size();
    }

    public Map<String, String> sourceSummary() {
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, SourceClaims> e : bySource.entrySet()) {
            SourceClaims s = e.getValue();
            int chunks = 0;
            for (Set<Long> set : s.territoryChunks().values()) {
                chunks += set.size();
            }
            out.put(e.getKey(), chunks + " chunks, " + s.structureCount() + " structures, "
                    + s.farmlandCount() + " farmland boxes");
        }
        return Collections.unmodifiableMap(out);
    }
}
