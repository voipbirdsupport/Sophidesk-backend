package com.voipbird.omnicrm.dto;

import com.voipbird.omnicrm.enums.ClassificationState;
import com.voipbird.omnicrm.enums.CustomerType;

import java.time.Instant;
import java.util.UUID;

public final class CallFollowupDtos {
    private CallFollowupDtos() {
    }

    public record Followup(UUID eventId, UUID ticketId, UUID taskId, UUID recipientUserId, String phone,
                           String customerName, CustomerType customerType, ClassificationState classificationState,
                           String eventType, String agentExtension, Instant createdAt) {
    }

    public record Acknowledgment(boolean acknowledged) {
    }
}
