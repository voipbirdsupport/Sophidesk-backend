package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TicketDtos.AssignmentOption;
import com.voipbird.omnicrm.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Objects;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class TicketAssignmentRepository {
    private static final String ELIGIBLE = """
            FROM app_users u JOIN user_departments ud ON ud.user_id=u.id
            JOIN departments d ON d.id=ud.department_id
            WHERE d.id=? AND d.active AND u.active AND u.deleted_at IS NULL
            """;
    private final JdbcTemplate jdbc;

    public PageResponse<AssignmentOption> options(UUID departmentId, int page, int size) {
        long total = Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) " + ELIGIBLE, Long.class, departmentId));
        var rows = jdbc.query("SELECT u.id,u.display_name,u.extension " + ELIGIBLE +
                " ORDER BY lower(u.display_name),u.id LIMIT ? OFFSET ?", (rs, n) -> new AssignmentOption(rs.getObject("id", UUID.class),
                rs.getString("display_name"), rs.getString("extension")), departmentId, size, (long) page * size);
        return new PageResponse<>(rows, page, size, total, (int) Math.min(Integer.MAX_VALUE, (total + size - 1) / size));
    }

    public UUID departmentOf(UUID ticketId) {
        return jdbc.query("SELECT department_id FROM tickets WHERE id=? AND deleted_at IS NULL", (rs, n) -> rs.getObject(1, UUID.class), ticketId)
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("Ticket"));
    }

    // Same department row lock used by communication routing. Order locks consistently on transfers.
    public void lockDepartments(UUID source, UUID destination) {
        var ids = jdbc.query("SELECT id FROM departments WHERE id IN (?,?) ORDER BY id FOR NO KEY UPDATE", (rs, n) -> rs.getObject(1, UUID.class), source, destination);
        if (!ids.contains(source) || !ids.contains(destination)) throw ApiException.notFound("Department");
    }

    /**
     * Caller holds the department routing lock. Do not silently merge existing tickets.
     */
    public boolean hasOtherActivePhone(UUID ticketId, UUID departmentId, String phone) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM tickets WHERE id<>? AND department_id=? AND phone=?
                  AND deleted_at IS NULL AND status IN ('OPEN','IN_PROGRESS'))
                """, Boolean.class, ticketId, departmentId, phone));
    }

    public boolean hasActiveDuplicate(UUID ticketId, UUID departmentId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM tickets target JOIN tickets source ON source.id=?
                 WHERE source.deleted_at IS NULL AND target.deleted_at IS NULL AND target.id<>source.id AND target.department_id=? AND target.status IN ('OPEN','IN_PROGRESS')
                 AND ((source.customer_profile_id IS NOT NULL AND target.customer_profile_id=source.customer_profile_id)
                  OR (source.phone IS NOT NULL AND target.phone=source.phone)
                  OR (source.email IS NOT NULL AND lower(target.email)=lower(source.email)
                        AND (source.phone IS NULL OR target.phone IS NULL))
                  OR (source.phone IS NULL AND source.email IS NULL AND target.source_key=source.source_key
                        AND target.contact_handle=source.contact_handle)))
                """, Boolean.class, ticketId, departmentId));
    }

    public boolean hasActiveCustomer(UUID ticketId, UUID departmentId, UUID profileId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM tickets WHERE id<>? AND department_id=? AND customer_profile_id=? AND deleted_at IS NULL AND status IN ('OPEN','IN_PROGRESS'))", Boolean.class, ticketId, departmentId, profileId));
    }

    public boolean hasPendingReplies(UUID ticketId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM outbound_messages WHERE ticket_id=? AND status IN ('QUEUED','SENDING'))", Boolean.class, ticketId));
    }

    // An old closed ticket may have lost its original agent membership before reopening.
    public void clearInvalidOpenWork(UUID ticketId, UUID departmentId) {
        jdbc.update("""
                UPDATE ticket_tasks k SET assigned_user_id=NULL,reminder_acknowledged_at=NULL,updated_at=now(),version=k.version+1
                WHERE k.ticket_id=? AND k.status IN ('OPEN','IN_PROGRESS') AND k.assigned_user_id IS NOT NULL
                  AND NOT EXISTS(SELECT 1 FROM app_users u JOIN user_departments ud ON ud.user_id=u.id
                                 WHERE u.id=k.assigned_user_id AND u.active AND u.deleted_at IS NULL AND ud.department_id=?)
                """, ticketId, departmentId);
        jdbc.update("""
                UPDATE sales_opportunities o SET owner_id=NULL,updated_at=now(),version=o.version+1
                WHERE o.ticket_id=? AND o.stage NOT IN ('WON','LOST') AND o.owner_id IS NOT NULL
                  AND NOT EXISTS(SELECT 1 FROM app_users u JOIN user_departments ud ON ud.user_id=u.id
                                 WHERE u.id=o.owner_id AND u.active AND u.deleted_at IS NULL AND ud.department_id=?)
                """, ticketId, departmentId);
    }

    // User row is locked by the caller. Membership changes are refused while the user owns active work.
    public boolean hasActiveAssignments(UUID userId, UUID departmentId) {
        String dept = departmentId == null ? "" : " AND t.department_id=?";
        var args = new ArrayList<Object>();
        args.add(userId);
        args.add(userId);
        args.add(userId);
        if (departmentId != null) args.add(departmentId);
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM tickets t WHERE t.deleted_at IS NULL AND t.status IN ('OPEN','IN_PROGRESS') AND
                  (t.assigned_user_id=? OR EXISTS(SELECT 1 FROM ticket_tasks k WHERE k.ticket_id=t.id AND k.assigned_user_id=? AND k.status IN ('OPEN','IN_PROGRESS'))
                   OR EXISTS(SELECT 1 FROM sales_opportunities o WHERE o.ticket_id=t.id AND o.owner_id=? AND o.stage NOT IN ('WON','LOST')))
                """ + dept + ")", Boolean.class, args.toArray()));
    }

    // Native ingest has no authenticated user. Lock and recheck the candidate after any membership update.
    public UUID eligibleForExtension(String extension, UUID departmentId) {
        if (extension == null || extension.isBlank()) return null;
        UUID id = jdbc.query("SELECT id FROM app_users WHERE extension=? FOR UPDATE", (rs, n) -> rs.getObject(1, UUID.class), extension).stream().findFirst().orElse(null);
        return eligibleLocked(id, departmentId);
    }

    /**
     * Exact email mapping; no lookup using display names or quoted content.
     */
    public UUID eligibleForEmail(String email, UUID departmentId) {
        if (email == null || email.isBlank()) return null;
        UUID id = jdbc.query("SELECT id FROM app_users WHERE email=lower(?) FOR UPDATE", (rs, n) -> rs.getObject(1, UUID.class), email).stream().findFirst().orElse(null);
        return eligibleEmailActor(id, departmentId);
    }

    public UUID eligibleEmailActor(UUID id, UUID departmentId) {
        if (id == null) return null;
        jdbc.query("SELECT id FROM app_users WHERE id=? FOR UPDATE", (rs, n) -> rs.getObject(1, UUID.class), id);
        if (eligibleLocked(id, departmentId) == null) return null;
        return jdbc.query("""
                SELECT u.id FROM app_users u WHERE u.id=? AND (u.system_admin OR 2=(SELECT count(DISTINCT m.code)
                FROM user_roles ur JOIN app_roles r ON r.id=ur.role_id AND r.active
                JOIN role_module_grants g ON g.role_id=r.id AND g.can_read JOIN app_modules m ON m.id=g.module_id AND m.active
                WHERE ur.user_id=u.id AND m.code IN ('TICKETS','INBOX')))
                """, (rs, n) -> rs.getObject(1, UUID.class), id).stream().findFirst().orElse(null);
    }

    /**
     * Historical replies may claim unassigned work but cannot displace an existing owner.
     * The first verified reply claims SYSTEM work; later replies preserve the established owner.
     */
    public boolean assignEmailReply(UUID ticketId, UUID actor, java.time.Instant at) {
        if (actor == null) return false;
        var time = java.time.OffsetDateTime.ofInstant(at, java.time.ZoneOffset.UTC);
        int changed = jdbc.update("""
                UPDATE tickets SET assigned_user_id=?,email_reply_assigned_at=?,updated_at=now(),version=version+1
                WHERE id=? AND deleted_at IS NULL AND status IN ('OPEN','IN_PROGRESS')
                AND assigned_user_id IS NULL AND (email_reply_assigned_at IS NULL OR email_reply_assigned_at<?)
                """, actor, time, ticketId, time);
        if (changed == 1) {
            assignUnownedOpenTasks(ticketId, actor);
            jdbc.update("INSERT INTO audit_events(id,actor_id,action,entity_type,entity_id) VALUES (?,?,'ASSIGN_FROM_EMAIL_REPLY','TICKET',?)", UUID.randomUUID(), actor, ticketId);
        }
        return changed == 1;
    }

    public void markManualEmailAssignment(UUID ticketId) {
        jdbc.update("UPDATE tickets SET email_reply_assigned_at=now() WHERE id=?", ticketId);
    }

    public int completeOwnerCallHistory(UUID ticketId, String extension) {
        if (extension == null || extension.isBlank()) return 0;
        return jdbc.update("""
                UPDATE ticket_tasks k SET status='COMPLETED',updated_at=now(),version=k.version+1
                FROM communication_events e WHERE e.id=k.communication_event_id AND e.ticket_id=k.ticket_id
                  AND k.ticket_id=? AND k.status='OPEN' AND k.version=0 AND k.due_at IS NULL AND k.remind_at IS NULL
                  AND e.channel='CALL' AND e.event_type='OUTBOUND_UNANSWERED' AND e.agent_extension=?
                  AND e.agent_user_id IS NOT NULL AND e.agent_user_id=k.assigned_user_id
                """, ticketId, extension);
    }

    public void assignUnownedOpenTasks(UUID ticketId, UUID owner) {
        jdbc.update("UPDATE ticket_tasks SET assigned_user_id=?,updated_at=now(),version=version+1 WHERE ticket_id=? AND assigned_user_id IS NULL AND status IN ('OPEN','IN_PROGRESS')", owner, ticketId);
    }

    public UUID eligibleTicketOwner(UUID ticketId, UUID departmentId) {
        UUID id = jdbc.queryForObject("SELECT assigned_user_id FROM tickets WHERE id=?", UUID.class, ticketId);
        if (id == null) return null;
        jdbc.query("SELECT id FROM app_users WHERE id=? FOR UPDATE", (rs, n) -> rs.getObject(1, UUID.class), id);
        return eligibleLocked(id, departmentId);
    }

    private UUID eligibleLocked(UUID id, UUID departmentId) {
        if (id == null) return null;
        return jdbc.query("SELECT u.id " + ELIGIBLE + " AND u.id=?", (rs, n) -> rs.getObject(1, UUID.class), departmentId, id).stream().findFirst().orElse(null);
    }
}
