package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.dto.CallFollowupDtos.Followup;
import com.voipbird.omnicrm.enums.ClassificationState;
import com.voipbird.omnicrm.enums.CustomerType;
import com.voipbird.omnicrm.security.TicketVisibility;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class CallFollowupRepository {
    private static final String FROM = """
            FROM call_followups f JOIN tickets t ON t.id=f.ticket_id
            JOIN communication_events e ON e.id=f.event_id JOIN departments d ON d.id=t.department_id
            JOIN app_users u ON u.id=f.user_id
            WHERE t.deleted_at IS NULL AND f.user_id=:actor AND f.acknowledged_at IS NULL AND d.active
            AND e.agent_user_id=f.user_id AND e.agent_extension=u.extension AND u.active AND u.deleted_at IS NULL
            AND e.event_type IN ('INBOUND_ANSWERED','OUTBOUND_ANSWERED','OUTBOUND_UNANSWERED')
            AND EXISTS(SELECT 1 FROM user_departments ud WHERE ud.user_id=:actor AND ud.department_id=t.department_id)
            AND (t.classification_state IN ('CLASSIFIED','FAILED','AWAITING_PHONE') OR f.created_at<=now()-interval '15 seconds')
            AND
            """ + TicketVisibility.SQL;
    private final NamedParameterJdbcTemplate jdbc;

    public List<Followup> pending(UUID actor) {
        return jdbc.query("SELECT f.event_id,f.ticket_id,f.task_id,f.user_id,f.created_at,t.phone,t.customer_name,t.customer_type,t.classification_state,e.event_type,e.agent_extension " + FROM + " ORDER BY f.created_at,f.event_id LIMIT 25", Map.of("actor", actor), (rs, n) -> new Followup(rs.getObject("event_id", UUID.class), rs.getObject("ticket_id", UUID.class), rs.getObject("task_id", UUID.class), rs.getObject("user_id", UUID.class), rs.getString("phone"), rs.getString("customer_name"), CustomerType.valueOf(rs.getString("customer_type")), ClassificationState.valueOf(rs.getString("classification_state")), rs.getString("event_type"), rs.getString("agent_extension"), rs.getObject("created_at", OffsetDateTime.class).toInstant()));
    }

    public boolean acknowledge(UUID actor, UUID event) {
        return jdbc.update("UPDATE call_followups SET acknowledged_at=now() WHERE event_id=:event AND user_id=:actor AND acknowledged_at IS NULL AND event_id IN (SELECT f.event_id " + FROM + ")", Map.of("event", event, "actor", actor)) == 1;
    }
}
