package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.enums.TaskStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TaskReminderPolicyTest {
    private final Instant due = Instant.parse("2027-01-05T12:00:00Z");
    private final Instant before = due.minusSeconds(1800);
    private final UUID agent = UUID.randomUUID();

    @Test
    void reminderDefaultsToDueDate() {
        assertEquals(due, TaskReminderPolicy.effectiveAt(null, due));
        assertEquals(before, TaskReminderPolicy.effectiveAt(before, due));
        assertNull(TaskReminderPolicy.effectiveAt(null, null));
    }

    @Test
    void reminderCannotBeLaterThanDueDate() {
        assertTrue(TaskReminderPolicy.valid(before, due));
        assertTrue(TaskReminderPolicy.valid(due, due));
        assertTrue(TaskReminderPolicy.valid(null, due));
        assertTrue(TaskReminderPolicy.valid(before, null));
        assertFalse(TaskReminderPolicy.valid(due.plusSeconds(1), due));
    }

    @Test
    void scheduleAndAssignmentChangesResetAcknowledgement() {
        assertFalse(TaskReminderPolicy.resetRequired(before, before, due, due, agent, agent, TaskStatus.OPEN, TaskStatus.IN_PROGRESS));
        assertTrue(TaskReminderPolicy.resetRequired(before, null, due, due, agent, agent, TaskStatus.OPEN, TaskStatus.OPEN));
        assertTrue(TaskReminderPolicy.resetRequired(before, before, due, due.plusSeconds(1), agent, agent, TaskStatus.OPEN, TaskStatus.OPEN));
        assertTrue(TaskReminderPolicy.resetRequired(before, before, due, due, agent, null, TaskStatus.OPEN, TaskStatus.OPEN));
        assertTrue(TaskReminderPolicy.resetRequired(before, before, due, due, agent, agent, TaskStatus.COMPLETED, TaskStatus.OPEN));
    }

    @Test
    void terminalTasksAreNotActive() {
        assertTrue(TaskReminderPolicy.active(TaskStatus.OPEN));
        assertTrue(TaskReminderPolicy.active(TaskStatus.IN_PROGRESS));
        assertFalse(TaskReminderPolicy.active(TaskStatus.COMPLETED));
        assertFalse(TaskReminderPolicy.active(TaskStatus.CANCELLED));
    }
}
