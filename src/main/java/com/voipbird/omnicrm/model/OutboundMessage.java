package com.voipbird.omnicrm.model;

import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.enums.OutboundStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Persistent outbound queue projection. Secrets are never persisted in the queue.
 */
public record OutboundMessage(UUID id, UUID ticketId, UUID inboundEventId, UUID integrationId, UUID requestedBy,
                              Channel channel, IntegrationProvider provider, String sender, String recipient,
                              String subject, String replyToMessageId, String body,
                              OutboundStatus status, String providerMessageId, String failureCode, UUID eventId,
                              UUID leaseToken, Instant createdAt, Instant updatedAt) {
    @Override
    public String toString() {
        return "OutboundMessage[" + id + "," + status + "]";
    }
}
