package dev.strata.journal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TileJournalTest {
    @Test
    void firstSnapshotOfAColumnWins() {
        TileJournal j = new TileJournal(0, 0);
        assertTrue(j.put(new TileJournal.ColumnSnap(5, 9, 60, new String[]{"minecraft:grass_block", "minecraft:dirt"})));
        assertFalse(j.put(new TileJournal.ColumnSnap(5, 9, 58, new String[]{"minecraft:sand"})));
        assertEquals(1, j.size());
        TileJournal.ColumnSnap c = j.columns().iterator().next();
        assertEquals(60, c.minY());
        assertEquals("minecraft:grass_block", c.states()[0]);
    }

    @Test
    void roundTripsThroughTextIncludingNegativeCoordinatesAndBlockStates() {
        TileJournal j = new TileJournal(-4, 8);
        j.put(new TileJournal.ColumnSnap(10, 20, 60, new String[]{"minecraft:grass_block", "minecraft:dirt", "minecraft:stone"}));
        j.put(new TileJournal.ColumnSnap(-3, -7, 0, new String[]{"minecraft:oak_fence[east=true,north=false]", "minecraft:air"}));
        TileJournal k = TileJournal.parse(j.serialize());
        assertNotNull(k);
        assertEquals(-4, k.tileCx());
        assertEquals(8, k.tileCz());
        assertEquals(2, k.size());
        TileJournal.ColumnSnap fence = null;
        for (TileJournal.ColumnSnap c : k.columns()) if (c.x() == -3 && c.z() == -7) fence = c;
        assertNotNull(fence);
        assertEquals(0, fence.minY());
        assertEquals(1, fence.maxY());
        assertEquals("minecraft:oak_fence[east=true,north=false]", fence.states()[0]);
    }

    @Test
    void savesAndLoadsGzip(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("journal").resolve("0_0.gz");
        TileJournal j = new TileJournal(0, 0);
        j.put(new TileJournal.ColumnSnap(1, 2, 40, new String[]{"minecraft:sand"}));
        j.save(file);
        assertTrue(Files.exists(file));
        TileJournal back = TileJournal.load(file);
        assertNotNull(back);
        assertTrue(back.contains(1, 2));
        assertEquals(1, back.size());
    }

    @Test
    void missingOrCorruptFilesAreNull() throws Exception {
        assertNull(TileJournal.load(Path.of("does-not-exist.gz")));
        assertNull(TileJournal.parse("garbage"));
        assertNull(TileJournal.parse("STRATA-JOURNAL 1 0 0\nC not a number\n"));
    }

    @Test
    void safeWorldNamesHaveNoPathSeparators() {
        assertEquals("world_nether", JournalStore.safeWorld("world_nether"));
        assertEquals("a_b", JournalStore.safeWorld("a/b"));
        assertFalse(JournalStore.safeWorld("../x").contains("/"));
    }
}
