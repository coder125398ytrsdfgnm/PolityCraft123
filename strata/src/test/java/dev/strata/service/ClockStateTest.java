package dev.strata.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClockStateTest {

    @Test
    void freshStateStartsAtZero(@TempDir Path dir) {
        ClockState c = new ClockState(dir.resolve("clock.txt").toFile());
        assertEquals(0L, c.cursor("world"));
        assertEquals(0, c.sweeps("world"));
        assertEquals(0L, c.epochsRun());
        assertEquals(0L, c.blocksChanged());
        assertEquals(1, c.nextEpoch());
        assertEquals(2, c.nextEpoch());
    }

    @Test
    void advanceWrapsAndCountsSweeps(@TempDir Path dir) {
        ClockState c = new ClockState(dir.resolve("clock.txt").toFile());
        assertEquals(0L, c.advance("world", 4));
        assertEquals(1L, c.advance("world", 4));
        assertEquals(2L, c.advance("world", 4));
        assertEquals(3L, c.advance("world", 4));
        assertEquals(0L, c.cursor("world"));
        assertEquals(1, c.sweeps("world"));
        assertEquals(0L, c.advance("world", 4));
        assertEquals(1, c.sweeps("world"));
        assertEquals(1L, c.cursor("world"));
    }

    @Test
    void survivesRestart(@TempDir Path dir) {
        File f = dir.resolve("clock.txt").toFile();
        ClockState c = new ClockState(f);
        c.advance("world", 9);
        c.advance("world", 9);
        c.advance("world", 9);
        c.nextEpoch();
        c.nextEpoch();
        c.nextEpoch();
        c.record(5, 12);
        c.save();

        ClockState r = new ClockState(f);
        assertEquals(3L, r.cursor("world"));
        assertEquals(0, r.sweeps("world"));
        assertEquals(5L, r.epochsRun());
        assertEquals(12L, r.blocksChanged());
        assertEquals(4, r.nextEpoch());
    }

    @Test
    void worldsAreIndependentAndNamesMayHoldSpaces(@TempDir Path dir) {
        File f = dir.resolve("clock.txt").toFile();
        ClockState c = new ClockState(f);
        c.advance("world", 4);
        c.advance("world", 4);
        c.advance("my world", 4);
        c.save();

        ClockState r = new ClockState(f);
        assertEquals(2L, r.cursor("world"));
        assertEquals(1L, r.cursor("my world"));
    }

    @Test
    void badLinesAreIgnored(@TempDir Path dir) throws IOException {
        Path f = dir.resolve("clock.txt");
        Files.writeString(f, "epoch oops\nworld x y w\ngarbage\nepoch 7\n", StandardCharsets.UTF_8);
        ClockState c = new ClockState(f.toFile());
        assertEquals(8, c.nextEpoch());
        assertEquals(0L, c.cursor("w"));
        assertTrue(Files.exists(f));
    }
}
