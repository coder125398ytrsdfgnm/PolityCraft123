package dev.politycraft.qa;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.service.NightRules;
import org.junit.jupiter.api.Test;

class P02NightSleepTest {
   @Test
   void nightCoversTheWholeNightForACitizenWithABed() {
      assertTrue(NightRules.isSleepableTime(18_000L, false));
      assertTrue(NightRules.isSleepableTime(12_542L, false));
      assertTrue(NightRules.isSleepableTime(23_458L, false));
   }

   @Test
   void daytimeIsNotSleepableWithoutAStorm() {
      assertFalse(NightRules.isSleepableTime(0L, false));
      assertFalse(NightRules.isSleepableTime(6_000L, false));
      assertFalse(NightRules.isSleepableTime(12_541L, false));
      assertFalse(NightRules.isSleepableTime(23_459L, false));
   }

   @Test
   void stormMakesAnyTimeSleepable() {
      assertTrue(NightRules.isSleepableTime(0L, true));
      assertTrue(NightRules.isSleepableTime(6_000L, true));
   }

   @Test
   void nightWrapsAcrossWholeDays() {
      for (long day = 0; day < 5; day++) {
         long base = day * NightRules.DAY_TICKS;
         assertTrue(NightRules.isNight(base + 18_000L));
         assertFalse(NightRules.isNight(base + 1_000L));
         assertFalse(NightRules.isNight(base + 24_000L));
      }
   }

   @Test
   void bedReachIsTwoAndAHalfBlocks() {
      assertTrue(NightRules.isNearBed(NightRules.NEAR_TARGET_DISTANCE_SQ));
      assertFalse(NightRules.isNearBed(NightRules.NEAR_TARGET_DISTANCE_SQ + 0.0001));
      assertFalse(NightRules.isNearBed(6.5 * 6.5));
   }

   @Test
   void onlyBedlessCitizensFallBackToHuddling() {
      assertFalse(NightRules.shouldHuddle(true));
      assertTrue(NightRules.shouldHuddle(false));
   }

   @Test
   void duskPrecedesNightWithoutOverlap() {
      assertTrue(NightRules.isDusk(NightRules.NIGHT_START - 1L));
      assertFalse(NightRules.isDusk(NightRules.NIGHT_START));
      assertFalse(NightRules.isNight(NightRules.DUSK_START));
      assertFalse(NightRules.isDusk(NightRules.DUSK_START - 1L));
   }
}
