package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.dto.TicketDtos.IngestResult;
import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.IncomingCommunication;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class CommunicationIngestRepository {
    private final JdbcTemplate jdbc;
    private final TicketAssignmentRepository assignments;
    private final CustomerProfileRepository customers;

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    public static String taskStatus(Channel channel, String eventType) {
        return com.voipbird.omnicrm.util.CallTaskPolicy.status(channel, eventType, null, null, false);
    }

    // All receipt, ticket, event and task writes must commit or roll back together.
    @Transactional(propagation = Propagation.MANDATORY)
    public IngestResult insert(IncomingCommunication e, String phone, String fingerprint, boolean resolvedIdentity) {
        int reserved = jdbc.update("""
                INSERT INTO communication_receipts(source_key,external_event_id,event_fingerprint)
                VALUES (?,?,?) ON CONFLICT(source_key,external_event_id) DO NOTHING
                """, e.sourceKey(), e.externalEventId(), fingerprint);
        if (reserved == 0) {
            return jdbc.queryForObject("""
                    SELECT ticket_id,event_id,task_id,event_fingerprint FROM communication_receipts
                    WHERE source_key=? AND external_event_id=?
                    """, (rs, n) -> {
                if (!fingerprint.equals(rs.getString("event_fingerprint")))
                    throw ApiException.conflict("Event identifier already used for different data");
                return new IngestResult(rs.getObject("ticket_id", UUID.class), false, false, rs.getObject("event_id", UUID.class), rs.getObject("task_id", UUID.class));
            }, e.sourceKey(), e.externalEventId());
        }
        // Serialize routing within a department, including the first event from an identity.
        // Row locks also ensure a concurrent close cannot silently reopen an old ticket.
        Boolean active = jdbc.queryForObject("SELECT active FROM departments WHERE id=? FOR NO KEY UPDATE", Boolean.class, e.departmentId());
        if (!Boolean.TRUE.equals(active)) throw ApiException.conflict("Department is disabled");
        String email = blankToNull(e.email());
        var profile = customers.resolve(e.departmentId(), phone, email, e.channel() == Channel.WHATSAPP);
        UUID profileId = profile == null ? null : profile.id();
        UUID id = findActive(e, phone, email, profileId);
        boolean created = id == null;
        boolean manual = e.sourceKey().startsWith("MANUAL:");
        if (manual && !created) {
            var actor = com.voipbird.omnicrm.security.CurrentUser.require();
            if (!com.voipbird.omnicrm.security.CurrentUser.isSuperAdmin(actor) && !Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM tickets t WHERE t.id=? AND t.assigned_user_id=?)
                    """, Boolean.class, id, actor.id()))) throw ApiException.notFound("Ticket");
        }
        if (created) {
            id = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO tickets(id,created_at,updated_at,version,source_key,external_event_id,event_fingerprint,subject,channel,phone,email,contact_handle,
                        customer_type,classification_state,status,priority,department_id,customer_profile_id)
                    VALUES (?,now(),now(),0,?,?,?,?,?,?,?,?,'PENDING',?,'OPEN','NORMAL',?,?)
                    """, id, e.sourceKey(), e.externalEventId(), fingerprint, e.subject(), e.channel().name(), phone, email, e.contactHandle(), phone == null ? "AWAITING_PHONE" : "PENDING", e.departmentId(), profileId);
            if (phone != null && !resolvedIdentity) enqueue(id);
            else if (email != null && !resolvedIdentity) enqueueAwaitingEmail(id);
        } else {
            jdbc.update("""
                    UPDATE tickets SET email=coalesce(email,?),customer_profile_id=coalesce(customer_profile_id,?),updated_at=now(),version=version+1
                    WHERE id=?
                    """, email, profileId, id);
            // An email-only ticket can later be enriched by a trusted resolved number.
            if (phone != null && jdbc.update("""
                    UPDATE tickets SET phone=?,classification_state='PENDING',updated_at=now(),version=version+1
                    WHERE id=? AND phone IS NULL AND classification_state='AWAITING_PHONE'
                    """, phone, id) == 1 && !resolvedIdentity) enqueue(id);
            if (phone != null)
                jdbc.update("UPDATE tickets SET phone=?,updated_at=now(),version=version+1 WHERE id=? AND phone IS NULL AND classification_state='CLASSIFIED'", phone, id);
        }
        // Capture the actual handler once; task reassignment must not rewrite performance history.
        UUID agent = !manual && e.channel() == Channel.CALL && e.sourceKey().startsWith("INTEGRATION:") && e.callEndedAt() != null && !"INBOUND_MISSED".equals(e.eventType()) ? assignments.eligibleForExtension(e.agentExtension(), e.departmentId()) : null;
        UUID eventId = UUID.randomUUID(), taskId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO communication_events(id,created_at,updated_at,version,ticket_id,channel,event_type,from_address,to_address,message_body,agent_extension,duration_seconds,recording_ref,occurred_at,agent_user_id,call_ended_at)
                VALUES (?,now(),now(),0,?,?,?,?,?,?,?,?,?,?,?,?)
                """, eventId, id, e.channel().name(), e.eventType(), e.fromAddress(), e.toAddress(), e.messageBody(), e.agentExtension(), e.durationSeconds(), e.recordingRef(), OffsetDateTime.ofInstant(e.occurredAt(), ZoneOffset.UTC), agent, e.callEndedAt() == null ? null : OffsetDateTime.ofInstant(e.callEndedAt(), ZoneOffset.UTC));
        // A&S ownership is authoritative when supplied. Otherwise an already-owned
        // active CRM ticket can establish ownership; a newly assigned ticket cannot.
        String ownerExtension = agent == null || manual ? null : jdbc.queryForObject("SELECT CASE WHEN classification_state='CLASSIFIED' THEN customer_owner_extension END FROM tickets WHERE id=?", (rs, n) -> rs.getString(1), id);
        if (agent != null && !created && (ownerExtension == null || ownerExtension.isBlank())) {
            UUID previousOwner = jdbc.queryForObject("SELECT assigned_user_id FROM tickets WHERE id=?", UUID.class, id);
            if (agent.equals(previousOwner)) ownerExtension = e.agentExtension();
        }
        String taskStatus = com.voipbird.omnicrm.util.CallTaskPolicy.status(e.channel(), e.eventType(), e.agentExtension(), ownerExtension, agent != null && !manual);
        // A call agent must be active in the destination department. Only open work falls back to the ticket owner.
        if (manual && created && !com.voipbird.omnicrm.security.CurrentUser.isSuperAdmin(com.voipbird.omnicrm.security.CurrentUser.require()))
            jdbc.update("UPDATE tickets SET assigned_user_id=?,updated_at=now(),version=version+1 WHERE id=?", com.voipbird.omnicrm.security.CurrentUser.require().id(), id);
        if (agent != null && !"OUTBOUND_UNANSWERED".equals(e.eventType()))
            jdbc.update("UPDATE tickets SET assigned_user_id=?,updated_at=now(),version=version+1 WHERE id=? AND assigned_user_id IS NULL", agent, id);
        UUID owner = assignments.eligibleTicketOwner(id, e.departmentId());
        UUID assignee = "OPEN".equals(taskStatus) ? owner : agent;
        jdbc.update("""
                INSERT INTO ticket_tasks(id,created_at,updated_at,version,ticket_id,communication_event_id,title,status,assigned_user_id)
                VALUES (?,now(),now(),0,?,?,?,?,?)
                """, taskId, id, eventId, e.subject(), taskStatus, assignee);
        if (agent != null && e.sourceKey().startsWith("INTEGRATION:") && e.channel() == Channel.CALL) {
            jdbc.update("INSERT INTO call_followups(event_id,ticket_id,task_id,user_id) VALUES (?,?,?,?) ON CONFLICT(event_id) DO NOTHING", eventId, id, taskId, agent);
        }
        jdbc.update("UPDATE communication_receipts SET ticket_id=?,event_id=?,task_id=? WHERE source_key=? AND external_event_id=?", id, eventId, taskId, e.sourceKey(), e.externalEventId());
        return new IngestResult(id, created, true, eventId, taskId);
    }

    private UUID findActive(IncomingCommunication e, String phone, String email, UUID profileId) {
        String base = "SELECT id FROM tickets WHERE department_id=? AND deleted_at IS NULL AND status IN ('OPEN','IN_PROGRESS') AND ";
        String tail = " ORDER BY created_at DESC,id DESC LIMIT 1 FOR UPDATE";
        if (profileId != null) {
            UUID found = first(base + "customer_profile_id=?" + tail, e.departmentId(), profileId);
            if (found != null) return found;
        }
        // Preserve native social identity routing even after a phone is manually linked.
        if (phone == null && email == null && blankToNull(e.contactHandle()) != null && e.channel() == Channel.SOCIALMEDIA)
            return first(base + "source_key=? AND contact_handle=?" + tail, e.departmentId(), e.sourceKey(), e.contactHandle());
        // Legacy unlinked tickets only; removed profile identifiers must not resurrect old matches.
        base += "customer_profile_id IS NULL AND ";
        if (phone != null) {
            UUID found = first(base + "phone=?" + tail, e.departmentId(), phone);
            if (found != null) return found;
            // Never associate an email with a different already-known phone.
            if (email != null)
                return first(base + "phone IS NULL AND lower(email)=lower(?)" + tail, e.departmentId(), email);
            return null;
        }
        if (email != null) return first(base + "lower(email)=lower(?)" + tail, e.departmentId(), email);
        return null;
    }

    private UUID first(String sql, Object... args) {
        return jdbc.query(sql, (rs, n) -> rs.getObject("id", UUID.class), args).stream().findFirst().orElse(null);
    }

    /**
     * Only queue unresolved email tickets; do not replace an existing phone classification.
     */
    public void enqueueAwaitingEmail(UUID id) {
        jdbc.update("""
                INSERT INTO classification_jobs(ticket_id,status)
                SELECT id,'READY' FROM tickets WHERE id=? AND deleted_at IS NULL
                  AND phone IS NULL AND email IS NOT NULL AND classification_state='AWAITING_PHONE'
                ON CONFLICT(ticket_id) DO NOTHING
                """, id);
    }

    public void enqueue(UUID id) {
        jdbc.update("""
                INSERT INTO classification_jobs(ticket_id,status) VALUES (?,'READY')
                ON CONFLICT(ticket_id) DO UPDATE SET status='READY',attempts=0,next_attempt_at=now(),
                    lease_token=NULL,lease_until=NULL,last_error=NULL
                WHERE classification_jobs.status<>'SUCCEEDED'
                """, id);
    }
}
