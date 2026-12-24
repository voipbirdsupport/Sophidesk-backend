package com.voipbird.omnicrm.integration.meta;

import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.model.IncomingCommunication;
import com.voipbird.omnicrm.repository.*;
import com.voipbird.omnicrm.service.CommunicationIngestService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.util.*;
import static com.voipbird.omnicrm.enums.Channel.WHATSAPP;
import static com.voipbird.omnicrm.enums.IntegrationProvider.WHATSAPP_CLOUD;

@Service @RequiredArgsConstructor
public class AssistantQueue {
    private final JdbcTemplate db;
    private final AssistantSettings settings;
    private final WhatsAppBotRepository bot;
    private final CustomerProfileRepository customers;
    private final CommunicationIngestService ingest;
    private final ProviderConfigService configs;
    private final MetaOutboundClient meta;
    private final TransactionTemplate tx;

    static boolean human(String text){
        return text.strip().matches("(?isu)^(agents?|engineers?|human|support|ticket|helpdesk|موظف|تذكرة)[.!? ]*$|.*\\b(open|create|raise|log|submit)\\b.{0,25}\\bticket\\b.*|.*\\b(talk|speak|connect|transfer)\\b.{0,32}\\b(human|person|agents?|engineers?|technicians?|support|representative)\\b.*");
    }
    private boolean active(UUID dept,String phone){
        return bot.openTicket(dept,customers.find(dept,"PHONE",phone))||Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM tickets WHERE department_id=? AND phone=? AND deleted_at IS NULL
             AND status IN ('OPEN','IN_PROGRESS'))
            """,Boolean.class,dept,phone));
    }

    // Called inside the signed webhook transaction. No external requests on this path.
    boolean accept(ProviderConfigService.Config c,IncomingCommunication e,boolean text){
        if(e.phone()==null)return false;
        if(Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM ai_turns WHERE integration_id=? AND message_key=?)",
            Boolean.class,c.id(),e.externalEventId())))return true;
        var prompt=settings.load(c.id());
        if(prompt==null||!prompt.enabled()||!prompt.account().equals(e.toAddress()))return false;
        bot.lockDepartment(e.departmentId());
        if(bot.seen(c.id(),e.externalEventId())||bot.alreadyIngested(c.id(),e.externalEventId()))return true;
        var session=bot.session(c.id(),e.fromAddress());
        if(session!=null&&"COLLECTING".equals(session.state())){
            if(!text||!human(e.messageBody())||!session.account().equals(e.toAddress())||
                    !session.department().equals(e.departmentId()))return false;
            bot.cancel(session.id());
            bot.progress(c.id(),e.fromAddress(),"HANDED_OFF",session.index(),session.name(),e.occurredAt());
            var result=ingest.ingestLocal(e);
            bot.linkTranscript(session.id(),result.ticketId());
            SupportRouting.route(db,result.ticketId(),result.eventId(),c.id(),e.toAddress(),e.fromAddress(),null,e.messageBody(),true);
            return true;
        }
        if(!text||active(e.departmentId(),e.phone())){
            // Existing conversations stay with agents even after a prompt is enabled.
            var result=ingest.ingestLocal(e);
            if(text&&result.taskCreated()&&human(e.messageBody()))
                SupportRouting.route(db,result.ticketId(),result.eventId(),c.id(),e.toAddress(),e.fromAddress(),null,e.messageBody(),true);
            return true;
        }
        db.update("""
            INSERT INTO ai_turns(integration_id,department_id,sender,account,message_key,body,occurred_at,revision)
            VALUES (?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
            """,c.id(),e.departmentId(),e.fromAddress(),e.toAddress(),e.externalEventId(),e.messageBody(),
            e.occurredAt().atOffset(ZoneOffset.UTC),prompt.revision());
        return true;
    }

    record Turn(long seq,UUID integration,UUID department,String sender,String account,String key,String body,
                Instant time,UUID revision,boolean recovery){}
    private Turn claim(){
        return db.query("""
            WITH candidate AS (
             SELECT a.seq,a.state FROM ai_turns a WHERE (a.state='READY' OR
              (a.state='WORKING' AND a.updated_at<now()-interval '2 minutes'))
              AND NOT EXISTS(SELECT 1 FROM ai_turns b WHERE b.integration_id=a.integration_id AND b.sender=a.sender
                AND b.seq<a.seq AND b.state IN ('WORKING','READY'))
             ORDER BY a.seq LIMIT 1 FOR UPDATE SKIP LOCKED
            )
            UPDATE ai_turns a SET state='WORKING',updated_at=now() FROM candidate c WHERE a.seq=c.seq
            RETURNING a.*,c.state AS previous
            """,(r,n)->new Turn(r.getLong("seq"),r.getObject("integration_id",UUID.class),r.getObject("department_id",UUID.class),
                r.getString("sender"),r.getString("account"),r.getString("message_key"),r.getString("body"),
                r.getObject("occurred_at",OffsetDateTime.class).toInstant(),r.getObject("revision",UUID.class),
                "WORKING".equals(r.getString("previous")))).stream().findFirst().orElse(null);
    }
    private List<Map<String,String>> history(Turn t){
        var messages=new ArrayList<Map<String,String>>();
        db.query("""
            SELECT body,reply FROM (SELECT seq,body,reply FROM ai_turns WHERE integration_id=? AND sender=? AND revision=?
             AND state='SENT' AND updated_at>now()-interval '30 minutes' AND seq>coalesce(
              (SELECT max(seq) FROM ai_turns WHERE integration_id=? AND sender=? AND ticket_id IS NOT NULL),0)
             ORDER BY seq DESC LIMIT 4) h ORDER BY seq
            """,r->{
                messages.add(Map.of("role","user","content",r.getString(1)));
                messages.add(Map.of("role","assistant","content",r.getString(2)));
            },t.integration(),t.sender(),t.revision(),t.integration(),t.sender());
        return messages;
    }
    private boolean withinBudget(Turn t){
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT count(*) FILTER(WHERE sender=?)<=10 AND count(*)<=100
            FROM ai_turns WHERE integration_id=? AND updated_at>now()-interval '1 minute'
            """,Boolean.class,t.sender(),t.integration()));
    }
    private boolean valid(Turn t,AssistantSettings.Config c){
        return c!=null&&c.enabled()&&c.revision().equals(t.revision())&&t.account().equals(c.account())
            &&!active(t.department(),"+"+t.sender())&&t.time().isAfter(Instant.now().minusSeconds(86400))
            &&!t.time().isAfter(Instant.now().plusSeconds(300));
    }
    @Scheduled(fixedDelayString="${app.assistant.poll-ms:1500}")
    public void poll(){
        var t=claim();
        if(t==null)return;
        String skill="";
        boolean requested=human(t.body());
        try{
            var c=settings.load(t.integration());
            if(!t.recovery()&&t.body().length()<=3000&&!human(t.body())&&withinBudget(t)&&valid(t,c)){
                var channel=configs.require(t.integration(),WHATSAPP_CLOUD);
                if(channel.departmentId().equals(t.department())&&channel.setting("phoneNumberId").equals(t.account())){
                    String reply=settings.answer(c,history(t),t.body());
                    if(reply.toUpperCase(Locale.ROOT).startsWith("HANDOFF")){
                        requested=true;
                        skill=reply.substring(7,Math.min(reply.length(),90));
                    }
                    if(!reply.toUpperCase(Locale.ROOT).startsWith("HANDOFF")&&valid(t,settings.load(t.integration()))){
                        var current=configs.require(t.integration(),WHATSAPP_CLOUD);
                        if(current.departmentId().equals(t.department())&&current.setting("phoneNumberId").equals(t.account())){
                            meta.sendText(current,t.sender(),reply);
                            db.update("UPDATE ai_turns SET state='SENT',reply=?,updated_at=now() WHERE seq=?",reply,t.seq());
                            return;
                        }
                    }
                }
            }
        }catch(RuntimeException failure){
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("Assistant turn {} requires human review",t.seq());
        }
        // Ambiguous provider outcomes go to a person and are never automatically replayed.
        String hint=skill;
        boolean notify=requested&&!t.recovery();
        tx.executeWithoutResult(s->handoff(t,hint,notify));
    }
    void handoff(Turn t){handoff(t,"",human(t.body()));}
    private void handoff(Turn t,String skill,boolean notify){
        bot.lockDepartment(t.department());
        var summary=new StringBuilder();
        for(var m:history(t))summary.append(m.get("role")).append(": ").append(m.get("content")).append("\n");
        String body=t.body();
        if(!summary.isEmpty()&&body.length()<15000)
            body=summary.substring(Math.max(0,summary.length()-(15960-body.length())))+"\nCustomer: "+body;
        var result=ingest.ingestLocal(new IncomingCommunication("INTEGRATION:"+t.integration(),t.key(),t.department(),
            WHATSAPP,"WhatsApp · Human assistance requested","+"+t.sender(),null,t.sender(),"WHATSAPP_INBOUND",
            t.sender(),t.account(),body,null,null,null,t.time()));
        if(result.taskCreated())SupportRouting.route(db,result.ticketId(),result.eventId(),t.integration(),t.account(),
            t.sender(),null,body+" "+skill,notify);
        db.update("UPDATE ai_turns SET state='HANDOFF',ticket_id=?,updated_at=now() WHERE seq=?",result.ticketId(),t.seq());
    }
}
