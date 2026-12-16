package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TaskReminderDtos.Acknowledge;
import com.voipbird.omnicrm.dto.TaskReminderDtos.Reminder;
import com.voipbird.omnicrm.enums.TicketStatus;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.repository.TaskReminderRepository;
import com.voipbird.omnicrm.repository.TicketRepository;
import com.voipbird.omnicrm.repository.TicketTaskRepository;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.security.TicketAccess;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.TaskReminderService;
import com.voipbird.omnicrm.util.TaskReminderPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TaskReminderServiceImpl implements TaskReminderService {
    private final TaskReminderRepository reminders;
    private final TicketRepository tickets;
    private final TicketTaskRepository tasks;
    private final TicketAccess access;
    private final AuditService audit;
    private final Clock clock;

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TICKETS:READ') and hasAuthority('TASKS:READ'))")
    public PageResponse<Reminder> list(boolean dueOnly, int page, int size) {
        var actor = CurrentUser.require();
        return reminders.list(actor.id(), CurrentUser.isSuperAdmin(actor), actor.departmentIds(), dueOnly, clock.instant(), page, size);
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TICKETS:READ') and hasAuthority('TASKS:UPDATE'))")
    public void acknowledge(UUID ticketId, UUID taskId, Acknowledge request) {
        var ticket = tickets.lockById(ticketId).orElseThrow(() -> ApiException.notFound("Ticket"));
        access.ticket(ticket);
        var task = tasks.findByIdAndTicket_Id(taskId, ticketId).orElseThrow(() -> ApiException.notFound("Task"));
        var actor = CurrentUser.require();
        if (!CurrentUser.isSuperAdmin(actor) && task.getAssignedUser() != null && !task.getAssignedUser().getId().equals(actor.id()))
            throw ApiException.notFound("Task reminder");
        if (task.getVersion() != request.version())
            throw ApiException.conflict("Record changed; reload before updating");
        if (task.getReminderAcknowledgedAt() != null) return;
        var now = clock.instant();
        var at = TaskReminderPolicy.effectiveAt(task.getRemindAt(), task.getDueAt());
        if (!ticket.getDepartment().isActive() || (ticket.getStatus() != TicketStatus.OPEN && ticket.getStatus() != TicketStatus.IN_PROGRESS)
                || !TaskReminderPolicy.active(task.getStatus()) || at == null || at.isAfter(now))
            throw ApiException.conflict("There is no due reminder to acknowledge");
        task.setReminderAcknowledgedAt(now);
        tasks.flush();
        audit.record("ACKNOWLEDGE_REMINDER", "TASK", taskId);
    }
}
