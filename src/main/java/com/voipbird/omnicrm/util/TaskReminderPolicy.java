package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.enums.TaskStatus;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public final class TaskReminderPolicy {
    private TaskReminderPolicy() {
    }

    public static boolean active(TaskStatus status) {
        return status == TaskStatus.OPEN || status == TaskStatus.IN_PROGRESS;
    }

    public static Instant effectiveAt(Instant remindAt, Instant dueAt) {
        return remindAt == null ? dueAt : remindAt;
    }

    public static boolean valid(Instant remindAt, Instant dueAt) {
        return remindAt == null || dueAt == null || !remindAt.isAfter(dueAt);
    }

    public static boolean resetRequired(Instant oldReminder, Instant newReminder, Instant oldDue, Instant newDue,
                                        UUID oldAssignee, UUID newAssignee, TaskStatus oldStatus, TaskStatus newStatus) {
        return !Objects.equals(oldReminder, newReminder) || !Objects.equals(oldDue, newDue)
                || !Objects.equals(oldAssignee, newAssignee) || (!active(oldStatus) && active(newStatus));
    }
}
