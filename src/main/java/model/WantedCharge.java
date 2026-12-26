package dev.politycraft.model;

import java.util.UUID;

public record WantedCharge(long polityId, UUID playerId, OffenseType offense, int count) {
}
