package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.model.IncomingCommunication;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class EmailIdentityRepository {
    private final JdbcTemplate jdbc;

    public void stage(IncomingCommunication e, String originalMessageId) {
        jdbc.update("""
                INSERT INTO email_identity_jobs(source_key,external_event_id,department_id,subject,sender,recipient,message_body,occurred_at,original_message_id)
                VALUES (?,?,?,?,?,?,?,?,?) ON CONFLICT(source_key,external_event_id) DO NOTHING
                """, e.sourceKey(), e.externalEventId(), e.departmentId(), e.subject(), e.email(), e.toAddress(), e.messageBody(), OffsetDateTime.ofInstant(e.occurredAt(), ZoneOffset.UTC), originalMessageId);
    }

    public void graphMetadata(String source, String external, String key, String conversation) {
        jdbc.update("update email_identity_jobs set graph_mailbox_key=?,graph_conversation_id=? where source_key=? and external_event_id=? and graph_conversation_id is null", key, conversation, source, external);
    }

    public boolean exists(String source, String external) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from email_identity_jobs where source_key=? and external_event_id=?)", Boolean.class, source, external));
    }

    public Optional<Claim> claim() {
        UUID token = UUID.randomUUID();
        return jdbc.query("""
                WITH candidate AS (SELECT source_key,external_event_id FROM email_identity_jobs
                 WHERE (status IN ('READY','RETRY') AND next_attempt_at<=now()) OR (status='PROCESSING' AND lease_until<now())
                 ORDER BY next_attempt_at,source_key,external_event_id LIMIT 1 FOR UPDATE SKIP LOCKED)
                UPDATE email_identity_jobs j SET status='PROCESSING',attempts=least(attempts,1000000)+1,lease_token=?,lease_until=now()+interval '90 seconds'
                FROM candidate c WHERE j.source_key=c.source_key AND j.external_event_id=c.external_event_id RETURNING j.*
                """, (rs, n) -> {
            String sender = rs.getString("sender");
            return new Claim(new IncomingCommunication(rs.getString("source_key"), rs.getString("external_event_id"), rs.getObject("department_id", UUID.class), Channel.EMAIL, rs.getString("subject"), null, sender, sender, "EMAIL_INBOUND", sender, rs.getString("recipient"), rs.getString("message_body"), null, null, null, rs.getObject("occurred_at", OffsetDateTime.class).toInstant()), token, rs.getInt("attempts"));
        }, token).stream().findFirst();
    }

    public boolean owns(Claim c) {
        return !jdbc.query("select 1 from email_identity_jobs where source_key=? and external_event_id=? and status='PROCESSING' and lease_token=? and lease_until>now() for update", (rs, n) -> 1, c.event().sourceKey(), c.event().externalEventId(), c.token()).isEmpty();
    }

    public void complete(Claim c, UUID ticket) {
        jdbc.update("update email_identity_jobs set status='SUCCEEDED',ticket_id=?,lease_token=null,lease_until=null,last_error=null,message_body=null where source_key=? and external_event_id=? and lease_token=?", ticket, c.event().sourceKey(), c.event().externalEventId(), c.token());
    }

    public void retry(Claim c) {
        long delay = Math.min(3600L, 30L * (1L << Math.min(c.attempts() - 1, 7)));
        jdbc.update("update email_identity_jobs set status='RETRY',lease_token=null,lease_until=null,last_error='EMAIL_IMPORT_FAILED',next_attempt_at=now()+(? * interval '1 second') where source_key=? and external_event_id=? and lease_token=?", delay, c.event().sourceKey(), c.event().externalEventId(), c.token());
    }

    public record Claim(IncomingCommunication event, UUID token, int attempts) {
    }
}
