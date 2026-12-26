package dev.politycraft.model;

import java.util.UUID;

public record ElectionRecord(
   long id,
   long polityId,
   long electedAt,
   Faction winningFaction,
   UUID leaderId,
   String leaderName,
   int civicVotes,
   int merchantVotes,
   int wardenVotes,
   String cause
) {
}
