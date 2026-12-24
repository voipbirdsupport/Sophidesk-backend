package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.dto.InboxDtos.OutboundView;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.enums.*;
import com.voipbird.omnicrm.model.OutboundMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
@Repository @RequiredArgsConstructor
public class OutboundMessageRepository {
    private final JdbcTemplate jdbc;
    private final TicketAssignmentRepository assignments;
    private static final RowMapper<OutboundMessage> ROW=(rs,n)->new OutboundMessage(
        InboxRepository.uuid(rs,"id"),InboxRepository.uuid(rs,"ticket_id"),InboxRepository.uuid(rs,"inbound_event_id"),
        InboxRepository.uuid(rs,"integration_id"),InboxRepository.uuid(rs,"requested_by"),Channel.valueOf(rs.getString("channel")),
        IntegrationProvider.valueOf(rs.getString("provider")),rs.getString("sender"),rs.getString("recipient"),rs.getString("subject"),rs.getString("reply_to_message_id"),rs.getString("body"),
        OutboundStatus.valueOf(rs.getString("status")),rs.getString("provider_message_id"),rs.getString("failure_code"),InboxRepository.uuid(rs,"event_id"),InboxRepository.uuid(rs,"lease_token"),InboxRepository.instant(rs,"created_at"),InboxRepository.instant(rs,"updated_at"));
    private static final String WITH_DELIVERY="""
        SELECT o.*,(SELECT m.status FROM meta_delivery_events m WHERE m.integration_id=o.integration_id AND m.provider_message_id=o.provider_message_id ORDER BY m.occurred_at DESC,CASE m.status WHEN 'read' THEN 4 WHEN 'delivered' THEN 3 WHEN 'failed' THEN 2 ELSE 1 END DESC LIMIT 1) delivery_status FROM outbound_messages o
        """;
    private static final RowMapper<OutboundView> VIEW=(rs,n)->{
        var m=ROW.mapRow(rs,n);return new OutboundView(m.id(),m.ticketId(),m.inboundEventId(),m.integrationId(),m.channel(),m.provider(),m.sender(),m.recipient(),m.subject(),m.body(),m.status(),rs.getString("delivery_status"),m.failureCode(),m.eventId(),m.createdAt(),m.updatedAt());
    };
    public Optional<OutboundMessage> find(UUID id){return jdbc.query("SELECT * FROM outbound_messages WHERE id=?",ROW,id).stream().findFirst();}
    public OutboundView view(UUID id){return jdbc.query(WITH_DELIVERY+" WHERE o.id=? AND NOT EXISTS(SELECT 1 FROM communication_events e WHERE e.id=o.event_id AND e.deleted_at IS NOT NULL) AND (o.channel<>'EMAIL' OR EXISTS(SELECT 1 FROM tickets t WHERE t.id=o.ticket_id AND lower(t.email)=lower(o.recipient)))",VIEW,id).stream().findFirst().orElseThrow(()->com.voipbird.omnicrm.exception.ApiException.notFound("Message"));}
    public PageResponse<OutboundView> list(UUID ticketId,int page,int size){
        var args=new java.util.ArrayList<Object>();args.add(ticketId);String where=" WHERE o.ticket_id=? AND (o.channel<>'EMAIL' OR EXISTS(SELECT 1 FROM tickets t WHERE t.id=o.ticket_id AND lower(t.email)=lower(o.recipient))) AND NOT EXISTS(SELECT 1 FROM communication_events e WHERE e.id=o.event_id AND e.deleted_at IS NOT NULL)"+com.voipbird.omnicrm.util.OperationalDates.positional("o.created_at",args);
        long count=Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) FROM outbound_messages o"+where,Long.class,args.toArray()));args.add(size);args.add((long)page*size);
        var rows=jdbc.query(WITH_DELIVERY+where+" ORDER BY o.created_at DESC,o.id DESC LIMIT ? OFFSET ?",VIEW,args.toArray());
        return new PageResponse<>(rows,page,size,count,(int)Math.min(Integer.MAX_VALUE,(count+size-1)/size));
    }
    public void lockRequester(UUID id){jdbc.queryForObject("SELECT id FROM app_users WHERE id=? FOR UPDATE",UUID.class,id);}
    public long recentCount(UUID actor){return Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) FROM outbound_messages WHERE requested_by=? AND created_at>now()-interval '1 minute'",Long.class,actor));}
    public int enqueue(OutboundMessage m){return jdbc.update("""
        INSERT INTO outbound_messages(id,ticket_id,inbound_event_id,integration_id,requested_by,channel,provider,sender,recipient,subject,reply_to_message_id,body)
        VALUES (?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(id) DO NOTHING
        """,m.id(),m.ticketId(),m.inboundEventId(),m.integrationId(),m.requestedBy(),m.channel().name(),m.provider().name(),m.sender(),m.recipient(),m.subject(),m.replyToMessageId(),m.body());}
    @Transactional public Optional<OutboundMessage> claim(){
        // A crash may have occurred after external acceptance. Do not re-send expired claims.
        jdbc.update("UPDATE outbound_messages SET status='UNKNOWN',failure_code='SEND_INTERRUPTED',lease_token=NULL,lease_until=NULL,updated_at=now() WHERE status='SENDING' AND lease_until<now()");
        return jdbc.query("""
            UPDATE outbound_messages SET status='SENDING',lease_token=?,lease_until=now()+interval '10 minutes',updated_at=now()
            WHERE id=(SELECT id FROM outbound_messages WHERE status='QUEUED' ORDER BY created_at,id LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING *
            """,ROW,UUID.randomUUID()).stream().findFirst();
    }
    @Transactional public boolean fail(OutboundMessage m,OutboundStatus status,String code){
        if(status!=OutboundStatus.FAILED&&status!=OutboundStatus.UNKNOWN)throw new IllegalArgumentException("Invalid failure status");
        return jdbc.update("UPDATE outbound_messages SET status=?,failure_code=?,lease_token=NULL,lease_until=NULL,updated_at=now() WHERE id=? AND status='SENDING' AND lease_token=?",status.name(),code,m.id(),m.leaseToken())==1;
    }
    @Transactional public boolean sent(OutboundMessage m,String providerId){
        var owned=jdbc.query("SELECT * FROM outbound_messages WHERE id=? AND status='SENDING' AND lease_token=? FOR UPDATE",ROW,m.id(),m.leaseToken());
        if(owned.isEmpty())return false;
        // Always record the result on the original ticket, even if it closed during external dispatch.
        UUID event=UUID.randomUUID(),task=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO communication_events(id,created_at,updated_at,version,ticket_id,channel,event_type,from_address,to_address,message_body,occurred_at,agent_user_id)
            VALUES (?,now(),now(),0,?,?,?,?,?,?,now(),?)
            """,event,m.ticketId(),m.channel().name(),m.provider().name()+"_OUTBOUND",m.sender(),m.recipient(),m.body(),m.requestedBy());
        jdbc.update("""
            INSERT INTO ticket_tasks(id,created_at,updated_at,version,ticket_id,communication_event_id,title,status,assigned_user_id)
            VALUES (?,now(),now(),0,?,?,?,'COMPLETED',?)
            """,task,m.ticketId(),event,m.provider().name()+" reply accepted",m.requestedBy());
        jdbc.update("UPDATE tickets SET updated_at=now(),version=version+1 WHERE id=?",m.ticketId());
        if(m.channel()==Channel.EMAIL)jdbc.update("""
            UPDATE communication_events e SET parent_event_id=p.id,thread_key=p.thread_key,mail_subject=?
            FROM communication_events p WHERE e.id=? AND p.id=? AND e.ticket_id=p.ticket_id
            """,m.subject(),event,m.inboundEventId());
        if(m.channel()!=Channel.CALL){
            var department=jdbc.queryForObject("SELECT department_id FROM tickets WHERE id=?",UUID.class,m.ticketId());
            UUID actor=assignments.eligibleEmailActor(m.requestedBy(),department);
            if(actor!=null)assignments.claimFirst(m.ticketId(),actor,Instant.now());
        }
        return jdbc.update("UPDATE outbound_messages SET status='SENT',provider_message_id=?,event_id=?,lease_token=NULL,lease_until=NULL,updated_at=now() WHERE id=? AND lease_token=?",providerId,event,m.id(),m.leaseToken())==1;
    }
}
