package dev.politycraft.model;

import java.util.List;
import java.util.UUID;

public record BuildJob(
   long id,
   long polityId,
   UUID worldId,
   String blueprint,
   StructureKind kind,
   int siteX,
   int siteY,
   int siteZ,
   List<BlockTask> plan,
   int nextBlock,
   long createdAt,
   String facing,
   String siteSign,
   String scaffolding,
   Long upgradeFootprintId
) {
   public BuildJob(
      long id,
      long polityId,
      UUID worldId,
      String blueprint,
      StructureKind kind,
      int siteX,
      int siteY,
      int siteZ,
      List<BlockTask> plan,
      int nextBlock,
      long createdAt
   ) {
      this(id, polityId, worldId, blueprint, kind, siteX, siteY, siteZ, plan, nextBlock, createdAt, "SOUTH", null, null, null);
   }

   public BuildJob withProgress(int progress) {
      return new BuildJob(
         this.id,
         this.polityId,
         this.worldId,
         this.blueprint,
         this.kind,
         this.siteX,
         this.siteY,
         this.siteZ,
         this.plan,
         progress,
         this.createdAt,
         this.facing,
         this.siteSign,
         this.scaffolding,
         this.upgradeFootprintId
      );
   }

   public BuildJob withMeta(String facing, String siteSign, String scaffolding, Long upgradeFootprintId) {
      return new BuildJob(
         this.id,
         this.polityId,
         this.worldId,
         this.blueprint,
         this.kind,
         this.siteX,
         this.siteY,
         this.siteZ,
         this.plan,
         this.nextBlock,
         this.createdAt,
         facing,
         siteSign,
         scaffolding,
         upgradeFootprintId
      );
   }
}
