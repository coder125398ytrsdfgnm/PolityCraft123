package dev.politycraft.service;

import dev.politycraft.model.TaskState;

public final class NightRules {
   public static final long DAY_TICKS = 24000L;
   public static final long DUSK_START = 11800L;
   public static final long NIGHT_START = 12542L;
   public static final long NIGHT_END = 23459L;
   public static final double NEAR_TARGET_DISTANCE_SQ = 6.25;
   public static final int BED_SCAN_RADIUS = 44;
   public static final int BED_SLEEP_ATTEMPTS = 5;

   private NightRules() {
   }

   public static long dayTime(long worldTime) {
      return Math.floorMod(worldTime, DAY_TICKS);
   }

   public static boolean isNight(long worldTime) {
      long tod = dayTime(worldTime);
      return tod >= NIGHT_START && tod < NIGHT_END;
   }

   public static boolean isDusk(long worldTime) {
      long tod = dayTime(worldTime);
      return tod >= DUSK_START && tod < NIGHT_START;
   }

   public static boolean isSleepableTime(long worldTime, boolean thundering) {
      return isNight(worldTime) || thundering;
   }

   public static boolean shouldHuddle(boolean hasBed) {
      return !hasBed;
   }

   public static boolean isNearBed(double distanceSq) {
      return distanceSq <= NEAR_TARGET_DISTANCE_SQ;
   }

   public static boolean suppressStuckJump(long worldTime, TaskState state) {
      return isNight(worldTime) && (state == TaskState.SLEEPING || state == TaskState.RETREAT);
   }

   public static boolean suppressStuckJump(long worldTime, boolean thundering, TaskState state) {
      return isSleepableTime(worldTime, thundering) && (state == TaskState.SLEEPING || state == TaskState.RETREAT);
   }

   public static boolean shouldHuddleNearSelf(double distanceSqToShelter) {
      return distanceSqToShelter > 100.0;
   }

   public static boolean isUsableBedApproach(boolean approachExists, boolean approachMarkedBad) {
      return approachExists && !approachMarkedBad;
   }
}
