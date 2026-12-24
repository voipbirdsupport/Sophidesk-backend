package com.voipbird.omnicrm.integration.meta;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.model.IncomingCommunication;
import com.voipbird.omnicrm.service.CommunicationIngestService;
import com.voipbird.omnicrm.util.Hashing;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class MetaWebhookService {
    private static final IntegrationProvider[] PROVIDERS={IntegrationProvider.WHATSAPP_CLOUD,IntegrationProvider.FACEBOOK_MESSENGER,IntegrationProvider.INSTAGRAM};
    private final ProviderConfigService configs;
    private final CommunicationIngestService ingest;
    private final JdbcTemplate jdbc;
    private final GroupRouter groups;
    private final AssistantQueue assistant;
    private final com.voipbird.omnicrm.service.impl.WhatsAppBotService bot;
    private final com.voipbird.omnicrm.repository.WhatsAppMediaRepository media;
    private final JsonMapper json=JsonMapper.builder().build();

    public String challenge(UUID anchorId,String mode,String token,String challenge){
        var c=configs.require(anchorId,PROVIDERS);
        if(!"subscribe".equals(mode)||!MetaSignature.same(c.secret("verifyToken"),token)||challenge==null||!challenge.matches("[0-9]{1,100}"))throw invalid();
        return challenge;
    }
    @Transactional
    public void receive(UUID anchorId,String signature,byte[] body){
        var anchor=configs.require(anchorId,PROVIDERS);
        if(!MetaSignature.valid(signature,body,anchor.secret("appSecret")))throw invalid();
        final JsonNode root;
        try{root=json.readTree(body);}catch(RuntimeException e){throw ApiException.bad("Invalid webhook JSON");}
        if(root==null||!root.isObject())throw ApiException.bad("Invalid webhook JSON");
        String object=text(root,"object");
        IntegrationProvider provider=switch(object){case "whatsapp_business_account"->IntegrationProvider.WHATSAPP_CLOUD;case "page"->IntegrationProvider.FACEBOOK_MESSENGER;case "instagram"->IntegrationProvider.INSTAGRAM;default->null;};
        if(provider==null)return; // other subscribed Meta events are not messages
        // One Meta app can own multiple accounts; route only configs for the same app and secret.
        Map<String,Config> byAccount=new HashMap<>();
        for(UUID id:configs.activeIds(provider)){
            var c=configs.require(id,provider);
            if(!Objects.equals(anchor.setting("appId"),c.settings().get("appId"))||!MetaSignature.same(anchor.secret("appSecret"),c.secrets().get("appSecret")))continue;
            String account=c.setting(accountField(provider));
            if(byAccount.putIfAbsent(account,c)!=null)throw new IllegalStateException("Duplicate active Meta account");
        }
        for(JsonNode entry:root.path("entry")){
            if(provider==IntegrationProvider.WHATSAPP_CLOUD){
                for(JsonNode change:entry.path("changes")){
                    if(!"messages".equals(text(change,"field")))continue;
                    var value=change.path("value");var c=byAccount.get(text(value.path("metadata"),"phone_number_id"));
                    if(c==null||!c.setting("businessAccountId").equals(text(entry,"id")))continue;
                    for(JsonNode message:value.path("messages"))whatsapp(c,message);
                    for(JsonNode status:value.path("statuses"))delivery(c,status);
                }
            }else{
                var c=byAccount.get(text(entry,"id"));if(c==null)continue;
                for(JsonNode event:entry.path("messaging"))social(c,event);
            }
        }
    }
    private void whatsapp(Config c,JsonNode m){
        String id=required(m,"id"),sender=required(m,"from"),kind=required(m,"type");
        String phone=sender.matches("[1-9][0-9]{6,14}")?"+"+sender:null;
        Instant occurred=Instant.ofEpochSecond(longValue(m,"timestamp"));
        String body="text".equals(kind)?text(m.path("text"),"body"):"[WhatsApp "+clip(kind,60)+"] "+text(m.path(kind),"caption")+mediaReference(m.path(kind));
        if("interactive".equals(kind))body="[WhatsApp interactive] "+text(m.path("interactive").path("button_reply"),"title")+text(m.path("interactive").path("list_reply"),"title");
        if(sender.length()>250||id.length()>4096)throw ApiException.bad("Invalid provider identifier");
        if(m.has("group_id")){
            groups.receive(c,text(m,"group_id"),id,text(m.path("context"),"id"),phone,clip(body,16000),occurred);
            return;
        }
        var incoming=new IncomingCommunication("INTEGRATION:"+c.id(),"meta:"+Hashing.sha256(id),c.departmentId(),c.provider().channel(),
            c.provider().name()+" incoming message",phone,null,sender,"WHATSAPP_INBOUND",sender,c.setting("phoneNumberId"),clip(body,16000),null,null,null,occurred);
        if(!assistant.accept(c,incoming,"text".equals(kind))&&!bot.inbound(c,incoming,"text".equals(kind)))ingest.ingest(incoming);
        if(Set.of("image","document").contains(kind)){
            var mdata=m.path(kind);String mediaId=text(mdata,"id"),mime=text(mdata,"mime_type");
            if(mediaId.matches("[0-9]{1,100}")&&WhatsAppMediaTypes.supported(mime)){
                String filename=text(mdata,"filename");
                if(filename.isBlank())filename="image".equals(kind)?"image-"+mediaId+(mime.equals("image/png")?".png":".jpg"):"document-"+mediaId;
                media.register(c.id(),incoming.sourceKey(),incoming.externalEventId(),incoming.toAddress(),mediaId,kind,WhatsAppMediaTypes.filename(filename),mime,clip(text(mdata,"caption"),1024));
            }
        }
    }
    private void social(Config c,JsonNode e){
        var message=e.path("message");
        if(!message.isObject()||message.path("is_echo").asBoolean(false)||message.path("is_deleted").asBoolean(false)||message.path("is_edit").asBoolean(false))return;
        String sender=required(e.path("sender"),"id"),recipient=required(e.path("recipient"),"id"),account=c.setting(accountField(c.provider()));
        if(!account.equals(recipient)||account.equals(sender))return;
        String id=required(message,"mid");
        String body=text(message,"text");
        if(message.path("attachments").isArray()){
            var b=new StringBuilder(body);for(JsonNode a:message.path("attachments"))b.append("\n[Attachment: ").append(clip(text(a,"type"),60)).append(']');body=b.toString();
        }
        if(body.isBlank())body="[Non-text social message]";
        event(c,id,sender,recipient,null,body,c.provider().name()+"_INBOUND",Instant.ofEpochMilli(longValue(e,"timestamp")));
    }
    private void event(Config c,String id,String sender,String recipient,String phone,String body,String type,Instant occurred){
        if(sender.length()>250||recipient.length()>250||id.length()>4096)throw ApiException.bad("Invalid provider identifier");
        ingest.ingest(new IncomingCommunication("INTEGRATION:"+c.id(),"meta:"+Hashing.sha256(id),c.departmentId(),c.provider().channel(),
            c.provider().name()+" incoming message",phone,null,sender,type,sender,recipient,clip(body,16000),null,null,null,occurred));
    }
    private void delivery(Config c,JsonNode s){
        String id=required(s,"id"),status=required(s,"status");
        if(!Set.of("sent","delivered","read","failed","deleted").contains(status)||id.length()>512)return;
        var at=Instant.ofEpochSecond(longValue(s,"timestamp"));
        jdbc.update("insert into meta_delivery_events(integration_id,provider_message_id,status,occurred_at) values (?,?,?,?) on conflict do nothing",c.id(),id,status,OffsetDateTime.ofInstant(at,ZoneOffset.UTC));
    }
    static String accountField(IntegrationProvider p){return switch(p){case WHATSAPP_CLOUD->"phoneNumberId";case FACEBOOK_MESSENGER->"pageId";case INSTAGRAM->"accountId";default->throw new IllegalArgumentException("Not Meta");};}
    private static String mediaReference(JsonNode n){String id=text(n,"id");return id.isBlank()?"":" [media ID: "+clip(id,250)+"]";}
    static String text(JsonNode n,String field){return n.path(field).asText("");}
    static String required(JsonNode n,String field){String v=text(n,field);if(v.isBlank())throw ApiException.bad("Missing provider event field");return v;}
    private static long longValue(JsonNode n,String field){try{long v=Long.parseLong(required(n,field));if(v<=0)throw new NumberFormatException();return v;}catch(NumberFormatException e){throw ApiException.bad("Invalid provider timestamp");}}
    static String clip(String text,int max){if(text==null)return "";return text.length()<=max?text:text.substring(0,max-16)+" [truncated]";}
    private static BadCredentialsException invalid(){return new BadCredentialsException("Invalid Meta webhook authentication");}
}
