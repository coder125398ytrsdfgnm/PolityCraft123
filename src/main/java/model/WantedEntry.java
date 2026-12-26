package dev.politycraft.model;

import java.util.UUID;

public record WantedEntry(long polityId, UUID playerId, long expiresAt) {
}
