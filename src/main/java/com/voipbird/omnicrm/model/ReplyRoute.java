package com.voipbird.omnicrm.model;

import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.enums.IntegrationProvider;

import java.time.Instant;
import java.util.UUID;

/**
 * Derived from a native inbound event, not from a client-supplied recipient.
 */
public record ReplyRoute(UUID eventId, UUID ticketId, UUID departmentId, UUID integrationId,
                         IntegrationProvider provider,
                         Channel channel, String sender, String recipient, String subject, String originalMessageId,
                         Instant receivedAt) {
    @Override
    public String toString() {
        return "ReplyRoute[redacted]";
    }
}
