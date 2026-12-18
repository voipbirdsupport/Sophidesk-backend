package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.dto.WhatsAppBotDtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;
import java.time.*;
import java.util.*;
@Repository @RequiredArgsConstructor
public class WhatsAppBotRepository {
    private final JdbcTemplate jdbc;
    private final JsonMapper json=JsonMapper.builder().build();
    public static Settings defaults(){return new Settings(false,"Welcome!","Hello {{customerName}}! Welcome back. How can we assist you today?","Welcome back! How can we assist you today?","Thank you. Our team will assist you shortly.",30,List.of(new Question("Customer name","May I know your full name?","NAME"),new Question("Enquiry","How can we assist you today?","TEXT")));}
    public String encode(Settings s){return json.writeValueAsString(s);}
    public Settings decode(String s){return json.readValue(s,Settings.class);}
    public View get(UUID integration){return jdbc.query("SELECT config_json,version FROM whatsapp_bot_configs WHERE integration_id=?",(rs,n)->new View(decode(rs.getString(1)),rs.getLong(2)),integration).stream().findFirst().orElse(new View(defaults(),-1));}
    public boolean save(UUID integration,Update update){
        if(update.version()==-1)return jdbc.update("INSERT INTO whatsapp_bot_configs(integration_id,config_json) VALUES (?,?) ON CONFLICT DO NOTHING",integration,encode(update.settings()))==1;
        return jdbc.update("UPDATE whatsapp_bot_configs SET config_json=?,version=version+1,updated_at=now() WHERE integration_id=? AND version=?",encode(update.settings()),integration,update.version())==1;
    }
    public record Session(UUID id,UUID department,String account,Settings settings,String state,int index,String name,Instant lastAt){}
    public Session session(UUID integration,String sender){return jdbc.query("SELECT * FROM whatsapp_bot_sessions WHERE integration_id=? AND sender=? FOR UPDATE",(r,n)->new Session(r.getObject("session_id",UUID.class),r.getObject("department_id",UUID.class),r.getString("account_id"),decode(r.getString("config_json")),r.getString("state"),r.getInt("question_index"),r.getString("customer_name"),r.getObject("last_at",OffsetDateTime.class).toInstant()),integration,sender).stream().findFirst().orElse(null);}
    public void lockDepartment(UUID dept){jdbc.queryForObject("SELECT active FROM departments WHERE id=? FOR NO KEY UPDATE",Boolean.class,dept);}
    public boolean seen(UUID integration,String key){return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM whatsapp_bot_messages WHERE integration_id=? AND message_key=?)",Boolean.class,integration,key));}
    public boolean alreadyIngested(UUID integration,String key){return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM communication_receipts WHERE source_key=? AND external_event_id=?)",Boolean.class,"INTEGRATION:"+integration,key));}
    public void start(UUID integration,String sender,Session s){jdbc.update("""
        INSERT INTO whatsapp_bot_sessions(integration_id,sender,session_id,department_id,account_id,config_json,state,question_index,customer_name,last_at)
        VALUES (?,?,?,?,?,?,?,?,?,?) ON CONFLICT(integration_id,sender) DO UPDATE SET
        session_id=excluded.session_id,department_id=excluded.department_id,account_id=excluded.account_id,config_json=excluded.config_json,
        state=excluded.state,question_index=excluded.question_index,customer_name=excluded.customer_name,last_at=excluded.last_at,updated_at=now()
        """,integration,sender,s.id(),s.department(),s.account(),encode(s.settings()),s.state(),s.index(),s.name(),at(s.lastAt()));}
    public void progress(UUID integration,String sender,String state,int index,String name,Instant time){jdbc.update("UPDATE whatsapp_bot_sessions SET state=?,question_index=?,customer_name=?,last_at=greatest(last_at,?),updated_at=now() WHERE integration_id=? AND sender=?",state,index,name,at(time),integration,sender);}
    public void message(UUID integration,String key,Session s,String sender,String body,Instant time,String label){jdbc.update("INSERT INTO whatsapp_bot_messages(integration_id,message_key,session_id,sender,body,occurred_at,question_label) VALUES (?,?,?,?,?,?,?)",integration,key,s.id(),sender,body,at(time),label);}
    public record Message(String key,String body,Instant time,String label){}
    public List<Message> messages(UUID session){return jdbc.query("SELECT message_key,body,occurred_at,question_label FROM whatsapp_bot_messages WHERE session_id=? ORDER BY received_at,message_key",(r,n)->new Message(r.getString(1),r.getString(2),r.getObject(3,OffsetDateTime.class).toInstant(),r.getString(4)),session);}
    public void linkTranscript(UUID session,UUID ticket){jdbc.update("UPDATE whatsapp_bot_messages SET ticket_id=? WHERE session_id=?",ticket,session);}
    public record Answer(String label,String answer,Instant occurredAt){}
    public List<Answer> transcript(UUID ticket){return jdbc.query("SELECT question_label,body,occurred_at FROM whatsapp_bot_messages WHERE ticket_id=? ORDER BY received_at,message_key LIMIT 250",(r,n)->new Answer(r.getString(1),r.getString(2),r.getObject(3,OffsetDateTime.class).toInstant()),ticket);}
    public void queue(UUID integration,Session s,String sender,String body,Instant inbound){if(body!=null&&!body.isBlank())jdbc.update("INSERT INTO whatsapp_bot_outbox(id,integration_id,session_id,sender,account_id,body,inbound_at) VALUES (?,?,?,?,?,?,?)",UUID.randomUUID(),integration,s.id(),sender,s.account(),body,at(inbound));}
    public boolean promptSent(UUID session){return Boolean.TRUE.equals(jdbc.query("SELECT status='SENT' FROM whatsapp_bot_outbox WHERE session_id=? ORDER BY created_at DESC,id DESC LIMIT 1",(r,n)->r.getBoolean(1),session).stream().findFirst().orElse(false));}
    public void cancel(UUID session){jdbc.update("UPDATE whatsapp_bot_outbox SET status='CANCELLED',updated_at=now() WHERE session_id=? AND status='READY'",session);}
    public boolean openTicket(UUID dept,UUID profile){return profile!=null&&Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM tickets WHERE department_id=? AND customer_profile_id=? AND deleted_at IS NULL AND status IN ('OPEN','IN_PROGRESS'))",Boolean.class,dept,profile));}
    public record Due(UUID integration,String sender,UUID department){}
    public List<Due> due(){return jdbc.query("SELECT s.integration_id,s.sender,s.department_id FROM whatsapp_bot_sessions s LEFT JOIN whatsapp_bot_configs c ON c.integration_id=s.integration_id WHERE s.state='COLLECTING' AND (s.last_at+make_interval(mins=>(s.config_json::jsonb->>'idleMinutes')::integer)<=now() OR coalesce((c.config_json::jsonb->>'enabled')::boolean,false)=false) ORDER BY s.updated_at LIMIT 100",(r,n)->new Due(r.getObject(1,UUID.class),r.getString(2),r.getObject(3,UUID.class)));}
    public record Outbox(UUID id,UUID integration,UUID session,String sender,String account,String body,Instant inbound){}
    public Outbox claim(){
        jdbc.update("UPDATE whatsapp_bot_outbox SET status='UNKNOWN',updated_at=now() WHERE status='SENDING' AND updated_at < now()-interval '2 minutes'");
        return jdbc.query("""
            UPDATE whatsapp_bot_outbox SET status='SENDING',updated_at=now() WHERE id=(SELECT o.id FROM whatsapp_bot_outbox o
            WHERE o.status='READY' AND NOT EXISTS(SELECT 1 FROM whatsapp_bot_outbox p WHERE p.session_id=o.session_id AND p.status='SENDING')
            ORDER BY o.created_at,o.id LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING *
            """,(r,n)->new Outbox(r.getObject("id",UUID.class),r.getObject("integration_id",UUID.class),r.getObject("session_id",UUID.class),r.getString("sender"),r.getString("account_id"),r.getString("body"),r.getObject("inbound_at",OffsetDateTime.class).toInstant())).stream().findFirst().orElse(null);
    }
    public void finish(UUID id,String status,String providerId){jdbc.update("UPDATE whatsapp_bot_outbox SET status=?,provider_message_id=?,updated_at=now() WHERE id=? AND status='SENDING'",status,providerId,id);}
    private static OffsetDateTime at(Instant t){return OffsetDateTime.ofInstant(t,ZoneOffset.UTC);}
}
