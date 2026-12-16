package com.voipbird.omnicrm.security;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.AppUser;
import com.voipbird.omnicrm.model.Ticket;
import com.voipbird.omnicrm.repository.TicketTaskRepository;
import com.voipbird.omnicrm.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class TicketAccess {
    private final UserRepository users;
    private final TicketTaskRepository tasks;

    public void department(UUID id) {
        var p = CurrentUser.require();
        if (!CurrentUser.isSuperAdmin(p) && !p.departmentIds().contains(id))
            throw ApiException.notFound("Ticket or department");
    }

    public void ticket(Ticket ticket) {
        if (ticket.getDeletedAt() != null) throw ApiException.notFound("Ticket");
        var p = CurrentUser.require();
        if (CurrentUser.isSuperAdmin(p)) return;
        department(ticket.getDepartment().getId());
        if (!ticket.getDepartment().isActive()) throw ApiException.notFound("Ticket");
        var owner = ticket.getAssignedUser();
        if (owner == null || !owner.getId().equals(p.id())) throw ApiException.notFound("Ticket");
    }

    public AppUser assignee(UUID id, UUID departmentId) {
        if (id == null) return null;
        var u = users.lockById(id).orElseThrow(() -> ApiException.bad("Invalid assignee"));
        if (!u.isActive() || u.getDepartments().stream().noneMatch(d -> d.isActive() && d.getId().equals(departmentId)))
            throw ApiException.bad("Assignee must be active and belong to the ticket department");
        return u;
    }
}
