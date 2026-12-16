package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TicketDtos.AssignmentUpdate;
import com.voipbird.omnicrm.dto.TicketDtos.OpportunityUpdate;
import com.voipbird.omnicrm.dto.TicketDtos.OpportunityView;
import com.voipbird.omnicrm.enums.OpportunityStage;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.SalesOpportunity;
import com.voipbird.omnicrm.repository.SalesOpportunityRepository;
import com.voipbird.omnicrm.repository.TicketRepository;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.security.TicketAccess;
import com.voipbird.omnicrm.security.TicketVisibility;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.SalesOpportunityService;
import com.voipbird.omnicrm.service.TicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SalesOpportunityServiceImpl implements SalesOpportunityService {
    private final SalesOpportunityRepository opportunities;
    private final TicketAccess access;
    private final AuditService audit;
    private final TicketRepository tickets;
    private final TicketService ticketService;
    private final jakarta.persistence.EntityManager em;

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('SALES_PIPELINE:READ')")
    public OpportunityView get(UUID id) {
        return view(require(id));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('SALES_PIPELINE:READ')")
    public PageResponse<OpportunityView> list(int page, int size) {
        var p = CurrentUser.require();
        var pr = PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<SalesOpportunity> result = CurrentUser.isSuperAdmin(p) ? opportunities.findAll((root, query, cb) -> cb.and(cb.isNull(root.join("ticket").get("deletedAt")), com.voipbird.omnicrm.util.OperationalDates.predicate(root, "createdAt", cb)), pr) : p.departmentIds().isEmpty() ? Page.empty(pr) : opportunities.findAll((root, query, cb) -> {
            var t = root.join("ticket");
            return cb.and(cb.isNull(t.get("deletedAt")), t.get("department").get("id").in(p.departmentIds()), cb.isTrue(t.get("department").get("active")), TicketVisibility.predicate(t, query, cb, p.id()), cb.equal(root.get("owner").get("id"), p.id()), com.voipbird.omnicrm.util.OperationalDates.predicate(root, "createdAt", cb));
        }, pr);
        return PageResponse.from(result.map(this::view));
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('SALES_PIPELINE:UPDATE')")
    public OpportunityView update(UUID id, OpportunityUpdate r) {
        var o = require(id);
        var ticket = o.getTicket();
        var actor = CurrentUser.require();
        if (o.getVersion() != r.version()) throw ApiException.conflict("Record changed; reload before updating");
        boolean admin = CurrentUser.isSuperAdmin(actor);
        boolean finalStage = o.getStage() == OpportunityStage.WON || o.getStage() == OpportunityStage.LOST;
        UUID old = o.getOwner() == null ? null : o.getOwner().getId();
        boolean changing = !java.util.Objects.equals(old, r.ownerId());
        if (changing && !admin) throw ApiException.forbidden();
        if (finalStage && changing) throw ApiException.conflict("Reopen the opportunity before reassigning its owner");
        if (finalStage && o.getStage() != r.stage() && !admin)
            throw ApiException.conflict("Only the administrator can reopen a final sales stage");
        // Reassign before stage transition, so a final owner represents the actual owner at closure.
        if (changing) {
            ticketService.assign(ticket.getId(), new AssignmentUpdate(ticket.getDepartment().getId(), r.ownerId(), ticket.getVersion()));
            em.refresh(o);
        }
        o.setStage(r.stage());
        o.setNotes(r.notes());
        if (!finalStage) o.setOwner(ticket.getAssignedUser());
        if (finalStage && r.stage() != OpportunityStage.WON && r.stage() != OpportunityStage.LOST)
            o.setOwner(ticket.getAssignedUser());
        o.touch();
        opportunities.flush();
        audit.record("UPDATE", "OPPORTUNITY", id);
        return view(o);
    }

    private SalesOpportunity require(UUID id) {
        var ticketId = opportunities.findTicketId(id).orElseThrow(() -> ApiException.notFound("Opportunity"));
        var t = tickets.findById(ticketId).orElseThrow(() -> ApiException.notFound("Opportunity"));
        access.ticket(t);
        var o = opportunities.findById(id).orElseThrow(() -> ApiException.notFound("Opportunity"));
        var p = CurrentUser.require();
        if (!CurrentUser.isSuperAdmin(p) && (o.getOwner() == null || !p.id().equals(o.getOwner().getId())))
            throw ApiException.notFound("Opportunity");
        return o;
    }

    private OpportunityView view(SalesOpportunity o) {
        return new OpportunityView(o.getId(), o.getTicket().getId(), o.getStage(), o.getOwner() == null ? null : o.getOwner().getId(), o.getNotes(), o.getCreatedAt(), o.getVersion(), o.getOwner() == null ? null : o.getOwner().getDisplayName(), o.getTicket().getSubject(), o.getTicket().getCustomerName(), o.getTicket().getCustomerType());
    }
}
