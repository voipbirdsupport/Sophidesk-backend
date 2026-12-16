package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.enums.ClassificationState;
import com.voipbird.omnicrm.enums.CustomerType;
import com.voipbird.omnicrm.enums.TicketStatus;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.alisons.AliSonsClient.ClassificationResult;
import com.voipbird.omnicrm.repository.*;
import com.voipbird.omnicrm.repository.ClassificationJobRepository.Claim;
import com.voipbird.omnicrm.security.TicketAccess;
import com.voipbird.omnicrm.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ClassificationService {
    private final ClassificationJobRepository jobs;
    private final TicketRepository tickets;
    private final SalesOpportunityRepository opportunities;
    private final AuditService audit;
    private final TicketAccess access;
    private final TicketAssignmentRepository assignments;
    private final UserRepository users;
    private final CustomerProfileRepository customers;

    private static boolean identityChanged(Claim c, com.voipbird.omnicrm.model.Ticket t) {
        return !Objects.equals(c.departmentId(), t.getDepartment().getId())
                || !Objects.equals(c.phone(), t.getPhone())
                || (c.phone() == null && !Objects.equals(c.email(), t.getEmail()));
    }

    @Transactional
    public Optional<Claim> claim(boolean emailLookup) {
        return jobs.claim(emailLookup);
    }

    @Transactional
    public void complete(Claim c, ClassificationResult r, String resolvedPhone) {
        // Same lock order as ticket routing: department, job, ticket. Do not apply a stale lookup.
        assignments.lockDepartments(c.departmentId(), c.departmentId());
        if (!jobs.owns(c)) return;
        var t = tickets.lockById(c.ticketId()).orElse(null);
        if (t == null) {
            jobs.fail(c, true, 0);
            return;
        }
        if (identityChanged(c, t)) {
            jobs.releaseChangedIdentity(c);
            return;
        }
        if (t.getClassificationState() == ClassificationState.CLASSIFIED) {
            jobs.succeed(c);
            return;
        }
        if (c.phone() == null && resolvedPhone != null) {
            String phone = com.voipbird.omnicrm.util.PhoneNormalizer.normalize(resolvedPhone);
            if (phone != null) {
                if (!customers.canLinkPhone(t.getCustomerProfileId(), c.departmentId(), phone) || ((t.getStatus() == TicketStatus.OPEN || t.getStatus() == TicketStatus.IN_PROGRESS)
                        && assignments.hasOtherActivePhone(t.getId(), c.departmentId(), phone))) {
                    // Preserve both records and their history. Never merge or reassign implicitly.
                    audit.record("EMAIL_PHONE_LINK_CONFLICT", "TICKET", t.getId());
                } else {
                    t.setPhone(phone);
                    if (t.getCustomerProfileId() != null) customers.enrich(t.getCustomerProfileId(), phone, null);
                }
            }
        }
        apply(t, r);
        jobs.succeed(c);
    }

    @Transactional
    public void completeResolvedEmail(UUID id, ClassificationResult r) {
        var t = tickets.lockById(id).orElseThrow(() -> ApiException.notFound("Ticket"));
        // An already-classified ticket or a previously queued phone job keeps its identity.
        if (t.getClassificationState() == ClassificationState.CLASSIFIED || jobs.exists(id)) return;
        apply(t, r);
    }

    private void apply(com.voipbird.omnicrm.model.Ticket t, ClassificationResult r) {
        if (r == null || r.type() == null || r.type() == CustomerType.PENDING || (r.externalId() != null && r.externalId().length() > 150) || (r.name() != null && r.name().length() > 250) || (r.ownerExtension() != null && !r.ownerExtension().matches("[0-9]{3,8}")))
            throw new IllegalArgumentException("Invalid classification response");
        if (t.getCustomerProfileId() != null) customers.enrich(t.getCustomerProfileId(), null, r.name());
        t.setCustomerType(r.type());
        t.setClassificationState(ClassificationState.CLASSIFIED);
        t.setCustomerExternalId(r.externalId());
        t.setCustomerName(r.name());
        t.setCustomerOwnerExtension(r.ownerExtension());
        if (assignments.completeOwnerCallHistory(t.getId(), r.ownerExtension()) > 0)
            audit.record("COMPLETE_OWNER_CALL_HISTORY", "TICKET", t.getId());
        // Do not overwrite the actual handling agent or a manual assignment.
        if (r.type() != CustomerType.LEAD && r.type() != CustomerType.OPPORTUNITY && t.getAssignedUser() == null && (t.getStatus() == TicketStatus.OPEN || t.getStatus() == TicketStatus.IN_PROGRESS)) {
            UUID owner = assignments.eligibleForExtension(r.ownerExtension(), t.getDepartment().getId());
            if (owner != null) {
                t.setAssignedUser(users.getReferenceById(owner));
                assignments.assignUnownedOpenTasks(t.getId(), owner);
            }
        }
        audit.record("CLASSIFY", "TICKET", t.getId());
    }

    @Transactional
    public void fail(Claim c) {
        assignments.lockDepartments(c.departmentId(), c.departmentId());
        if (!jobs.owns(c)) return;
        var t = tickets.lockById(c.ticketId()).orElse(null);
        if (t == null) {
            jobs.fail(c, true, 0);
            return;
        }
        if (identityChanged(c, t)) {
            jobs.releaseChangedIdentity(c);
            return;
        }
        if (t.getClassificationState() == ClassificationState.CLASSIFIED) {
            jobs.succeed(c);
            return;
        }
        // Deferred email lookup remains retryable and manually linkable. Phone-job policy is unchanged.
        boolean terminal = c.phone() != null && c.attempts() >= 8;
        long delay = Math.min(3600, 30L * (1L << Math.min(c.attempts() - 1, 7)));
        jobs.fail(c, terminal, delay);
        if (terminal) {
            t.setClassificationState(ClassificationState.FAILED);
            audit.record("CLASSIFICATION_FAILED", "TICKET", t.getId());
        }
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void retry(UUID id) {
        if (jobs.retry(id) != 1) throw ApiException.conflict("No failed classification job");
        var t = tickets.lockById(id).orElseThrow(() -> ApiException.notFound("Ticket"));
        access.ticket(t);
        t.setClassificationState(ClassificationState.PENDING);
        audit.record("RETRY_CLASSIFICATION", "TICKET", id);
    }
}
