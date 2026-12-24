package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.dto.PerformanceDtos.*;
import com.voipbird.omnicrm.security.TicketVisibility;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Repository;
import java.time.*;
import java.util.*;
@Repository @RequiredArgsConstructor
public class PerformanceRepository {
    private final NamedParameterJdbcTemplate jdbc;
    private static String scope(boolean admin,boolean departmentFilter){return scope(admin,departmentFilter,true);}
    private static String scope(boolean admin,boolean departmentFilter,boolean ownedOnly){
        return "WITH visible_tickets AS (SELECT t.* FROM tickets t JOIN departments d ON d.id=t.department_id WHERE t.deleted_at IS NULL "+
            (admin?"":" AND d.active AND EXISTS(SELECT 1 FROM user_departments ud WHERE ud.user_id=:actor AND ud.department_id=t.department_id) "+(ownedOnly?" AND "+TicketVisibility.SQL:""))+
            (departmentFilter?" AND t.department_id=:department":"")+") ";
    }
    public TicketCounts snapshot(UUID actor,boolean admin,UUID department,UUID agent){
        var params=new MapSqlParameterSource().addValue("actor",actor).addValue("department",department).addValue("agent",agent);
        return jdbc.queryForObject(scope(admin,department!=null)+"""
          SELECT count(*) total,count(*) FILTER(WHERE status='OPEN') open_count,
             count(*) FILTER(WHERE status='IN_PROGRESS') progress_count,count(*) FILTER(WHERE status='RESOLVED') resolved_count,
             count(*) FILTER(WHERE status='CLOSED') closed_count,count(*) FILTER(WHERE customer_type='LEAD' AND status IN ('OPEN','IN_PROGRESS')) open_leads
          FROM visible_tickets
          """+(admin&&agent!=null?" WHERE assigned_user_id=:agent":""),params,(rs,n)->new TicketCounts(rs.getLong("total"),rs.getLong("open_count"),rs.getLong("progress_count"),rs.getLong("resolved_count"),rs.getLong("closed_count"),rs.getLong("open_leads")));
    }
    public List<AgentRow> activity(UUID actor,boolean admin,UUID department,UUID agent,Instant start,Instant end){
        if(!admin)agent=Objects.requireNonNull(actor);
        var params=new MapSqlParameterSource().addValue("actor",actor).addValue("department",department).addValue("agent",agent)
                .addValue("range_start",OffsetDateTime.ofInstant(start,ZoneOffset.UTC)).addValue("range_end",OffsetDateTime.ofInstant(end,ZoneOffset.UTC));
        // Non-admins can only query themselves, even if another agent participated in a visible ticket.
        String eventScope=agent==null?"":" AND e.agent_user_id=:agent";
        String closeScope=agent==null?"":" AND a.actor_id=:agent";
        String sql=scope(admin,department!=null,false)+", events AS (SELECT e.* FROM communication_events e JOIN visible_tickets t ON t.id=e.ticket_id WHERE e.deleted_at IS NULL AND (e.event_type='WHATSAPP_GROUP_REPLY' OR e.channel='CALL' AND e.event_type IN ('INBOUND_ANSWERED','INBOUND_MISSED','OUTBOUND_ANSWERED','OUTBOUND_UNANSWERED') OR (e.channel='EMAIL' AND e.event_type='EMAIL_OUTBOUND_OBSERVED' AND e.agent_user_id IS NOT NULL) OR EXISTS(SELECT 1 FROM outbound_messages o WHERE o.event_id=e.id AND o.status='SENT')) AND coalesce(e.call_ended_at,e.occurred_at)>=:range_start AND coalesce(e.call_ended_at,e.occurred_at)<:range_end"+eventScope+")"+"""
          , activity_counts AS (
            SELECT agent_user_id actor_id,
              count(*) FILTER(WHERE event_type='INBOUND_ANSWERED') inbound_answered,
              count(*) FILTER(WHERE event_type='INBOUND_MISSED') inbound_missed,
              count(*) FILTER(WHERE event_type='OUTBOUND_ANSWERED') outbound_answered,
              count(*) FILTER(WHERE event_type='OUTBOUND_UNANSWERED') outbound_unanswered,
              count(*) FILTER(WHERE channel<>'CALL') messages_sent
            FROM events WHERE coalesce(call_ended_at,occurred_at)>=:range_start GROUP BY agent_user_id
          ), inbound AS (
            SELECT id,ticket_id,agent_user_id,call_ended_at,
              lead(call_ended_at) OVER(PARTITION BY ticket_id,agent_user_id ORDER BY call_ended_at,id) next_inbound
            FROM events WHERE event_type='INBOUND_ANSWERED' AND agent_user_id IS NOT NULL AND call_ended_at IS NOT NULL
          ), follow_counts AS (
            SELECT i.agent_user_id actor_id,count(*) trackable_inbound,count(x.first_attempt) followed_up,count(x.first_response) responded,
              coalesce(sum(floor(extract(epoch FROM (x.first_response-i.call_ended_at)))),0)::bigint response_seconds_total
            FROM inbound i LEFT JOIN LATERAL (
              SELECT min(o.occurred_at) first_attempt,
                min(o.occurred_at) FILTER(WHERE o.event_type='OUTBOUND_ANSWERED' OR o.channel<>'CALL') first_response
              FROM events o
              WHERE o.ticket_id=i.ticket_id AND o.agent_user_id=i.agent_user_id
                AND (o.event_type IN ('OUTBOUND_ANSWERED','OUTBOUND_UNANSWERED') OR o.channel<>'CALL')
                AND o.occurred_at>=i.call_ended_at AND (i.next_inbound IS NULL OR o.occurred_at<i.next_inbound)
            ) x ON true WHERE i.call_ended_at>=:range_start GROUP BY i.agent_user_id
          ), closures AS (
            SELECT a.actor_id,count(*) tickets_closed,count(*) FILTER(WHERE a.action='CLOSE_LEAD_TICKET') leads_closed
            FROM audit_events a JOIN visible_tickets t ON t.id=a.entity_id
            WHERE a.entity_type='TICKET' AND a.action IN ('CLOSE_TICKET','CLOSE_LEAD_TICKET')
              AND a.occurred_at>=:range_start AND a.occurred_at<:range_end
          """+closeScope+"""
            GROUP BY a.actor_id
          ), solved AS (
            SELECT a.actor_id,count(DISTINCT a.entity_id) solved FROM audit_events a JOIN visible_tickets t ON t.id=a.entity_id
            WHERE a.entity_type='TICKET' AND a.action IN ('RESOLVE_TICKET','CLOSE_TICKET','CLOSE_LEAD_TICKET')
              AND a.occurred_at>=:range_start AND a.occurred_at<:range_end
          """+closeScope+"""
            GROUP BY a.actor_id
          ), first_messages AS (
            SELECT DISTINCT ON (e.ticket_id) e.ticket_id,e.agent_user_id,e.occurred_at,
              extract(epoch FROM (e.occurred_at-i.received)) elapsed
            FROM communication_events e JOIN visible_tickets t ON t.id=e.ticket_id
            JOIN LATERAL (SELECT min(x.occurred_at) received FROM communication_events x
               WHERE x.ticket_id=e.ticket_id AND x.deleted_at IS NULL AND x.channel<>'CALL'
                 AND x.event_type LIKE '%_INBOUND') i ON i.received<=e.occurred_at
            WHERE e.channel<>'CALL' AND e.deleted_at IS NULL AND e.agent_user_id IS NOT NULL
              AND (e.event_type IN ('WHATSAPP_GROUP_REPLY','EMAIL_OUTBOUND_OBSERVED')
                   OR EXISTS(SELECT 1 FROM outbound_messages o WHERE o.event_id=e.id AND o.status='SENT'))
            ORDER BY e.ticket_id,e.occurred_at,e.id
          ), speed AS (
            SELECT e.agent_user_id actor_id,avg(elapsed) seconds FROM first_messages e
            WHERE e.occurred_at>=:range_start AND e.occurred_at<:range_end
          """+eventScope+"""
            GROUP BY e.agent_user_id
          ), actors AS (SELECT actor_id FROM activity_counts UNION SELECT actor_id FROM follow_counts UNION SELECT actor_id FROM closures
              UNION SELECT actor_id FROM solved UNION SELECT actor_id FROM speed)
          SELECT actors.actor_id,u.display_name,u.extension,coalesce(s.solved,0) solved,v.seconds,
            coalesce(a.inbound_answered,0) inbound_answered,coalesce(a.inbound_missed,0) inbound_missed,
            coalesce(a.outbound_answered,0) outbound_answered,coalesce(a.outbound_unanswered,0) outbound_unanswered,
            coalesce(a.messages_sent,0) messages_sent,coalesce(f.trackable_inbound,0) trackable_inbound,
            coalesce(f.followed_up,0) followed_up,coalesce(f.responded,0) responded,coalesce(f.response_seconds_total,0) response_seconds_total,
            coalesce(c.tickets_closed,0) tickets_closed,coalesce(c.leads_closed,0) leads_closed
          FROM actors LEFT JOIN app_users u ON u.id=actors.actor_id
          LEFT JOIN solved s ON s.actor_id=actors.actor_id LEFT JOIN speed v ON v.actor_id=actors.actor_id
          LEFT JOIN activity_counts a ON a.actor_id IS NOT DISTINCT FROM actors.actor_id
          LEFT JOIN follow_counts f ON f.actor_id IS NOT DISTINCT FROM actors.actor_id
          LEFT JOIN closures c ON c.actor_id IS NOT DISTINCT FROM actors.actor_id
          ORDER BY lower(u.display_name) NULLS LAST,actors.actor_id
          """;
        return jdbc.query(sql,params,(rs,n)->{
            var m=new Metrics(rs.getLong("inbound_answered"),rs.getLong("inbound_missed"),rs.getLong("outbound_answered"),rs.getLong("outbound_unanswered"),rs.getLong("messages_sent"),rs.getLong("trackable_inbound"),rs.getLong("followed_up"),rs.getLong("responded"),rs.getLong("response_seconds_total"),rs.getLong("tickets_closed"),rs.getLong("leads_closed"));
            return new AgentRow(rs.getObject("actor_id",UUID.class),Objects.toString(rs.getString("display_name"),"Unmapped / unassigned"),rs.getString("extension"),m,m.averageResponseSeconds(),rs.getLong("solved"),rs.getObject("seconds")==null?null:rs.getDouble("seconds"));
        });
    }
}
