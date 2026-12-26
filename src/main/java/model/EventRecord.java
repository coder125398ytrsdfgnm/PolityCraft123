package dev.politycraft.model;

public record EventRecord(long id, long polityId, String code, String payload, long createdAt) {
}
