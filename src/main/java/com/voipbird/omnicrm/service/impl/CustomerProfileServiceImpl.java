package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.CustomerDtos.Update;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.CustomerProfile;
import com.voipbird.omnicrm.repository.CustomerProfileRepository;
import com.voipbird.omnicrm.repository.TicketAssignmentRepository;
import com.voipbird.omnicrm.repository.TicketRepository;
import com.voipbird.omnicrm.security.TicketAccess;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.CustomerProfileService;
import com.voipbird.omnicrm.util.CustomerIdentity;
import com.voipbird.omnicrm.util.PhoneNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CustomerProfileServiceImpl implements CustomerProfileService {
    private final TicketRepository tickets;
    private final TicketAssignmentRepository assignments;
    private final TicketAccess access;
    private final CustomerProfileRepository customers;
    private final AuditService audit;

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:READ')")
    public com.voipbird.omnicrm.dto.PageResponse<com.voipbird.omnicrm.dto.CustomerDtos.RelatedTicket> history(UUID ticketId, int page, int size) {
        var anchor = tickets.findById(ticketId).orElseThrow(() -> ApiException.notFound("Ticket"));
        access.ticket(anchor);
        var actor = com.voipbird.omnicrm.security.CurrentUser.require();
        var admin = com.voipbird.omnicrm.security.CurrentUser.isSuperAdmin(actor);
        var profile = anchor.getCustomerProfileId();
        org.springframework.data.jpa.domain.Specification<com.voipbird.omnicrm.model.Ticket> spec = (root, query, cb) -> {
            var match = profile == null ? cb.equal(root.get("id"), ticketId) : cb.equal(root.get("customerProfileId"), profile);
            var scoped = cb.and(match, cb.equal(root.get("department").get("id"), anchor.getDepartment().getId()), com.voipbird.omnicrm.util.OperationalDates.predicate(root, "createdAt", cb));
            return admin ? scoped : cb.and(scoped, cb.isTrue(root.get("department").get("active")), com.voipbird.omnicrm.security.TicketVisibility.predicate(root, query, cb, actor.id()));
        };
        var request = org.springframework.data.domain.PageRequest.of(page, size, org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Order.desc("createdAt"), org.springframework.data.domain.Sort.Order.desc("id")));
        return com.voipbird.omnicrm.dto.PageResponse.from(tickets.findAll(spec, request).map(t -> new com.voipbird.omnicrm.dto.CustomerDtos.RelatedTicket(t.getId(), t.getSubject(), t.getStatus(), t.getChannel(), t.getCreatedAt())));
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TICKETS:READ') and hasAuthority('TICKETS:UPDATE'))")
    public CustomerProfile update(UUID ticketId, Update r) {
        UUID dept = assignments.departmentOf(ticketId);
        access.department(dept);
        assignments.lockDepartments(dept, dept);
        var t = tickets.lockById(ticketId).orElseThrow(() -> ApiException.notFound("Ticket"));
        access.ticket(t);
        if (!dept.equals(t.getDepartment().getId())) throw ApiException.conflict("Ticket department changed; reload");
        var old = customers.get(t.getCustomerProfileId());
        if (!java.util.Objects.equals(r.profileId(), t.getCustomerProfileId()))
            throw ApiException.conflict("Customer profile changed; reload before saving");
        String p1 = PhoneNormalizer.normalize(r.phone1()), p2 = PhoneNormalizer.normalize(r.phone2()), w1 = PhoneNormalizer.normalize(r.whatsapp1()), w2 = PhoneNormalizer.normalize(r.whatsapp2()), email = CustomerIdentity.email(r.email());
        if (p1 == null && p2 == null && w1 == null && w2 == null && email == null)
            throw ApiException.bad("Keep at least one phone, WhatsApp number or email address");
        if (old != null && old.version() != r.version())
            throw ApiException.conflict("Customer details changed; reload before saving");
        if (old == null && r.version() != 0)
            throw ApiException.conflict("Customer details changed; reload before saving");
        var next = new CustomerProfile(old == null ? UUID.randomUUID() : old.id(), dept, CustomerIdentity.text(r.name()), email, p1, p2, w1, w2, r.version());
        var saved = old == null ? customers.create(next) : customers.replace(next);
        if (old == null) {
            t.setCustomerProfileId(saved.id());
            tickets.flush();
        }
        audit.record("UPDATE_CUSTOMER_PROFILE", "TICKET", ticketId);
        return saved;
    }
}
