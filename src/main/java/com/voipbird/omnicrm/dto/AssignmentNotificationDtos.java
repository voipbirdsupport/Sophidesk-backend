package com.voipbird.omnicrm.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AssignmentNotificationDtos {
    private AssignmentNotificationDtos() {
    }

    public record Item(UUID id, UUID ticketId, UUID recipientUserId, String subject, String status, String channel,
                       Instant createdAt, Instant readAt) {
    }

    public record Summary(long unreadCount, List<Item> items) {
    }

    public record ReadResult(int updated) {
    }
}
