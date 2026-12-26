package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RepairJobExpiryTest {
   private static final long TIMEOUT_MS = 600_000L;
   private static final long NOW = 10_000_000L;

   @Test
   void repairJobWithNoProgressPastTimeoutExpires() {
      long createdAt = NOW - TIMEOUT_MS - 1L;
      assertTrue(ConstructionService.shouldExpireRepairJob("repair", 0, 1, createdAt, 0L, NOW, TIMEOUT_MS));
   }

   @Test
   void freshRepairJobDoesNotExpire() {
      long createdAt = NOW - 1_000L;
      assertFalse(ConstructionService.shouldExpireRepairJob("repair", 0, 1, createdAt, 0L, NOW, TIMEOUT_MS));
   }

   @Test
   void repairJobWithRecentProgressDoesNotExpire() {
      long createdAt = NOW - TIMEOUT_MS * 3L;
      long lastProgress = NOW - 1_000L;
      assertFalse(ConstructionService.shouldExpireRepairJob("repair", 0, 1, createdAt, lastProgress, NOW, TIMEOUT_MS));
   }

   @Test
   void repairJobLosesProgressTimestampWhenStale() {
      long createdAt = NOW - TIMEOUT_MS * 3L;
      long lastProgress = NOW - TIMEOUT_MS - 1L;
      assertTrue(ConstructionService.shouldExpireRepairJob("repair", 0, 1, createdAt, lastProgress, NOW, TIMEOUT_MS));
   }

   @Test
   void nonRepairBlueprintsAreNeverExpiredHere() {
      long createdAt = NOW - TIMEOUT_MS * 10L;
      assertFalse(ConstructionService.shouldExpireRepairJob("cottage", 0, 1, createdAt, 0L, NOW, TIMEOUT_MS));
      assertFalse(ConstructionService.shouldExpireRepairJob("lumberyard", 0, 1, createdAt, 0L, NOW, TIMEOUT_MS));
   }

   @Test
   void completedRepairJobIsNotExpired() {
      long createdAt = NOW - TIMEOUT_MS * 10L;
      assertFalse(ConstructionService.shouldExpireRepairJob("repair", 1, 1, createdAt, 0L, NOW, TIMEOUT_MS));
   }
}
