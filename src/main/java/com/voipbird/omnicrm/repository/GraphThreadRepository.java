package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.email.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Repository @RequiredArgsConstructor
public class GraphThreadRepository {
    private final JdbcTemplate jdbc;
    private final TicketAssignmentRepository assignments;
    public record Anchor(String external,String internetId){}
    public record Thread(UUID id,UUID ticketId,String conversation,String customer,String cursor){}
    public record View(UUID id,UUID threadId,String conversationId,String fromAddress,String sender,String toAddresses,String ccAddresses,
                       String subject,String body,String bodyKind,String direction,String actorName,Instant occurredAt){}
    private static String source(Config c){return "INTEGRATION:"+c.id();}
    public Optional<Anchor> undiscovered(Config c){
        return jdbc.query("""
          SELECT j.external_event_id,j.original_message_id FROM email_identity_jobs j JOIN tickets t ON t.id=j.ticket_id
          WHERE j.source_key=? AND j.department_id=? AND t.department_id=j.department_id AND t.deleted_at IS NULL
            AND j.status='SUCCEEDED' AND j.external_event_id LIKE 'graph:%' AND j.graph_conversation_id IS NULL
            AND j.original_message_id IS NOT NULL AND j.graph_discovery_after<=now()
          ORDER BY j.graph_discovery_after,j.occurred_at LIMIT 1
          """,(rs,n)->new Anchor(rs.getString(1),rs.getString(2)),source(c),c.departmentId()).stream().findFirst();
    }
    public void discovered(Config c,Anchor a,String key,String conversation){
        jdbc.update("UPDATE email_identity_jobs SET graph_mailbox_key=?,graph_conversation_id=? WHERE source_key=? AND external_event_id=? AND graph_conversation_id IS NULL",key,conversation,source(c),a.external());
    }
    public void postpone(Config c,Anchor a){jdbc.update("UPDATE email_identity_jobs SET graph_discovery_after=now()+interval '1 day' WHERE source_key=? AND external_event_id=? AND graph_conversation_id IS NULL",source(c),a.external());}
    public void bind(Config c,String key){
        // An imported customer message is the anchor. Never fetch unrelated mail or use subject matching.
        jdbc.update("""
          INSERT INTO graph_email_threads(id,ticket_id,integration_id,mailbox_key,conversation_id,customer_email)
          SELECT gen_random_uuid(),a.ticket_id,?, ?,a.graph_conversation_id,a.sender FROM (
           SELECT DISTINCT ON(j.graph_conversation_id) j.ticket_id,j.graph_conversation_id,j.sender
           FROM email_identity_jobs j JOIN tickets t ON t.id=j.ticket_id
           WHERE j.source_key=? AND j.graph_mailbox_key=? AND j.graph_conversation_id IS NOT NULL
             AND lower(j.sender)=lower(t.email) AND j.status='SUCCEEDED' AND j.department_id=? AND t.department_id=j.department_id AND t.deleted_at IS NULL

           ORDER BY j.graph_conversation_id,j.occurred_at,j.external_event_id) a
          ON CONFLICT DO NOTHING
          """,c.id(),key,source(c),key,c.departmentId());
    }
    private static final String THREAD="SELECT g.id,g.ticket_id,g.conversation_id,g.customer_email,g.cursor_url FROM graph_email_threads g JOIN tickets t ON t.id=g.ticket_id WHERE g.integration_id=? AND g.mailbox_key=? AND t.department_id=? AND lower(t.email)=lower(g.customer_email) AND t.deleted_at IS NULL";
    private static final org.springframework.jdbc.core.RowMapper<Thread> ROW=(rs,n)->new Thread(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getString(5));
    public Optional<Thread> due(Config c,String key){return jdbc.query(THREAD+" AND g.next_poll_at<=now() ORDER BY g.next_poll_at,g.id LIMIT 1",ROW,c.id(),key,c.departmentId()).stream().findFirst();}
    public boolean seen(UUID thread,String key){return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM graph_email_thread_messages WHERE thread_id=? AND message_key=?)",Boolean.class,thread,key));}
    public void finish(Thread t,String next){jdbc.update("UPDATE graph_email_threads SET cursor_url=?,next_poll_at=now()+case when cast(? as text) is null then case when EXISTS(SELECT 1 FROM tickets WHERE id=graph_email_threads.ticket_id AND status IN ('OPEN','IN_PROGRESS')) then interval '120 seconds' else interval '1 hour' end else interval '1 second' end,updated_at=now() WHERE id=? AND cursor_url IS NOT DISTINCT FROM ?",next,next,t.id(),t.cursor());}
    public void postpone(Thread t){jdbc.update("UPDATE graph_email_threads SET next_poll_at=now()+interval '2 minutes' WHERE id=? AND cursor_url IS NOT DISTINCT FROM ?",t.id(),t.cursor());}
    public void reset(Thread t){jdbc.update("UPDATE graph_email_threads SET cursor_url=NULL,next_poll_at=now()+interval '30 seconds' WHERE id=? AND cursor_url IS NOT DISTINCT FROM ?",t.id(),t.cursor());}
    /** Capture a genuine internal reply to the customer on an already known active thread. */
    @Transactional public boolean captureReply(Config c,String key,GraphThreadMessage m,boolean trustInternal){
        if(m.conversationId()==null||!trusted(c,m,trustInternal))return false;
        var candidates=jdbc.query(THREAD+" AND g.conversation_id=? AND t.status IN ('OPEN','IN_PROGRESS') ORDER BY t.created_at DESC,t.id DESC LIMIT 2",ROW,c.id(),key,c.departmentId(),m.conversationId());
        // Ambiguous historical routing: keep existing ingestion behavior, do not guess ownership.
        if(candidates.size()!=1)return false;
        var t=candidates.getFirst();
        if(!GraphThreadPolicy.replyToCustomer(m.sender(),t.customer(),m.recipients()))return false;
        if(!lockTicket(c,t,true))return false;
        UUID actor=assignments.eligibleForEmail(m.sender(),c.departmentId());
        save(c,t,m,actor,true);
        return true;
    }
    /** Called for actual messages retrieved from the anchored Graph conversation. */
    @Transactional public void record(Config c,Thread t,GraphThreadMessage m,boolean trustInternal){
        if(!t.conversation().equals(m.conversationId())||!lockTicket(c,t,false))return;
        // A finished ticket may receive its old mailbox history, but not messages sent after closure.
        boolean inHistory=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM tickets t WHERE t.id=? AND (t.status IN ('OPEN','IN_PROGRESS') OR ?<=coalesce(
              (SELECT max(a.occurred_at) FROM audit_events a WHERE a.entity_id=t.id AND a.entity_type='TICKET' AND a.action IN ('CLOSE_TICKET','CLOSE_LEAD_TICKET')),t.updated_at)))
            """,Boolean.class,t.ticketId(),OffsetDateTime.ofInstant(m.at(),ZoneOffset.UTC)));
        if(!inHistory)return;
        if(!t.customer().equalsIgnoreCase(m.from()) &&
            !GraphThreadPolicy.replyToCustomer(m.from(),t.customer(),m.recipients()))return;
        UUID actor=null;
        // Recognize an in-app sent reply even if Graph exposes only the support mailbox sender.
        if(m.internetId()!=null)actor=jdbc.query("SELECT requested_by FROM outbound_messages WHERE integration_id=? AND ticket_id=? AND channel='EMAIL' AND status='SENT' AND provider_message_id=?",(rs,n)->rs.getObject(1,UUID.class),c.id(),t.ticketId(),m.internetId()).stream().findFirst().orElse(null);
        boolean internal=trusted(c,m,trustInternal)&&GraphThreadPolicy.replyToCustomer(m.sender(),t.customer(),m.recipients());
        boolean unambiguous=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT count(DISTINCT g.ticket_id)=1 FROM graph_email_threads g JOIN tickets t ON t.id=g.ticket_id
            WHERE g.integration_id=? AND g.mailbox_key=(SELECT mailbox_key FROM graph_email_threads WHERE id=?)
            AND g.conversation_id=? AND t.department_id=? AND t.deleted_at IS NULL AND t.status IN ('OPEN','IN_PROGRESS')
            """,Boolean.class,c.id(),t.id(),t.conversation(),c.departmentId()));
        if(actor==null&&internal&&unambiguous)actor=assignments.eligibleForEmail(m.sender(),c.departmentId());
        save(c,t,m,actor,internal&&unambiguous);
    }
    private boolean lockTicket(Config c,Thread t,boolean active){
        return !jdbc.query("SELECT id FROM tickets WHERE id=? AND department_id=? AND deleted_at IS NULL"+(active?" AND status IN ('OPEN','IN_PROGRESS')":"")+" FOR UPDATE",(rs,n)->rs.getObject(1,UUID.class),t.ticketId(),c.departmentId()).isEmpty();
    }
    private static boolean trusted(Config c,GraphThreadMessage m,boolean enabled){
        return MailAccountPolicy.MICROSOFT.equals(MailAccountPolicy.provider(c.settings()))&&GraphThreadPolicy.trustedInternal(c.setting("mailbox"),m.sender(),m.from(),m.authenticatedInternal(),enabled);
    }
    private void save(Config c,Thread t,GraphThreadMessage m,UUID actor,boolean live){
        String direction=m.from()!=null&&m.from().equalsIgnoreCase(t.customer())?"INBOUND":GraphThreadPolicy.replyToCustomer(m.from(),t.customer(),m.recipients())?"OUTBOUND":"OTHER";
        // Correlate CRM-originated sends with their original event. Do not add another task.
        UUID knownEvent=m.internetId()==null?null:jdbc.query("SELECT event_id FROM outbound_messages WHERE integration_id=? AND ticket_id=? AND status='SENT' AND provider_message_id=?",(rs,n)->rs.getObject(1,UUID.class),c.id(),t.ticketId(),m.internetId()).stream().findFirst().orElse(null);
        jdbc.update("""
          INSERT INTO graph_email_thread_messages(id,thread_id,message_key,internet_message_id,sender,from_address,to_addresses,cc_addresses,subject,body,body_kind,occurred_at,direction,actor_user_id,event_id)
          VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
          """,UUID.randomUUID(),t.id(),m.key(),m.internetId(),m.sender(),m.from(),String.join(", ",m.to()),String.join(", ",m.cc()),m.subject(),m.body(),m.bodyKind(),OffsetDateTime.ofInstant(m.at(),ZoneOffset.UTC),direction,actor,knownEvent);
        if(!"OUTBOUND".equals(direction))return;
        UUID eligible=assignments.eligibleEmailActor(actor,c.departmentId());
        if(live&&eligible!=null&&knownEvent==null)assignments.assignEmailReply(t.ticketId(),eligible,m.at());
        // Backfill must not manufacture historical activity or alter past KPI totals. Only
        // actual authenticated replies sent after the ticket opened become completed tasks.
        if(!live||knownEvent!=null)return;
        var at=OffsetDateTime.ofInstant(m.at(),ZoneOffset.UTC);
        boolean activeAtReply=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM tickets WHERE id=? AND deleted_at IS NULL AND status IN ('OPEN','IN_PROGRESS') AND created_at<=?)",Boolean.class,t.ticketId(),at));
        if(!activeAtReply)return;
        UUID row=jdbc.query("SELECT id FROM graph_email_thread_messages WHERE thread_id=? AND (message_key=? OR internet_message_id=?) AND event_id IS NULL ORDER BY id LIMIT 1 FOR UPDATE",(rs,n)->rs.getObject(1,UUID.class),t.id(),m.key(),m.internetId()).stream().findFirst().orElse(null);
        if(row==null)return;
        UUID event=UUID.randomUUID(),task=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO communication_events(id,created_at,updated_at,version,ticket_id,channel,event_type,from_address,to_address,message_body,occurred_at,agent_user_id)
            VALUES (?,now(),now(),0,?,'EMAIL','EMAIL_OUTBOUND_OBSERVED',?,?,?,?,?)
            """,event,t.ticketId(),m.from(),t.customer(),m.body(),at,eligible);
        dbThread(event,t,m);
        jdbc.update("INSERT INTO ticket_tasks(id,created_at,updated_at,version,ticket_id,communication_event_id,title,status,assigned_user_id) VALUES (?,now(),now(),0,?,?,?,'COMPLETED',?)",task,t.ticketId(),event,m.subject(),eligible);
        jdbc.update("UPDATE graph_email_thread_messages SET event_id=?,actor_user_id=coalesce(actor_user_id,?) WHERE id=?",event,eligible,row);
        jdbc.update("UPDATE tickets SET updated_at=now(),version=version+1 WHERE id=?",t.ticketId());
    }
    private void dbThread(UUID event,Thread t,GraphThreadMessage m){
        jdbc.update("""
            UPDATE communication_events e SET mail_subject=?,thread_key=p.thread_key,parent_event_id=p.id
            FROM (SELECT r.event_id AS id,a.thread_key FROM communication_receipts r
              JOIN email_identity_jobs j USING(source_key,external_event_id)
              JOIN communication_events a ON a.id=r.event_id JOIN graph_email_threads g ON g.id=?
              WHERE r.ticket_id=g.ticket_id AND j.graph_mailbox_key=g.mailbox_key
                AND j.source_key='INTEGRATION:'||g.integration_id::text AND j.graph_conversation_id=g.conversation_id
                AND lower(j.sender)=lower(g.customer_email) AND a.occurred_at<=?
              ORDER BY (j.original_message_id=?) DESC NULLS LAST,a.occurred_at DESC LIMIT 1) p
            WHERE e.id=?
            """,m.subject(),t.id(),m.at().atOffset(ZoneOffset.UTC),m.parentId(),event);
    }
    @Transactional(readOnly=true) public PageResponse<View> history(UUID ticket,UUID department,int page,int size){
        String from=" FROM graph_email_thread_messages m JOIN graph_email_threads g ON g.id=m.thread_id JOIN integration_configs c ON c.id=g.integration_id LEFT JOIN app_users u ON u.id=m.actor_user_id JOIN tickets t ON t.id=g.ticket_id WHERE g.ticket_id=? AND c.department_id=? AND t.deleted_at IS NULL AND t.department_id=c.department_id AND lower(g.customer_email)=lower(t.email) AND m.direction<>'OTHER' AND NOT EXISTS(SELECT 1 FROM communication_events e WHERE e.id=m.event_id AND e.deleted_at IS NOT NULL) AND NOT EXISTS(SELECT 1 FROM email_identity_jobs j JOIN communication_receipts r USING(source_key,external_event_id) JOIN communication_events e ON e.id=r.event_id WHERE j.ticket_id=g.ticket_id AND j.original_message_id=m.internet_message_id AND e.deleted_at IS NOT NULL)";
        var args=new java.util.ArrayList<Object>();args.add(ticket);args.add(department);from+=com.voipbird.omnicrm.util.OperationalDates.positional("m.occurred_at",args);
        long count=Objects.requireNonNull(jdbc.queryForObject("SELECT count(*)"+from,Long.class,args.toArray()));args.add(size);args.add((long)page*size);
        var rows=jdbc.query("SELECT m.*,g.conversation_id,u.display_name actor_name"+from+" ORDER BY m.occurred_at DESC,m.id DESC LIMIT ? OFFSET ?",(rs,n)->new View(rs.getObject("id",UUID.class),rs.getObject("thread_id",UUID.class),rs.getString("conversation_id"),rs.getString("from_address"),rs.getString("sender"),rs.getString("to_addresses"),rs.getString("cc_addresses"),rs.getString("subject"),rs.getString("body"),rs.getString("body_kind"),rs.getString("direction"),rs.getString("actor_name"),rs.getObject("occurred_at",OffsetDateTime.class).toInstant()),args.toArray());
        return new PageResponse<>(rows,page,size,count,(int)Math.min(Integer.MAX_VALUE,(count+size-1)/size));
    }
}
