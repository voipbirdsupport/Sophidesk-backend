package com.voipbird.omnicrm.dto;

import com.voipbird.omnicrm.enums.Priority;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.Instant;
import java.util.UUID;

public final class TaskReminderDtos {
    private TaskReminderDtos() {
    }

    public record Acknowledge(@NotNull @PositiveOrZero Long version) {
    }

    public record Reminder(UUID taskId, UUID ticketId, UUID departmentId, UUID assignedUserId,
                           String title, Priority priority, Instant dueAt, Instant reminderAt,
                           boolean overdue, long version, String departmentName, String assignedUserName) {
    }
}
