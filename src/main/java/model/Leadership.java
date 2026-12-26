package dev.politycraft.model;

import java.util.List;
import java.util.UUID;

public record Leadership(long polityId, UUID leaderId, String leaderName, Faction faction, long changedAt, long termEndsAt, List<RulerTrait> traits) {
   public Leadership(long polityId, UUID leaderId, String leaderName, Faction faction, long changedAt, long termEndsAt) {
      this(polityId, leaderId, leaderName, faction, changedAt, termEndsAt, List.of(RulerTrait.TRADITIONALIST));
   }

   public boolean hasTrait(RulerTrait trait) {
      return this.traits != null && this.traits.contains(trait);
   }

   public String traitsCsv() {
      return RulerTrait.toCsv(this.traits);
   }
}
