package com.voipbird.omnicrm.dto;

import com.voipbird.omnicrm.enums.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class InboxDtos {
    private InboxDtos() {
    }

    public record Reply(@NotNull UUID requestId, @NotNull UUID inboundEventId,
                        @NotBlank @Size(max = 16000) String body) {
        @Override
        public String toString() {
            return "Reply[redacted]";
        }
    }

    public record Conversation(UUID ticketId, String subject, String customerName, String phone, String email,
                               CustomerType customerType, TicketStatus status, Priority priority, UUID departmentId,
                               Channel latestChannel,
                               Instant lastActivity, String preview, long openTasks, String departmentName,
                               UUID assignedUserId, String assignedUserName) {
    }

    public record ReplyTarget(UUID inboundEventId, UUID integrationId, IntegrationProvider provider, Channel channel,
                              String sender, String recipient, Instant receivedAt, boolean replyWindowOpen) {
    }

    public record OutboundView(UUID id, UUID ticketId, UUID inboundEventId, UUID integrationId, Channel channel,
                               IntegrationProvider provider, String sender, String recipient, String subject,
                               String body, OutboundStatus status,
                               String deliveryStatus, String failureCode, UUID eventId, Instant createdAt,
                               Instant updatedAt) {
    }

    public record PendingEmail(String reference, UUID departmentId, String sender, String subject, Instant receivedAt,
                               String status, String departmentName) {
    }
}
