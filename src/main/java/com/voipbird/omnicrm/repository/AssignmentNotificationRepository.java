package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.dto.AssignmentNotificationDtos.Item;
import com.voipbird.omnicrm.dto.AssignmentNotificationDtos.Summary;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class AssignmentNotificationRepository {
    // Current owner and current membership are checked on every read AND acknowledgment.
    // Super Admin sees their own assigned notifications, not another user's notification stream.
    private static final String VISIBLE = """
            FROM ticket_assignment_notifications n JOIN tickets t ON t.id=n.ticket_id
            JOIN departments d ON d.id=t.department_id JOIN app_users u ON u.id=n.recipient_user_id
            WHERE n.recipient_user_id=:actor AND t.assigned_user_id=:actor
            AND n.department_id=t.department_id AND n.superseded_at IS NULL AND t.deleted_at IS NULL
            AND d.active AND u.active AND u.deleted_at IS NULL
            AND EXISTS(SELECT 1 FROM user_departments ud WHERE ud.user_id=:actor AND ud.department_id=t.department_id)
            """;
    private final NamedParameterJdbcTemplate jdbc;

    public Summary list(UUID actor) {
        var args = Map.of("actor", actor);
        long count = Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) " + VISIBLE + " AND n.read_at IS NULL", args, Long.class));
        var rows = jdbc.query("SELECT n.id,n.ticket_id,n.recipient_user_id,t.subject,t.status,t.channel,n.created_at,n.read_at " + VISIBLE +
                " ORDER BY (n.read_at IS NULL) DESC,n.created_at DESC,n.id DESC LIMIT 25", args, (rs, i) -> {
            var read = rs.getObject("read_at", OffsetDateTime.class);
            return new Item(rs.getObject("id", UUID.class), rs.getObject("ticket_id", UUID.class), rs.getObject("recipient_user_id", UUID.class), rs.getString("subject"), rs.getString("status"), rs.getString("channel"), rs.getObject("created_at", OffsetDateTime.class).toInstant(), read == null ? null : read.toInstant());
        });
        return new Summary(count, rows);
    }

    public int markRead(UUID actor, UUID id) {
        return jdbc.update("UPDATE ticket_assignment_notifications SET read_at=now() WHERE read_at IS NULL AND id IN (SELECT n.id " + VISIBLE + " AND n.id=:id)", Map.of("actor", actor, "id", id));
    }

    public int markAllRead(UUID actor) {
        return jdbc.update("UPDATE ticket_assignment_notifications SET read_at=now() WHERE read_at IS NULL AND id IN (SELECT n.id " + VISIBLE + ")", Map.of("actor", actor));
    }
}
