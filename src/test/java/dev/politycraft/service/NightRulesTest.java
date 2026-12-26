package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.TaskState;
import org.junit.jupiter.api.Test;

class NightRulesTest {
   @Test
   void dayTimeWrapsAcrossDayCycle() {
      assertEquals(0L, NightRules.dayTime(0L));
      assertEquals(0L, NightRules.dayTime(24000L));
      assertEquals(500L, NightRules.dayTime(24_500L));
      assertEquals(23_999L, NightRules.dayTime(-1L));
   }

   @Test
   void nightWindowStartsAt12542AndEndsAt23459() {
      assertFalse(NightRules.isNight(12_541L));
      assertTrue(NightRules.isNight(12_542L));
      assertTrue(NightRules.isNight(18_000L));
      assertTrue(NightRules.isNight(23_458L));
      assertFalse(NightRules.isNight(23_459L));
      assertFalse(NightRules.isNight(0L));
      assertTrue(NightRules.isNight(24_000L + 12_542L));
      assertFalse(NightRules.isNight(24_000L + 12_541L));
   }

   @Test
   void duskWindowEndsWhenNightStarts() {
      assertFalse(NightRules.isDusk(11_799L));
      assertTrue(NightRules.isDusk(11_800L));
      assertTrue(NightRules.isDusk(12_541L));
      assertFalse(NightRules.isDusk(12_542L));
      assertFalse(NightRules.isDusk(0L));
   }

   @Test
   void sleepableTimeIsNightOrThunderstorm() {
      assertFalse(NightRules.isSleepableTime(6_000L, false));
      assertTrue(NightRules.isSleepableTime(6_000L, true));
      assertTrue(NightRules.isSleepableTime(12_542L, false));
      assertFalse(NightRules.isSleepableTime(23_459L, false));
      assertTrue(NightRules.isSleepableTime(23_459L, true));
   }

   @Test
   void huddleOnlyWithoutABed() {
      assertFalse(NightRules.shouldHuddle(true));
      assertTrue(NightRules.shouldHuddle(false));
   }

   @Test
   void nearBedThresholdIsTwoAndAHalfBlocksSquared() {
      assertEquals(6.25, NightRules.NEAR_TARGET_DISTANCE_SQ);
      assertTrue(NightRules.isNearBed(0.0));
      assertTrue(NightRules.isNearBed(6.25));
      assertFalse(NightRules.isNearBed(6.2501));
   }

   @Test
   void bedScanRadiusAndAttemptsMatchService() {
      assertEquals(44, NightRules.BED_SCAN_RADIUS);
      assertEquals(5, NightRules.BED_SLEEP_ATTEMPTS);
   }

   @Test
   void suppressStuckJumpOnlyAtNightWhileSleeping() {
      assertTrue(NightRules.suppressStuckJump(18_000L, TaskState.SLEEPING));
      assertTrue(NightRules.suppressStuckJump(12_542L, TaskState.SLEEPING));
      assertTrue(NightRules.suppressStuckJump(23_458L, TaskState.SLEEPING));
      assertTrue(NightRules.suppressStuckJump(18_000L, TaskState.RETREAT));
      assertFalse(NightRules.suppressStuckJump(6_000L, TaskState.SLEEPING));
      assertFalse(NightRules.suppressStuckJump(6_000L, TaskState.RETREAT));
      assertFalse(NightRules.suppressStuckJump(23_459L, TaskState.SLEEPING));
      assertFalse(NightRules.suppressStuckJump(18_000L, TaskState.IDLE));
      assertFalse(NightRules.suppressStuckJump(18_000L, TaskState.MOVE_TO_WORK));
      assertFalse(NightRules.suppressStuckJump(18_000L, TaskState.COMBAT));
      assertFalse(NightRules.suppressStuckJump(18_000L, null));
   }

   @Test
   void huddleNearSelfOnlyBeyondTenBlocks() {
      assertFalse(NightRules.shouldHuddleNearSelf(0.0));
      assertFalse(NightRules.shouldHuddleNearSelf(100.0));
      assertTrue(NightRules.shouldHuddleNearSelf(100.0001));
      assertTrue(NightRules.shouldHuddleNearSelf(400.0));
   }

   @Test
   void usableBedApproachRequiresExistingAndNotBad() {
      assertTrue(NightRules.isUsableBedApproach(true, false));
      assertFalse(NightRules.isUsableBedApproach(true, true));
      assertFalse(NightRules.isUsableBedApproach(false, false));
      assertFalse(NightRules.isUsableBedApproach(false, true));
   }

   @Test
   void stormSuppressesStuckJumpDuringDaySleep() {
      assertTrue(NightRules.suppressStuckJump(6_000L, true, TaskState.SLEEPING));
      assertTrue(NightRules.suppressStuckJump(6_000L, true, TaskState.RETREAT));
      assertFalse(NightRules.suppressStuckJump(6_000L, false, TaskState.SLEEPING));
      assertFalse(NightRules.suppressStuckJump(6_000L, true, TaskState.IDLE));
   }
}
