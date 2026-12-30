package com.voipbird.omnicrm.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AttendanceClockOut {
    private final JdbcTemplate db;
    private final Clock clock;

    @Scheduled(fixedDelay=30000)
    public void closeOverdue() {
        // Skip employees being updated by a clock action. The next sweep can close them.
        db.update("""
            WITH overdue AS (
                SELECT id FROM attendance_shifts
                WHERE ended_at IS NULL AND (started_at AT TIME ZONE 'Asia/Dubai')::date < (? AT TIME ZONE 'Asia/Dubai')::date
                FOR UPDATE SKIP LOCKED
            )
            """ + CLOSE + " AND s.id IN (SELECT id FROM overdue)", now());
    }

    public void closeOverdue(UUID employeeId) {
        db.update(CLOSE + """
             AND s.employee_id=? AND (s.started_at AT TIME ZONE 'Asia/Dubai')::date < (? AT TIME ZONE 'Asia/Dubai')::date
            """,employeeId,now());
    }

    private OffsetDateTime now(){return OffsetDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);}

    private static final String CLOSE = """
        UPDATE attendance_shifts s
        SET auto_closed_at = (((s.started_at AT TIME ZONE 'Asia/Dubai')::date + 1)::timestamp AT TIME ZONE 'Asia/Dubai'),
            ended_at = greatest(s.started_at, least(
                (((s.started_at AT TIME ZONE 'Asia/Dubai')::date + 1)::timestamp AT TIME ZONE 'Asia/Dubai'),
                (((s.started_at AT TIME ZONE 'Asia/Dubai')::date
                   + CASE WHEN s.office_closes < s.office_opens THEN 1 ELSE 0 END
                   + s.office_closes) AT TIME ZONE 'Asia/Dubai')))
        WHERE s.ended_at IS NULL
        """;
}
