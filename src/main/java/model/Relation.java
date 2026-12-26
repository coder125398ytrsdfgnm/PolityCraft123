package dev.politycraft.model;

public record Relation(long firstPolityId, long secondPolityId, int trust, int tradeVolume, boolean atWar, long peaceCooldownUntil) {
   public Relation {
      if (firstPolityId > secondPolityId) {
         long swap = firstPolityId;
         firstPolityId = secondPolityId;
         secondPolityId = swap;
      }

      trust = Math.max(-100, Math.min(100, trust));
   }

   public Relation(long firstPolityId, long secondPolityId, int trust, int tradeVolume, boolean atWar) {
      this(firstPolityId, secondPolityId, trust, tradeVolume, atWar, 0L);
   }

   public String state() {
      if (this.atWar) {
         return "WAR";
      } else if (this.trust >= 60) {
         return "ALLIED";
      } else if (this.trust >= 30) {
         return "TRADING";
      } else {
         return this.trust <= -40 ? "HOSTILE" : "NEUTRAL";
      }
   }
}
