package dev.politycraft.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ChunkPosTest {
   @Test
   void packUnpackRoundTripsAcrossPositiveAndNegativeCoordinates() {
      int[][] samples = {
         {0, 0}, {1, 1}, {-1, -1}, {11, 5}, {49, -25}, {13, -27}, {-67, 52}, {-1089, 827}, {100000, -100000}, {Integer.MAX_VALUE, Integer.MIN_VALUE}
      };
      for (int[] sample : samples) {
         long packed = ChunkPos.pack(sample[0], sample[1]);
         assertEquals(sample[0], ChunkPos.unpackX(packed), "x of " + sample[0] + "," + sample[1]);
         assertEquals(sample[1], ChunkPos.unpackZ(packed), "z of " + sample[0] + "," + sample[1]);
      }
   }

   @Test
   void packedValueMatchesRecordHelper() {
      ChunkPos pos = new ChunkPos(java.util.UUID.randomUUID(), -1089, 827);
      assertEquals(ChunkPos.pack(-1089, 827), pos.packed());
   }

   @Test
   void adjacentOnlyCountsOrthogonalNeighbours() {
      ChunkPos pos = new ChunkPos(java.util.UUID.randomUUID(), 10, 10);
      assertTrue(pos.adjacentTo(11, 10));
      assertTrue(pos.adjacentTo(9, 10));
      assertTrue(pos.adjacentTo(10, 11));
      assertTrue(pos.adjacentTo(10, 9));
      assertFalse(pos.adjacentTo(11, 11));
      assertFalse(pos.adjacentTo(10, 10));
      assertFalse(pos.adjacentTo(12, 10));
   }

   @Test
   void chebyshevDistanceUsesTheLargestAxis() {
      ChunkPos pos = new ChunkPos(java.util.UUID.randomUUID(), 0, 0);
      assertEquals(3, pos.chebyshevDistance(3, -2));
      assertEquals(2, pos.chebyshevDistance(-1, 2));
      assertEquals(0, pos.chebyshevDistance(0, 0));
   }
}
