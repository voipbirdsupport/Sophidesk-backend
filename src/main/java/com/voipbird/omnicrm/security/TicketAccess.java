package com.voipbird.omnicrm.security;
import com.voipbird.omnicrm.model.*;
import com.voipbird.omnicrm.repository.*;
import com.voipbird.omnicrm.exception.ApiException;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import java.util.UUID;
@Component @RequiredArgsConstructor
public class TicketAccess {
    private final UserRepository users;
    private final TicketTaskRepository tasks;
    public void department(UUID id){var p=CurrentUser.require();if(!CurrentUser.isSuperAdmin(p)&&!p.departmentIds().contains(id))throw ApiException.notFound("Ticket or department");}
    public void ticket(Ticket ticket){
        if(ticket.getDeletedAt()!=null)throw ApiException.notFound("Ticket");
        var p=CurrentUser.require();if(CurrentUser.canOverseeTickets(p))return;
        if(!ticket.getDepartment().isActive())throw ApiException.notFound("Ticket");
        var owner=ticket.getAssignedUser();
        if(owner==null||!owner.getId().equals(p.id()))throw ApiException.notFound("Ticket");
    }
    public AppUser ticketAssignee(UUID id){
        if(id==null)return null;
        var user=users.lockById(id).orElseThrow(()->ApiException.bad("Invalid assignee"));
        if(!user.isActive()||user.isSystemAdmin()||user.getDeletedAt()!=null)
            throw ApiException.bad("Choose an active user who is not a Super Admin");
        return user;
    }
    public AppUser assignee(UUID id,UUID departmentId){
        if(id==null)return null;
        var u=users.lockById(id).orElseThrow(()->ApiException.bad("Invalid assignee"));
        if(!u.isActive()||u.getDepartments().stream().noneMatch(d->d.isActive()&&d.getId().equals(departmentId)))throw ApiException.bad("Assignee must be active and belong to the ticket department");
        return u;
    }
}
