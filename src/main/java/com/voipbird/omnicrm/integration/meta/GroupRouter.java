package com.voipbird.omnicrm.integration.meta;

import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.model.IncomingCommunication;
import com.voipbird.omnicrm.repository.TicketAssignmentRepository;
import com.voipbird.omnicrm.service.*;
import com.voipbird.omnicrm.util.Hashing;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class GroupRouter {
    private final JdbcTemplate db;
    private final TicketAssignmentRepository assignments;
    private final CommunicationIngestService ingest;

    record Group(UUID id,String name){}
    record Target(UUID ticket,UUID event,String customer){}

    @Transactional(propagation=Propagation.MANDATORY)
    public void receive(Config account,String groupId,String message,String quoted,String phone,String body,Instant at){
        if(phone==null || groupId.isBlank())return;
        var groups=db.query("""
            SELECT id,name FROM wa_support_groups WHERE integration_id=? AND group_id=?
            AND phone_id=? AND department_id=? FOR UPDATE
            """,(r,n)->new Group(r.getObject(1,UUID.class),r.getString(2)),
            account.id(),groupId,account.setting("phoneNumberId"),account.departmentId());
        if(groups.isEmpty())return;
        var group=groups.getFirst();
        String key=Hashing.sha256(message);
        if(Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM wa_group_events WHERE group_key=? AND message_key=?)",Boolean.class,group.id(),key)))return;
        var users=db.query("SELECT user_id FROM wa_group_agents WHERE group_key=? AND phone=?",
            (r,n)->r.getObject(1,UUID.class),group.id(),phone);
        UUID ticket,event;
        String customer=phone;
        if(users.isEmpty()){
            var incoming=new IncomingCommunication("WA_GROUP:"+group.id(),"meta:"+key,account.departmentId(),account.provider().channel(),
                "WhatsApp group · "+group.name(),phone,null,phone,"WHATSAPP_GROUP_INBOUND",phone,groupId,body,null,null,null,at);
            var result=ingest.ingest(incoming);
            ticket=result.ticketId();
            event=result.eventId();
            if(result.taskCreated()&&AssistantQueue.human(body))
                SupportRouting.route(db,ticket,event,account.id(),account.setting("phoneNumberId"),groupId,group.id(),body,true);
        }else{
            assignments.lockDepartments(account.departmentId(),account.departmentId());
            var targets=db.query("""
                SELECT g.ticket_id,g.event_id,g.customer_phone FROM wa_group_events g
                JOIN tickets t ON t.id=g.ticket_id JOIN communication_events e ON e.id=g.event_id
                WHERE g.group_key=? AND t.department_id=? AND t.deleted_at IS NULL AND e.deleted_at IS NULL
                  AND t.status IN ('OPEN','IN_PROGRESS') AND e.occurred_at<=?
                  AND (g.message_key=? OR (? AND e.event_type='WHATSAPP_GROUP_INBOUND'))
                ORDER BY e.occurred_at DESC,e.id DESC FOR UPDATE OF t
                """,(r,n)->new Target(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getString(3)),
                group.id(),account.departmentId(),at.atOffset(ZoneOffset.UTC),Hashing.sha256(quoted),quoted.isBlank());
            if(targets.isEmpty()||targets.stream().map(Target::ticket).distinct().limit(2).count()!=1)return;
            var target=targets.getFirst();
            UUID agent=assignments.eligibleEmailActor(users.getFirst(),account.departmentId());
            if(agent==null)return;
            ticket=target.ticket();
            customer=target.customer();
            event=UUID.randomUUID();
            db.update("""
                INSERT INTO communication_events(id,created_at,updated_at,version,ticket_id,channel,event_type,
                from_address,to_address,message_body,occurred_at,agent_user_id,parent_event_id)
                VALUES (?,now(),now(),0,?,'WHATSAPP','WHATSAPP_GROUP_REPLY',?,?,?,?,?,?)
                """,event,ticket,phone,groupId,body,at.atOffset(ZoneOffset.UTC),agent,target.event());
            assignments.claimFirst(ticket,agent,Instant.now());
        }
        db.update("INSERT INTO wa_group_events(group_key,message_key,ticket_id,event_id,customer_phone) VALUES (?,?,?,?,?)",
            group.id(),key,ticket,event,customer);
    }
}
