package dev.politycraft.model;

import java.util.UUID;

public record Polity(
   long id,
   String name,
   UUID worldId,
   int centerChunkX,
   int centerChunkZ,
   int radiusChunks,
   UUID founderId,
   Heraldry heraldry,
   long treasury,
   SettlementTier tier,
   long createdAt
) {
   public Polity(long id, String name, UUID worldId, int centerChunkX, int centerChunkZ, int radiusChunks, UUID founderId, Heraldry heraldry, long treasury) {
      this(id, name, worldId, centerChunkX, centerChunkZ, radiusChunks, founderId, heraldry, treasury, SettlementTier.SETTLEMENT, System.currentTimeMillis());
   }

   public Polity withHeraldry(Heraldry newHeraldry) {
      return new Polity(
         this.id,
         this.name,
         this.worldId,
         this.centerChunkX,
         this.centerChunkZ,
         this.radiusChunks,
         this.founderId,
         newHeraldry,
         this.treasury,
         this.tier,
         this.createdAt
      );
   }

   public Polity withName(String newName) {
      return new Polity(
         this.id,
         newName,
         this.worldId,
         this.centerChunkX,
         this.centerChunkZ,
         this.radiusChunks,
         this.founderId,
         this.heraldry,
         this.treasury,
         this.tier,
         this.createdAt
      );
   }

   public Polity withTier(SettlementTier newTier) {
      return new Polity(
         this.id,
         this.name,
         this.worldId,
         this.centerChunkX,
         this.centerChunkZ,
         this.radiusChunks,
         this.founderId,
         this.heraldry,
         this.treasury,
         newTier,
         this.createdAt
      );
   }

   public Polity withRadius(int newRadius) {
      return new Polity(
         this.id,
         this.name,
         this.worldId,
         this.centerChunkX,
         this.centerChunkZ,
         newRadius,
         this.founderId,
         this.heraldry,
         this.treasury,
         this.tier,
         this.createdAt
      );
   }

   public Polity withTreasury(long newTreasury) {
      return new Polity(
         this.id,
         this.name,
         this.worldId,
         this.centerChunkX,
         this.centerChunkZ,
         this.radiusChunks,
         this.founderId,
         this.heraldry,
         newTreasury,
         this.tier,
         this.createdAt
      );
   }

   public Polity withCreatedAt(long newCreatedAt) {
      return new Polity(
         this.id,
         this.name,
         this.worldId,
         this.centerChunkX,
         this.centerChunkZ,
         this.radiusChunks,
         this.founderId,
         this.heraldry,
         this.treasury,
         this.tier,
         newCreatedAt
      );
   }
}
