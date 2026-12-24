package com.voipbird.omnicrm.integration.meta;

import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.util.*;
import static com.voipbird.omnicrm.enums.IntegrationProvider.WHATSAPP_CLOUD;

@Service @RequiredArgsConstructor
public class SupportRouting {
    private final JdbcTemplate db;
    private final ProviderConfigService configs;
    private final MetaOutboundClient meta;
    static final String WAIT="Please wait while I connect you with an agent.";
    record Notice(UUID event,UUID ticket,UUID integration,UUID department,String account,String destination,boolean group){}

    static void route(JdbcTemplate db,UUID ticket,UUID event,UUID integration,String account,
                      String destination,UUID group,String context,boolean acknowledge){
        // Read only recent customer messages from this ticket. Never forward internal notes to AI.
        var earlier=db.queryForList("SELECT left(message_body,1000) FROM communication_events WHERE ticket_id=? AND id<>? AND deleted_at IS NULL AND event_type IN ('WHATSAPP_GROUP_INBOUND','WHATSAPP_INBOUND','EMAIL_INBOUND') ORDER BY occurred_at DESC LIMIT 5",
            String.class,ticket,event);
        context=context+" "+String.join(" ",earlier);
        // Only server-side membership and grants can determine the assignee.
        db.update("""
            WITH candidate AS (
              SELECT u.id, count(*) FILTER (WHERE position(replace(s.skill,'-','') in replace(lower(?),'-',''))>0) AS score,
                (SELECT count(*) FROM tickets w WHERE w.assigned_user_id=u.id AND w.deleted_at IS NULL
                  AND w.status IN ('OPEN','IN_PROGRESS')) AS workload
              FROM tickets t JOIN user_departments d ON d.department_id=t.department_id
              JOIN app_users u ON u.id=d.user_id JOIN support_skills s ON s.user_id=u.id
              WHERE t.id=? AND u.active AND u.deleted_at IS NULL
                AND (cast(? AS uuid) IS NULL OR EXISTS(SELECT 1 FROM wa_group_agents g WHERE g.group_key=? AND g.user_id=u.id))
                AND (u.system_admin OR 2=(SELECT count(DISTINCT m.code) FROM user_roles ur
                  JOIN app_roles r ON r.id=ur.role_id AND r.active
                  JOIN role_module_grants p ON p.role_id=r.id AND p.can_read
                  JOIN app_modules m ON m.id=p.module_id AND m.active
                  WHERE ur.user_id=u.id AND m.code IN ('TICKETS','INBOX')))
              GROUP BY u.id ORDER BY score DESC,workload,u.id LIMIT 1
            )
            UPDATE tickets t SET assigned_user_id=c.id,version=version+1,updated_at=now()
            FROM candidate c WHERE t.id=? AND t.assigned_user_id IS NULL AND NOT t.routing_locked
            AND t.status IN ('OPEN','IN_PROGRESS') AND t.deleted_at IS NULL
            """,context,ticket,group,group,ticket);
        if(acknowledge)db.update("""
            INSERT INTO handoff_notices(event_id,ticket_id,integration_id,account,destination,group_key)
            SELECT ?,t.id,?,?,?,? FROM tickets t WHERE t.id=? AND t.status IN ('OPEN','IN_PROGRESS') AND t.deleted_at IS NULL
            AND NOT EXISTS(SELECT 1 FROM handoff_notices h WHERE h.ticket_id=t.id
             AND h.integration_id=? AND h.destination=? AND h.group_key IS NOT DISTINCT FROM ?
             AND h.updated_at>now()-interval '5 minutes')
            ON CONFLICT DO NOTHING
            """,event,integration,account,destination,group,ticket,integration,destination,group);
    }

    @Scheduled(fixedDelayString="${app.support.notice-ms:2000}")
    public void deliver(){
        db.update("UPDATE handoff_notices SET status='SKIPPED' WHERE status='READY' AND updated_at<now()-interval '5 minutes'");
        db.update("UPDATE handoff_notices SET status='UNKNOWN' WHERE status='SENDING' AND updated_at<now()-interval '2 minutes'");
        var due=db.query("""
            WITH candidate AS (
              SELECT h.event_id,t.department_id FROM handoff_notices h
              JOIN communication_events e ON e.id=h.event_id JOIN tickets t ON t.id=h.ticket_id
              JOIN departments d ON d.id=t.department_id AND d.active
              WHERE h.status='READY' AND h.updated_at>now()-interval '5 minutes'
                AND e.occurred_at BETWEEN now()-interval '24 hours' AND now()+interval '5 minutes'
                AND t.status IN ('OPEN','IN_PROGRESS') AND t.deleted_at IS NULL AND e.deleted_at IS NULL
                AND ((h.group_key IS NULL AND e.event_type='WHATSAPP_INBOUND' AND e.from_address=h.destination AND e.to_address=h.account)
                  OR EXISTS(SELECT 1 FROM wa_support_groups w WHERE w.id=h.group_key AND w.integration_id=h.integration_id
                    AND w.department_id=t.department_id AND w.phone_id=h.account AND w.group_id=h.destination
                    AND e.event_type='WHATSAPP_GROUP_INBOUND' AND e.to_address=w.group_id))
                AND NOT EXISTS(SELECT 1 FROM communication_events sent
                  WHERE sent.ticket_id=t.id AND sent.agent_user_id IS NOT NULL AND sent.channel='WHATSAPP'
                    AND sent.occurred_at>=e.occurred_at AND (
                      (sent.event_type='WHATSAPP_GROUP_REPLY' AND h.group_key IS NOT NULL AND sent.to_address=h.destination)
                      OR (sent.event_type='WHATSAPP_CLOUD_OUTBOUND' AND sent.from_address=h.account AND
                        sent.to_address=CASE WHEN h.group_key IS NULL THEN h.destination ELSE 'group:'||h.destination END)))
                AND (h.group_key IS NOT NULL OR EXISTS(
                  SELECT 1 FROM ai_prompts p WHERE p.integration_id=h.integration_id AND p.enabled AND p.account=h.account))
              ORDER BY h.updated_at LIMIT 1 FOR UPDATE OF h SKIP LOCKED
            )
            UPDATE handoff_notices h SET status='SENDING',updated_at=now() FROM candidate c
            WHERE c.event_id=h.event_id RETURNING h.*,c.department_id
            """,(r,n)->new Notice(r.getObject("event_id",UUID.class),r.getObject("ticket_id",UUID.class),
                r.getObject("integration_id",UUID.class),r.getObject("department_id",UUID.class),
                r.getString("account"),r.getString("destination"),r.getObject("group_key")!=null));
        if(due.isEmpty())return;
        var n=due.getFirst();
        try{
            var c=configs.require(n.integration(),WHATSAPP_CLOUD);
            if(!c.departmentId().equals(n.department())||!c.setting("phoneNumberId").equals(n.account()))
                throw new IllegalStateException("Channel changed");
            String id=n.group()?meta.sendGroup(c,n.destination(),WAIT):meta.sendText(c,n.destination(),WAIT);
            db.update("UPDATE handoff_notices SET status='ACCEPTED',provider_id=?,updated_at=now() WHERE event_id=?",id,n.event());
        }catch(RuntimeException error){
            db.update("UPDATE handoff_notices SET status='UNKNOWN',updated_at=now() WHERE event_id=?",n.event());
        }
    }
}
