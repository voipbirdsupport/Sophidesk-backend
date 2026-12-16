package com.voipbird.omnicrm.dto;

import com.voipbird.omnicrm.enums.*;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.UUID;

public final class TicketDtos {
    private TicketDtos() {
    }

    public record Create(@NotNull UUID eventId, @NotNull UUID departmentId, @NotNull Channel channel,
                         @NotBlank @Size(max = 250) String subject, @Size(max = 40) String phone,
                         @Email @Size(max = 254) String email, @Size(max = 250) String contactHandle,
                         @NotBlank @Size(max = 80) String eventType, @Size(max = 250) String fromAddress,
                         @Size(max = 250) String toAddress, @Size(max = 16000) String messageBody,
                         @Pattern(regexp = "[0-9]{3,8}") String agentExtension, @PositiveOrZero Long durationSeconds,
                         @Size(max = 1000) String recordingRef, @NotNull Instant occurredAt) {
        @Override
        public String toString() {
            return "TicketCreate[redacted]";
        }
    }

    public record Update(@NotBlank @Size(max = 250) String subject, @NotNull Priority priority,
                         @NotNull TicketStatus status, UUID assignedUserId, @NotNull @PositiveOrZero Long version) {
    }

    public record PriorityUpdate(@NotNull Priority priority, @NotNull @PositiveOrZero Long version) {
    }

    public record AssignmentUpdate(@NotNull UUID departmentId, UUID assignedUserId,
                                   @NotNull @PositiveOrZero Long version) {
    }

    public record AssignmentOption(UUID id, String displayName, String extension) {
    }

    public record DepartmentOption(UUID id, String name, boolean active) {
    }

    public record LinkPhone(@NotBlank @Size(max = 40) String phone, @NotNull @PositiveOrZero Long version) {
    }

    public record View(UUID id, String subject, Channel channel, String phone, String email, String contactHandle,
                       CustomerType customerType, ClassificationState classificationState, String customerExternalId,
                       String customerName, String customerOwnerExtension, TicketStatus status, Priority priority,
                       UUID departmentId, UUID assignedUserId, Instant createdAt, Instant updatedAt, long version,
                       com.voipbird.omnicrm.model.CustomerProfile customerProfile, String departmentName,
                       String assignedUserName) {
    }

    public record EventView(UUID id, Channel channel, String eventType, String fromAddress, String toAddress,
                            String messageBody, String agentExtension, Long durationSeconds, String recordingRef,
                            Instant occurredAt) {
    }

    public record IngestResult(UUID ticketId, boolean created, boolean taskCreated, UUID eventId, UUID taskId) {
    }

    public record TaskCreate(@NotBlank @Size(max = 250) String title, @Size(max = 4000) String description,
                             UUID assignedUserId, Instant dueAt, Instant remindAt) {
    }

    public record TaskUpdate(@NotBlank @Size(max = 250) String title, @Size(max = 4000) String description,
                             @NotNull TaskStatus status, UUID assignedUserId, Instant dueAt, Instant remindAt,
                             @NotNull @PositiveOrZero Long version) {
    }

    public record TaskView(UUID id, UUID ticketId, UUID communicationEventId, String title, String description,
                           TaskStatus status, UUID assignedUserId, Instant dueAt, Instant remindAt,
                           Instant reminderAcknowledgedAt, Instant createdAt, long version, String assignedUserName) {
    }

    public record OpportunityView(UUID id, UUID ticketId, OpportunityStage stage, UUID ownerId, String notes,
                                  Instant createdAt, long version, String ownerName, String ticketSubject,
                                  String customerName, CustomerType customerType) {
    }

    public record OpportunityUpdate(@NotNull OpportunityStage stage, UUID ownerId, @Size(max = 2000) String notes,
                                    @NotNull @PositiveOrZero Long version) {
    }
}
