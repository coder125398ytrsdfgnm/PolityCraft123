package dev.politycraft.model;

import java.util.Locale;

public enum CitizenTrait {
   LAWFUL("Lawful", 0, -2, 0.45, false),
   SHREWD("Shrewd", 0, 0, 1.05, false),
   HOTHEAD("Hothead", 1, 1, 1.35, true),
   RECKLESS("Reckless", 1, 2, 1.55, true);

   private final String label;
   private final int baselineGrudgeDelta;
   private final int postSentenceGrudgeDelta;
   private final double offenseWeight;
   private final boolean canEscalateLethal;

   CitizenTrait(String label, int baselineGrudgeDelta, int postSentenceGrudgeDelta, double offenseWeight, boolean canEscalateLethal) {
      this.label = label;
      this.baselineGrudgeDelta = baselineGrudgeDelta;
      this.postSentenceGrudgeDelta = postSentenceGrudgeDelta;
      this.offenseWeight = offenseWeight;
      this.canEscalateLethal = canEscalateLethal;
   }

   public String label() {
      return this.label;
   }

   public int baselineGrudgeDelta() {
      return this.baselineGrudgeDelta;
   }

   public int postSentenceGrudgeDelta() {
      return this.postSentenceGrudgeDelta;
   }

   public double offenseWeight() {
      return this.offenseWeight;
   }

   public boolean canEscalateLethal() {
      return this.canEscalateLethal;
   }

   public int grudgeAfterSentence(int currentGrudge, int offenseHeat) {
      if (this == LAWFUL) {
         return 0;
      }

      int extra = offenseHeat >= 2 ? 1 : 0;
      return Math.max(0, Math.min(10, currentGrudge + this.postSentenceGrudgeDelta + extra));
   }

   public boolean allowsManslaughter(int grudge) {
      return this.canEscalateLethal && grudge >= 4;
   }

   public static CitizenTrait fromString(String raw) {
      if (raw != null && !raw.isBlank()) {
         try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
         } catch (IllegalArgumentException ignored) {
            return null;
         }
      } else {
         return null;
      }
   }

   public static CitizenTrait pickDeterministic(long seed) {
      int bucket = (int)Math.floorMod(seed, 10L);
      if (bucket <= 3) {
         return LAWFUL;
      } else if (bucket <= 6) {
         return SHREWD;
      } else {
         return bucket <= 8 ? HOTHEAD : RECKLESS;
      }
   }
}
