package dev.strata.bridge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettlementClaimsTest {

    @Test
    void parsesTerritoryAndBoxes() {
        SettlementClaims c = new SettlementClaims();
        c.publish("PolityCraft", String.join("\n",
                "T world 8 -29 1 Wortley",
                "T world 9 -29 1 Wortley",
                "S world 100 200 110 210 1 house#1",
                "F world 120 200 140 220 2 farm#2"));
        assertEquals(2, c.territoryChunks());
        assertEquals(1, c.structureCount());
        assertEquals(1, c.farmlandCount());
        assertEquals(1, c.sourceCount());
        assertTrue(c.isTerritory("world", 8 * 16, -29 * 16));
        assertTrue(c.isTerritory("world", 9 * 16 + 15, -29 * 16 + 15));
        assertFalse(c.isTerritory("world", 10 * 16, -29 * 16));
        assertFalse(c.isTerritory("world_nether", 8 * 16, -29 * 16));
    }

    @Test
    void boxEdgesAreInclusiveAndClosed() {
        SettlementClaims c = new SettlementClaims();
        c.publish("p", "S world 100 200 110 210 1 house#1");
        assertEquals("structure", c.protectionReason("world", 100, 200, true, true));
        assertEquals("structure", c.protectionReason("world", 110, 210, true, true));
        assertEquals("structure", c.protectionReason("world", 105, 205, true, true));
        assertNull(c.protectionReason("world", 99, 200, true, true));
        assertNull(c.protectionReason("world", 100, 199, true, true));
        assertNull(c.protectionReason("world", 111, 210, true, true));
        assertNull(c.protectionReason("world", 110, 211, true, true));
        assertNull(c.protectionReason("world", 105, 205, true, false));
        assertTrue(c.isInBox("world", 105, 205));
    }

    @Test
    void boxesIndexAcrossChunkBoundariesIncludingNegativeCoordinates() {
        SettlementClaims c = new SettlementClaims();
        c.publish("p", "S world -20 -20 20 20 1 keep#1");
        assertEquals("structure", c.protectionReason("world", -20, -20, true, true));
        assertEquals("structure", c.protectionReason("world", -16, -16, true, true));
        assertEquals("structure", c.protectionReason("world", -1, -1, true, true));
        assertEquals("structure", c.protectionReason("world", 0, 0, true, true));
        assertEquals("structure", c.protectionReason("world", 15, 15, true, true));
        assertEquals("structure", c.protectionReason("world", 16, 16, true, true));
        assertEquals("structure", c.protectionReason("world", 20, 20, true, true));
        assertNull(c.protectionReason("world", -21, 0, true, true));
        assertNull(c.protectionReason("world", 21, 0, true, true));
        assertNull(c.protectionReason("world", 0, -21, true, true));
        assertNull(c.protectionReason("world", 0, 21, true, true));
    }

    @Test
    void territoryAndStructureTakeTheirSwitches() {
        SettlementClaims c = new SettlementClaims();
        c.publish("p", "T world 1 1 1 Wortley\nT world 5 5 1 Wortley\nS world 80 80 82 82 1 house#1");
        int tx = 1 * 16 + 3;
        int tz = 1 * 16 + 3;
        assertEquals("territory", c.protectionReason("world", tx, tz, true, true));
        assertNull(c.protectionReason("world", tx, tz, false, true));
        assertNull(c.protectionReason("world", tx, tz, false, false));
        assertEquals("structure", c.protectionReason("world", 81, 81, true, true));
        assertEquals("territory", c.protectionReason("world", 81, 81, true, false));
        assertNull(c.protectionReason("world", 81, 81, false, false));
    }

    @Test
    void structureInsideTerritoryReportsBoxFirst() {
        SettlementClaims c = new SettlementClaims();
        c.publish("p", "T world 5 5 1 Wortley\nS world 80 80 82 82 1 house#1");
        assertEquals("structure", c.protectionReason("world", 81, 81, true, true));
    }

    @Test
    void republishReplacesAndClearRemoves() {
        SettlementClaims c = new SettlementClaims();
        c.publish("PolityCraft", "T world 1 1 1 a\nT world 2 2 1 a\nS world 10 10 12 12 1 h#1");
        assertEquals(2, c.territoryChunks());
        c.publish("PolityCraft", "T world 3 3 1 a");
        assertEquals(1, c.territoryChunks());
        assertEquals(0, c.structureCount());
        assertFalse(c.isTerritory("world", 16, 16));
        assertTrue(c.isTerritory("world", 48, 48));
        c.clear("PolityCraft");
        assertEquals(0, c.territoryChunks());
        assertEquals(0, c.sourceCount());
        assertNull(c.protectionReason("world", 48, 48, true, true));
    }

    @Test
    void sourcesMergeAndClearIndependently() {
        SettlementClaims c = new SettlementClaims();
        c.publish("A", "T world 1 1 1 a\nS world 0 0 2 2 1 ha");
        c.publish("B", "T world 1 1 2 b\nT world 2 2 2 b\nF world 10 10 20 20 2 fb");
        assertEquals(2, c.sourceCount());
        assertEquals(2, c.territoryChunks());
        assertEquals(1, c.structureCount());
        assertEquals(1, c.farmlandCount());
        assertEquals("farmland", c.protectionReason("world", 15, 15, true, true));
        c.clear("A");
        assertEquals(1, c.sourceCount());
        assertEquals(2, c.territoryChunks());
        assertNull(c.protectionReason("world", 1, 1, true, true));
        assertEquals("farmland", c.protectionReason("world", 15, 15, true, true));
    }

    @Test
    void malformedLinesAreSkippedAndTheRestApplies() {
        SettlementClaims c = new SettlementClaims();
        c.publish("p", String.join("\r\n",
                "# a comment",
                "",
                "T world notanumber 2 1 a",
                "T world 4 4 1 a",
                "S world 1 2 3 4 1",             // missing label field
                "S world 1 2 3 4 notlong 1 label", // bad polity id: line is skipped by the catch
                "S world 50 50 52 52 3 house#3",
                "garbage line here",
                "F world 60 60 62 62 4 farm#4"));
        assertEquals(1, c.territoryChunks());
        assertEquals(1, c.structureCount());
        assertEquals(1, c.farmlandCount());
        assertTrue(c.isTerritory("world", 64, 64));
        assertEquals("structure", c.protectionReason("world", 51, 51, true, true));
        assertEquals("farmland", c.protectionReason("world", 61, 61, true, true));
    }

    @Test
    void nullOrEmptyPayloadClearsTheSource() {
        SettlementClaims c = new SettlementClaims();
        c.publish("p", "T world 1 1 1 a");
        c.publish("p", null);
        assertEquals(0, c.territoryChunks());
        c.publish("q", "");
        assertEquals(0, c.territoryChunks());
        assertEquals(0, c.structureCount());
    }

    @Test
    void boxIndexStaysCorrectAtScale() {
        SettlementClaims c = new SettlementClaims();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            int x = i * 37 - 4000;
            int z = i * 53 - 6000;
            sb.append("S world ").append(x).append(' ').append(z).append(' ')
                    .append(x + 4).append(' ').append(z + 3).append(" 1 b#").append(i).append('\n');
        }
        c.publish("p", sb.toString());
        assertEquals(400, c.structureCount());
        assertEquals("structure", c.protectionReason("world", 0 * 37 - 4000, 0 * 53 - 6000, true, true));
        assertEquals("structure", c.protectionReason("world", 200 * 37 - 4000 + 4, 200 * 53 - 6000 + 3, true, true));
        assertNull(c.protectionReason("world", 200 * 37 - 4000 + 5, 200 * 53 - 6000, true, true));
        assertNull(c.protectionReason("world", 0, 0, true, true));
    }

    @Test
    void sourceSummaryReportsCounts() {
        SettlementClaims c = new SettlementClaims();
        c.publish("PolityCraft", "T world 1 1 1 a\nS world 0 0 1 1 1 h\nF world 9 9 12 12 1 f");
        assertEquals("1 chunks, 1 structures, 1 farmland boxes", c.sourceSummary().get("PolityCraft"));
    }
}
