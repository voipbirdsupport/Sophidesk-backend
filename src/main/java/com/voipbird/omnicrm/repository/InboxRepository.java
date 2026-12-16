package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.dto.InboxDtos.Conversation;
import com.voipbird.omnicrm.dto.InboxDtos.PendingEmail;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.enums.*;
import com.voipbird.omnicrm.model.ReplyRoute;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;

@Repository
@RequiredArgsConstructor
public class InboxRepository {
    private static final String NATIVE_ROUTES = """
            SELECT e.id event_id,t.id ticket_id,t.department_id,c.id integration_id,c.provider,e.channel,
                   e.to_address sender,e.from_address recipient,coalesce(j.subject,t.subject) subject,j.original_message_id,e.occurred_at
            FROM communication_events e JOIN tickets t ON t.id=e.ticket_id
            JOIN communication_receipts r ON r.event_id=e.id
            LEFT JOIN email_identity_jobs j ON j.source_key=r.source_key AND j.external_event_id=r.external_event_id
            JOIN integration_configs c ON r.source_key='INTEGRATION:'||c.id::text
            JOIN departments d ON d.id=t.department_id
            WHERE t.deleted_at IS NULL AND c.active AND d.active AND c.department_id=t.department_id AND t.status IN ('OPEN','IN_PROGRESS')
              AND e.from_address IS NOT NULL AND e.to_address IS NOT NULL
              AND ((c.provider='EMAIL_SMTP_IMAP' AND e.event_type='EMAIL_INBOUND' AND (r.external_event_id LIKE 'imap:%' OR r.external_event_id LIKE 'graph:%'))
                OR (c.provider='WHATSAPP_CLOUD' AND e.event_type='WHATSAPP_INBOUND' AND r.external_event_id LIKE 'meta:%')
                OR (c.provider='FACEBOOK_MESSENGER' AND e.event_type='FACEBOOK_MESSENGER_INBOUND' AND r.external_event_id LIKE 'meta:%')
                OR (c.provider='INSTAGRAM' AND e.event_type='INSTAGRAM_INBOUND' AND r.external_event_id LIKE 'meta:%'))
            """;
    private static final RowMapper<ReplyRoute> ROUTE = (rs, n) -> new ReplyRoute(uuid(rs, "event_id"), uuid(rs, "ticket_id"), uuid(rs, "department_id"), uuid(rs, "integration_id"), IntegrationProvider.valueOf(rs.getString("provider")), Channel.valueOf(rs.getString("channel")), rs.getString("sender"), rs.getString("recipient"), rs.getString("subject"), rs.getString("original_message_id"), instant(rs, "occurred_at"));
    private final NamedParameterJdbcTemplate jdbc;

    static UUID uuid(ResultSet rs, String field) throws SQLException {
        return rs.getObject(field, UUID.class);
    }

    static Instant instant(ResultSet rs, String field) throws SQLException {
        return rs.getObject(field, OffsetDateTime.class).toInstant();
    }

    public Optional<ReplyRoute> route(UUID ticketId, UUID eventId) {
        return jdbc.query(NATIVE_ROUTES + " AND t.id=:ticket AND e.id=:event", Map.of("ticket", ticketId, "event", eventId), ROUTE).stream().findFirst();
    }

    public List<ReplyRoute> routes(UUID ticketId) {
        // Latest inbound event for each distinct account and recipient; no unbounded history response.
        return jdbc.query("SELECT * FROM (SELECT DISTINCT ON (integration_id,recipient) * FROM (" + NATIVE_ROUTES + " AND t.id=:ticket) routes ORDER BY integration_id,recipient,occurred_at DESC,event_id DESC) latest ORDER BY occurred_at DESC,event_id DESC LIMIT 100", Map.of("ticket", ticketId), ROUTE);
    }

    public PageResponse<Conversation> list(boolean all, UUID actor, Set<UUID> departments, Channel channel, TicketStatus status, String search, int page, int size) {
        return list(all, actor, departments, channel, status, search, page, size, false);
    }

    public PageResponse<Conversation> list(boolean all, UUID actor, Set<UUID> departments, Channel channel, TicketStatus status, String search, int page, int size, boolean exactPhone) {
        if (!all && departments.isEmpty()) return new PageResponse<>(List.of(), page, size, 0, 0);
        var p = new MapSqlParameterSource().addValue("limit", size).addValue("offset", (long) page * size);
        StringBuilder where = new StringBuilder(" WHERE d.active AND t.deleted_at IS NULL ");
        if (!all) {
            where.append(" AND t.department_id IN (:departments) AND " + com.voipbird.omnicrm.security.TicketVisibility.SQL);
            p.addValue("departments", departments).addValue("actor", actor);
        }
        if (channel != null) {
            where.append(" AND EXISTS (SELECT 1 FROM communication_events ce WHERE ce.ticket_id=t.id AND ce.channel=:channel)");
            p.addValue("channel", channel.name());
        }
        if (status != null) {
            where.append(" AND t.status=:status");
            p.addValue("status", status.name());
        }
        if (exactPhone) {
            where.append(" AND ((t.customer_profile_id IS NULL AND t.phone=:q) OR EXISTS (SELECT 1 FROM customer_identifiers a WHERE a.customer_id=t.customer_profile_id AND a.kind='PHONE' AND a.value=:q))");
            p.addValue("q", search);
        } else if (search != null && !search.isBlank()) {
            where.append(" AND (strpos(lower(t.subject),:q)>0 OR strpos(lower(coalesce(t.customer_name,'')),:q)>0 OR strpos(lower(coalesce(t.phone,'')),:q)>0 OR strpos(lower(coalesce(t.email,'')),:q)>0 OR strpos(lower(coalesce(cp.name,'')),:q)>0 OR EXISTS (SELECT 1 FROM customer_identifiers a WHERE a.customer_id=t.customer_profile_id AND strpos(a.value,:q)>0))");
            p.addValue("q", search.strip().toLowerCase(Locale.ROOT));
        }
        String base = " FROM tickets t JOIN departments d ON d.id=t.department_id LEFT JOIN customer_profiles cp ON cp.id=t.customer_profile_id LEFT JOIN app_users assignee ON assignee.id=t.assigned_user_id ";
        where.append(com.voipbird.omnicrm.util.OperationalDates.named("coalesce((SELECT max(e.occurred_at) FROM communication_events e WHERE e.ticket_id=t.id),t.created_at)", p));
        long count = Objects.requireNonNull(jdbc.queryForObject("SELECT count(*)" + base + where, p, Long.class));
        String sql = """
                SELECT t.id,t.subject,coalesce(cp.name,t.customer_name) customer_name,t.phone,t.email,t.customer_type,t.status,t.priority,t.department_id,
                    d.name department_name,t.assigned_user_id,assignee.display_name assigned_user_name,
                    coalesce(recent.channel,t.channel) latest_channel,coalesce(recent.occurred_at,t.created_at) last_activity,
                    left(coalesce(recent.message_body,recent.event_type,''),200) preview,
                    (SELECT count(*) FROM ticket_tasks k WHERE k.ticket_id=t.id AND k.status IN ('OPEN','IN_PROGRESS')) open_tasks
                """ + base + " LEFT JOIN LATERAL (SELECT channel,occurred_at,message_body,event_type FROM communication_events e WHERE e.ticket_id=t.id ORDER BY occurred_at DESC,id DESC LIMIT 1) recent ON true " + where + (exactPhone ? " ORDER BY CASE WHEN t.status IN ('OPEN','IN_PROGRESS') THEN 0 ELSE 1 END,last_activity DESC,t.id DESC LIMIT :limit OFFSET :offset" : " ORDER BY last_activity DESC,t.id DESC LIMIT :limit OFFSET :offset");
        var rows = jdbc.query(sql, p, (rs, n) -> new Conversation(uuid(rs, "id"), rs.getString("subject"), rs.getString("customer_name"), rs.getString("phone"), rs.getString("email"), CustomerType.valueOf(rs.getString("customer_type")), TicketStatus.valueOf(rs.getString("status")), Priority.valueOf(rs.getString("priority")), uuid(rs, "department_id"), Channel.valueOf(rs.getString("latest_channel")), instant(rs, "last_activity"), rs.getString("preview"), rs.getLong("open_tasks"), rs.getString("department_name"), uuid(rs, "assigned_user_id"), rs.getString("assigned_user_name")));
        return new PageResponse<>(rows, page, size, count, (int) Math.min(Integer.MAX_VALUE, (count + size - 1) / size));
    }

    public PageResponse<PendingEmail> pendingEmail(boolean all, Set<UUID> departments, int page, int size) {
        if (!all) return new PageResponse<>(List.of(), page, size, 0, 0);
        var p = new MapSqlParameterSource().addValue("limit", size).addValue("offset", (long) page * size);
        String where = " FROM email_identity_jobs j JOIN departments d ON d.id=j.department_id WHERE d.active AND j.status<>'SUCCEEDED'";
        if (!all) {
            where += " AND j.department_id IN (:departments)";
            p.addValue("departments", departments);
        }
        where += com.voipbird.omnicrm.util.OperationalDates.named("j.occurred_at", p);
        long count = Objects.requireNonNull(jdbc.queryForObject("SELECT count(*)" + where, p, Long.class));
        var rows = jdbc.query("SELECT j.*,d.name department_name" + where + " ORDER BY j.occurred_at DESC,j.source_key,j.external_event_id LIMIT :limit OFFSET :offset", p, (rs, n) -> new PendingEmail(rs.getString("source_key") + ":" + rs.getString("external_event_id"), uuid(rs, "department_id"), rs.getString("sender"), rs.getString("subject"), instant(rs, "occurred_at"), rs.getString("status"), rs.getString("department_name")));
        return new PageResponse<>(rows, page, size, count, (int) Math.min(Integer.MAX_VALUE, (count + size - 1) / size));
    }
}
