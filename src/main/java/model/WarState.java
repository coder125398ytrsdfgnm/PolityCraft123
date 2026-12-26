package dev.politycraft.model;

public record WarState(
   long firstPolityId,
   long secondPolityId,
   long attackerId,
   long defenderId,
   int warScore,
   int firstCasualties,
   int secondCasualties,
   int breachedBlocks,
   int chunksAnnexed,
   long startedAt,
   long peaceCooldownUntil
) {
   public WarState {
      if (firstPolityId > secondPolityId) {
         long swap = firstPolityId;
         firstPolityId = secondPolityId;
         secondPolityId = swap;
         int swapCas = firstCasualties;
         firstCasualties = secondCasualties;
         secondCasualties = swapCas;
      }
   }

   public WarState addScore(long sideId, int delta) {
      int signed = sideId == this.attackerId ? delta : -delta;
      int next = Math.max(-200, Math.min(200, this.warScore + signed));
      return new WarState(
         this.firstPolityId,
         this.secondPolityId,
         this.attackerId,
         this.defenderId,
         next,
         this.firstCasualties,
         this.secondCasualties,
         this.breachedBlocks,
         this.chunksAnnexed,
         this.startedAt,
         this.peaceCooldownUntil
      );
   }

   public WarState addCasualty(long victimPolityId) {
      int f = victimPolityId == this.firstPolityId ? this.firstCasualties + 1 : this.firstCasualties;
      int s = victimPolityId == this.secondPolityId ? this.secondCasualties + 1 : this.secondCasualties;
      return new WarState(
         this.firstPolityId,
         this.secondPolityId,
         this.attackerId,
         this.defenderId,
         this.warScore,
         f,
         s,
         this.breachedBlocks,
         this.chunksAnnexed,
         this.startedAt,
         this.peaceCooldownUntil
      );
   }

   public WarState addBreach() {
      return new WarState(
         this.firstPolityId,
         this.secondPolityId,
         this.attackerId,
         this.defenderId,
         this.warScore,
         this.firstCasualties,
         this.secondCasualties,
         this.breachedBlocks + 1,
         this.chunksAnnexed,
         this.startedAt,
         this.peaceCooldownUntil
      );
   }

   public long leadingSide() {
      if (this.warScore > 0) {
         return this.attackerId;
      } else {
         return this.warScore < 0 ? this.defenderId : -1L;
      }
   }
}
