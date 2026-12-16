package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TicketDtos.TaskCreate;
import com.voipbird.omnicrm.dto.TicketDtos.TaskUpdate;
import com.voipbird.omnicrm.dto.TicketDtos.TaskView;
import com.voipbird.omnicrm.enums.TaskStatus;
import com.voipbird.omnicrm.enums.TicketStatus;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.AppUser;
import com.voipbird.omnicrm.model.Ticket;
import com.voipbird.omnicrm.model.TicketTask;
import com.voipbird.omnicrm.repository.TicketRepository;
import com.voipbird.omnicrm.repository.TicketTaskRepository;
import com.voipbird.omnicrm.security.TicketAccess;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.TicketTaskService;
import com.voipbird.omnicrm.util.TaskReminderPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TicketTaskServiceImpl implements TicketTaskService {
    private final TicketRepository tickets;
    private final TicketTaskRepository tasks;
    private final TicketAccess access;
    private final AuditService audit;

    private static void validateSchedule(Instant remindAt, Instant dueAt) {
        if (!TaskReminderPolicy.valid(remindAt, dueAt))
            throw ApiException.bad("Reminder cannot be after task due date");
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TICKETS:READ') and hasAuthority('TASKS:CREATE'))")
    public TaskView create(UUID ticketId, TaskCreate r) {
        var ticket = mutableTicket(ticketId);
        validateSchedule(r.remindAt(), r.dueAt());
        var t = new TicketTask();
        t.setTicket(ticket);
        t.setTitle(r.title().trim());
        t.setDescription(r.description());
        t.setAssignedUser(taskAssignee(ticket, r.assignedUserId()));
        t.setDueAt(r.dueAt());
        t.setRemindAt(r.remindAt());
        tasks.saveAndFlush(t);
        audit.record("CREATE", "TASK", t.getId());
        return view(t);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TICKETS:READ') and hasAuthority('TASKS:READ'))")
    public TaskView get(UUID ticketId, UUID taskId) {
        ticket(ticketId);
        return view(require(ticketId, taskId));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TICKETS:READ') and hasAuthority('TASKS:READ'))")
    public PageResponse<TaskView> list(UUID ticketId, String statusGroup, int page, int size) {
        ticket(ticketId);
        var pr = PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        if (statusGroup == null)
            return PageResponse.from(tasks.findAll((root, query, cb) -> cb.and(cb.equal(root.get("ticket").get("id"), ticketId), com.voipbird.omnicrm.util.OperationalDates.predicate(root, "createdAt", cb)), pr).map(this::view));
        var statuses = switch (statusGroup) {
            case "ACTIVE" -> java.util.List.of(TaskStatus.OPEN, TaskStatus.IN_PROGRESS);
            case "HISTORY" -> java.util.List.of(TaskStatus.COMPLETED, TaskStatus.CANCELLED);
            default -> throw ApiException.bad("Invalid task status group");
        };
        return PageResponse.from(tasks.findAll((root, query, cb) -> cb.and(cb.equal(root.get("ticket").get("id"), ticketId), root.get("status").in(statuses), com.voipbird.omnicrm.util.OperationalDates.predicate(root, "createdAt", cb)), pr).map(this::view));
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TICKETS:READ') and hasAuthority('TASKS:UPDATE'))")
    public TaskView update(UUID ticketId, UUID taskId, TaskUpdate r) {
        var ticket = mutableTicket(ticketId);
        var t = require(ticketId, taskId);
        if (t.getVersion() != r.version()) throw ApiException.conflict("Record changed; reload before updating");
        if (t.getCommunicationEventId() != null && t.getStatus() == TaskStatus.COMPLETED)
            throw ApiException.conflict("Completed communication history cannot be edited");
        validateSchedule(r.remindAt(), r.dueAt());
        if (TaskReminderPolicy.resetRequired(t.getRemindAt(), r.remindAt(), t.getDueAt(), r.dueAt(), t.getAssignedUser() == null ? null : t.getAssignedUser().getId(), r.assignedUserId(), t.getStatus(), r.status()))
            t.setReminderAcknowledgedAt(null);
        t.setTitle(r.title().trim());
        t.setDescription(r.description());
        t.setStatus(r.status());
        t.setAssignedUser(taskAssignee(ticket, r.assignedUserId()));
        t.setDueAt(r.dueAt());
        t.setRemindAt(r.remindAt());
        t.touch();
        tasks.flush();
        audit.record("UPDATE", "TASK", taskId);
        return view(t);
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TICKETS:READ') and hasAuthority('TASKS:DELETE'))")
    public void cancel(UUID ticketId, UUID taskId) {
        mutableTicket(ticketId);
        var t = require(ticketId, taskId);
        if (t.getStatus() == TaskStatus.COMPLETED) throw ApiException.conflict("Completed tasks cannot be deleted");
        t.setStatus(TaskStatus.CANCELLED);
        audit.record("CANCEL", "TASK", taskId);
    }

    private AppUser taskAssignee(Ticket ticket, UUID requested) {
        var actor = com.voipbird.omnicrm.security.CurrentUser.require();
        if (com.voipbird.omnicrm.security.CurrentUser.isSuperAdmin(actor))
            return access.assignee(requested, ticket.getDepartment().getId());
        if (requested != null && !requested.equals(actor.id())) throw ApiException.forbidden();
        return ticket.getAssignedUser();
    }

    private Ticket ticket(UUID id) {
        var t = tickets.findById(id).orElseThrow(() -> ApiException.notFound("Ticket"));
        access.ticket(t);
        return t;
    }

    private Ticket mutableTicket(UUID id) {
        var t = tickets.lockById(id).orElseThrow(() -> ApiException.notFound("Ticket"));
        access.ticket(t);
        if (t.getStatus() == TicketStatus.CLOSED) throw ApiException.conflict("Ticket is closed");
        return t;
    }

    private TicketTask require(UUID ticketId, UUID id) {
        return tasks.findByIdAndTicket_Id(id, ticketId).orElseThrow(() -> ApiException.notFound("Task"));
    }

    private TaskView view(TicketTask t) {
        return new TaskView(t.getId(), t.getTicket().getId(), t.getCommunicationEventId(), t.getTitle(), t.getDescription(), t.getStatus(), t.getAssignedUser() == null ? null : t.getAssignedUser().getId(), t.getDueAt(), t.getRemindAt(), t.getReminderAcknowledgedAt(), t.getCreatedAt(), t.getVersion(), t.getAssignedUser() == null ? null : t.getAssignedUser().getDisplayName());
    }
}
