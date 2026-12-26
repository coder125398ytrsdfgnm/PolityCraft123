package dev.politycraft.model;

public record Treaty(long firstPolityId, long secondPolityId, String kind, long formedAt, long expiresAt) {
   public static final String TRADE_PACT = "TRADE_PACT";
   public static final String NON_AGGRESSION = "NON_AGGRESSION";
   public static final String ALLIANCE = "ALLIANCE";

   public Treaty {
      if (firstPolityId > secondPolityId) {
         long swap = firstPolityId;
         firstPolityId = secondPolityId;
         secondPolityId = swap;
      }
   }

   public boolean active(long now) {
      return this.expiresAt <= 0L || this.expiresAt > now;
   }
}
