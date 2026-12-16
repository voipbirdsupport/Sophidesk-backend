package com.voipbird.omnicrm.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class ClassificationJobRepository {
    private final JdbcTemplate jdbc;

    public Optional<Claim> claim(boolean emailLookup) {
        UUID lease = UUID.randomUUID();
        var rows = jdbc.query("""
                WITH candidate AS (SELECT j.ticket_id FROM classification_jobs j WHERE EXISTS(SELECT 1 FROM tickets t WHERE t.id=j.ticket_id AND t.deleted_at IS NULL
                        AND (t.phone IS NOT NULL OR (? AND t.email IS NOT NULL))) AND
                    ((j.status IN ('READY','RETRY') AND j.next_attempt_at<=now()) OR (j.status='PROCESSING' AND j.lease_until<now()))
                    ORDER BY j.next_attempt_at,j.ticket_id LIMIT 1 FOR UPDATE SKIP LOCKED),
                claimed AS (UPDATE classification_jobs j SET status='PROCESSING',attempts=least(j.attempts,1000000-1)+1,lease_token=?,lease_until=now()+interval '90 seconds'
                    FROM candidate c WHERE j.ticket_id=c.ticket_id RETURNING j.ticket_id,j.attempts)
                SELECT c.ticket_id,c.attempts,t.phone,t.email,t.department_id FROM claimed c JOIN tickets t ON t.id=c.ticket_id
                """, (rs, n) -> new Claim(rs.getObject("ticket_id", UUID.class), lease, rs.getInt("attempts"), rs.getString("phone"), rs.getString("email"), rs.getObject("department_id", UUID.class)), emailLookup, lease);
        return rows.stream().findFirst();
    }

    public boolean exists(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM classification_jobs WHERE ticket_id=?)", Boolean.class, id));
    }

    public boolean owns(Claim c) {
        return !jdbc.query("select 1 from classification_jobs where ticket_id=? and status='PROCESSING' and lease_token=? and lease_until>now() for update", (rs, n) -> 1, c.ticketId(), c.leaseToken()).isEmpty();
    }

    public void releaseChangedIdentity(Claim c) {
        jdbc.update("update classification_jobs set status='READY',attempts=0,lease_token=null,lease_until=null,last_error=null,next_attempt_at=now() where ticket_id=? and lease_token=?", c.ticketId(), c.leaseToken());
    }

    public void succeed(Claim c) {
        jdbc.update("update classification_jobs set status='SUCCEEDED',lease_token=null,lease_until=null,last_error=null where ticket_id=? and lease_token=?", c.ticketId(), c.leaseToken());
    }

    public void fail(Claim c, boolean terminal, long delaySeconds) {
        jdbc.update("update classification_jobs set status=?,lease_token=null,lease_until=null,last_error='LOOKUP_FAILED',next_attempt_at=now()+ (? * interval '1 second') where ticket_id=? and lease_token=?", terminal ? "FAILED" : "RETRY", delaySeconds, c.ticketId(), c.leaseToken());
    }

    public int retry(UUID id) {
        return jdbc.update("update classification_jobs set status='READY',attempts=0,next_attempt_at=now(),last_error=null where ticket_id=? and status='FAILED'", id);
    }

    public record Claim(UUID ticketId, UUID leaseToken, int attempts, String phone, String email, UUID departmentId) {
    }
}
