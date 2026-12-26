package dev.strata.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthoredStoreTest {

    @Test
    void recordedColumnsAreWrittenAtOnceAndSurviveACrashReload(@TempDir Path dir) throws Exception {
        File f = dir.resolve("authored.txt").toFile();
        AuthoredStore s = new AuthoredStore(f);
        s.record("world", 10, 20);
        s.record("world", 10, 20);
        s.record("world", -5, -7);
        s.record("world_nether", 1, 2);
        assertEquals(3, s.size());
        List<String> lines = Files.readAllLines(f.toPath());
        assertEquals(3, lines.size());
        assertEquals("world 10 20", lines.get(0));
        AuthoredStore reloaded = new AuthoredStore(f);
        assertEquals(3, reloaded.size());
        assertTrue(reloaded.touched("world", 10, 20));
        assertTrue(reloaded.touched("world", -5, -7));
        assertTrue(reloaded.touched("world_nether", 1, 2));
        assertFalse(reloaded.touched("world", 5, 7));
    }

    @Test
    void saveCompactsAndLeavesNoTempFile(@TempDir Path dir) throws Exception {
        File f = dir.resolve("authored.txt").toFile();
        AuthoredStore s = new AuthoredStore(f);
        for (int i = 0; i < 40; i++) s.record("world", i, i);
        s.record("world", 0, 0);
        s.save();
        assertEquals(40, Files.readAllLines(f.toPath()).size());
        assertFalse(Files.exists(dir.resolve("authored.txt.tmp")));
        AuthoredStore reloaded = new AuthoredStore(f);
        assertEquals(40, reloaded.size());
        assertTrue(reloaded.touched("world", 39, 39));
        assertFalse(reloaded.touched("world", 40, 40));
    }

    @Test
    void missingFileStartsEmptyAndMalformedLinesAreIgnored(@TempDir Path dir) throws Exception {
        File f = dir.resolve("authored.txt").toFile();
        assertEquals(0, new AuthoredStore(f).size());
        Files.write(f.toPath(), List.of("world 1", "world a b", "world 3 4"));
        AuthoredStore s = new AuthoredStore(f);
        assertEquals(1, s.size());
        assertTrue(s.touched("world", 3, 4));
    }
}
