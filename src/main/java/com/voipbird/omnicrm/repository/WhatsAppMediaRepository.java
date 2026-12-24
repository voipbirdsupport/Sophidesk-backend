package com.voipbird.omnicrm.repository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.*;
@Repository @RequiredArgsConstructor
public class WhatsAppMediaRepository {
    private final JdbcTemplate jdbc;
    public record Info(UUID id,UUID eventId,UUID outboundId,String filename,String mime,String kind,String status,String caption){}
    public record Data(UUID id,UUID integration,UUID ticket,String account,String providerMedia,String filename,String mime,String kind,String caption,byte[] content,String hash,String status){}
    private Data data(java.sql.ResultSet r,int n)throws java.sql.SQLException{return new Data(r.getObject("id",UUID.class),r.getObject("integration_id",UUID.class),r.getObject("ticket_id",UUID.class),r.getString("account_id"),r.getString("provider_media_id"),r.getString("filename"),r.getString("mime"),r.getString("kind"),r.getString("caption"),r.getBytes("content"),r.getString("content_hash"),r.getString("status"));}
    private static final String VISIBLE=" AND NOT EXISTS(SELECT 1 FROM communication_events e WHERE e.deleted_at IS NOT NULL AND (e.id=whatsapp_media.event_id OR e.id=(SELECT o.event_id FROM outbound_messages o WHERE o.id=whatsapp_media.outbound_id)))";
    public List<Info> list(UUID ticket){return jdbc.query("SELECT id,event_id,outbound_id,filename,mime,kind,status,caption FROM whatsapp_media WHERE ticket_id=?"+VISIBLE+" ORDER BY created_at DESC LIMIT 250",(r,n)->new Info(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getObject(3,UUID.class),r.getString(4),r.getString(5),r.getString(6),r.getString(7),r.getString(8)),ticket);}
    public Data get(UUID id,UUID ticket){return jdbc.query("SELECT * FROM whatsapp_media WHERE id=? AND ticket_id=?"+VISIBLE,this::data,id,ticket).stream().findFirst().orElse(null);}
    public Data outbound(UUID outbound){return jdbc.query("SELECT * FROM whatsapp_media WHERE outbound_id=?",this::data,outbound).stream().findFirst().orElse(null);}
    public void register(UUID integration,String sourceKey,String messageKey,String account,String mediaId,String kind,String filename,String mime,String caption){
        jdbc.update("""
            INSERT INTO whatsapp_media(id,integration_id,ticket_id,event_id,provider_media_id,account_id,kind,filename,mime,caption,status)
            SELECT ?,?,ticket_id,event_id,?,?,?,?,?,?,'READY' FROM communication_receipts
            WHERE source_key=? AND external_event_id=? AND ticket_id IS NOT NULL AND event_id IS NOT NULL
            ON CONFLICT(event_id,provider_media_id) DO NOTHING
            """,UUID.randomUUID(),integration,mediaId,account,kind,filename,mime,caption,sourceKey,messageKey);
    }
    public void addOutbound(UUID id,UUID integration,UUID ticket,String account,String filename,String mime,String kind,String caption,byte[] bytes,String hash){
        jdbc.update("INSERT INTO whatsapp_media(id,integration_id,ticket_id,outbound_id,account_id,filename,mime,kind,caption,content,content_hash,status) VALUES (?,?,?,?,?,?,?,?,?,?,?,'AVAILABLE')",UUID.randomUUID(),integration,ticket,id,account,filename,mime,kind,caption,bytes,hash);}
    public Data claim(){
        jdbc.update("UPDATE whatsapp_media SET status=CASE WHEN attempts>=3 THEN 'FAILED' ELSE 'READY' END,updated_at=now() WHERE status='FETCHING' AND updated_at<now()-interval '2 minutes'");
        return jdbc.query("""
            UPDATE whatsapp_media SET status='FETCHING',attempts=attempts+1,updated_at=now() WHERE id=(
            SELECT id FROM whatsapp_media WHERE status='READY' AND (attempts=0 OR updated_at<now()-interval '20 seconds')
            ORDER BY created_at LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING *
            """,this::data).stream().findFirst().orElse(null);
    }
    public void downloaded(UUID id,byte[] bytes,String mime,String hash){jdbc.update("UPDATE whatsapp_media SET content=?,mime=?,content_hash=?,status='AVAILABLE',updated_at=now() WHERE id=? AND status='FETCHING'",bytes,mime,hash,id);}
    public void failed(UUID id){jdbc.update("UPDATE whatsapp_media SET status=CASE WHEN attempts>=3 THEN 'FAILED' ELSE 'READY' END,updated_at=now() WHERE id=? AND status='FETCHING'",id);}
}
