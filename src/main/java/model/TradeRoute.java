package dev.politycraft.model;

import java.util.UUID;

public record TradeRoute(
   long id,
   long sourcePolityId,
   long targetPolityId,
   String resource,
   int batchSize,
   boolean active,
   UUID courierId,
   String state,
   int completedVolume,
   long lastDispatchAt
) {
   public TradeRoute withDispatch(UUID newCourierId, long at) {
      return new TradeRoute(
         this.id, this.sourcePolityId, this.targetPolityId, this.resource, this.batchSize, this.active, newCourierId, "IN_TRANSIT", this.completedVolume, at
      );
   }

   public TradeRoute withCompleted(int delivered, long at) {
      return new TradeRoute(
         this.id,
         this.sourcePolityId,
         this.targetPolityId,
         this.resource,
         this.batchSize,
         this.active,
         null,
         "IDLE",
         Math.min(1000000, this.completedVolume + delivered),
         at
      );
   }

   public TradeRoute withState(String newState, UUID newCourierId) {
      return new TradeRoute(
         this.id,
         this.sourcePolityId,
         this.targetPolityId,
         this.resource,
         this.batchSize,
         this.active,
         newCourierId,
         newState,
         this.completedVolume,
         this.lastDispatchAt
      );
   }
}
