package com.voipbird.omnicrm.dto;

import java.time.Instant;
import java.util.UUID;

public record AuditView(UUID id, UUID actorId, String action, String entityType, UUID entityId, Instant occurredAt) {
}
