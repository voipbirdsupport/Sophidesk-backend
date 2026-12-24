package com.voipbird.omnicrm.integration.meta;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.model.OutboundMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.util.*;
@Component @RequiredArgsConstructor
public class MetaOutboundClient {
    private final ProviderHttpClient http;
    public String sendText(Config c,String recipient,String body){
        if(c.provider()!=com.voipbird.omnicrm.enums.IntegrationProvider.WHATSAPP_CLOUD||!recipient.matches("[1-9][0-9]{6,14}")||body==null||body.isBlank()||body.length()>4096)throw new IllegalArgumentException("Invalid bot reply");
        return send(c,new OutboundMessage(null,null,null,c.id(),null,null,c.provider(),null,recipient,null,null,body,null,null,null,null,null,null,null));
    }
    public String send(Config c,OutboundMessage m){
        if(m.provider()==com.voipbird.omnicrm.enums.IntegrationProvider.WHATSAPP_CLOUD&&m.recipient().startsWith("group:"))
            return sendGroup(c,m.recipient().substring(6),m.body());
        return send(c,m,false);
    }
    public String sendGroup(Config c,String group,String body){
        if(c.provider()!=com.voipbird.omnicrm.enums.IntegrationProvider.WHATSAPP_CLOUD ||
            !group.matches("[A-Za-z0-9_.@:-]{1,150}"))throw new IllegalArgumentException("Invalid group");
        return send(c,new OutboundMessage(null,null,null,c.id(),null,null,c.provider(),null,group,null,null,body,null,null,null,null,null,null,null),true);
    }
    private String send(Config c,OutboundMessage m,boolean group){
        String version=c.setting("apiVersion");
        if(!version.matches("v[0-9]{1,3}\\.[0-9]{1,2}"))throw new IllegalArgumentException("Invalid Meta API version");
        String account=MetaWebhookService.accountField(c.provider());String id=c.setting(account);
        if(!id.matches("[0-9]{1,30}"))throw new IllegalArgumentException("Invalid Meta account ID");
        String host="graph.facebook.com";Map<String,Object> body=new LinkedHashMap<>();
        switch(c.provider()){
            case WHATSAPP_CLOUD -> {body.put("messaging_product","whatsapp");body.put("recipient_type",group?"group":"individual");body.put("to",m.recipient());body.put("type","text");body.put("text",Map.of("preview_url",false,"body",m.body()));}
            case FACEBOOK_MESSENGER -> {body.put("messaging_type","RESPONSE");body.put("recipient",Map.of("id",m.recipient()));body.put("message",Map.of("text",m.body()));}
            case INSTAGRAM -> {
                String mode=c.setting("loginMode");
                if("INSTAGRAM_LOGIN".equals(mode))host="graph.instagram.com";
                else if(!"FACEBOOK_LOGIN".equals(mode))throw new IllegalArgumentException("Invalid Instagram login mode");
                body.put("recipient",Map.of("id",m.recipient()));body.put("message",Map.of("text",m.body()));
            }
            default -> throw new IllegalArgumentException("Unsupported provider");
        }
        // All provider destinations are fixed by code; tokens are headers, not URL parameters.
        var response=http.request("POST",URI.create("https://"+host+"/"+version+"/"+id+"/messages"),Map.of("Authorization","Bearer "+c.secret("accessToken")),body);
        String messageId=switch(c.provider()){case WHATSAPP_CLOUD->response.path("messages").path(0).path("id").asText("");default->response.path("message_id").asText("");};
        if(messageId.isBlank()||messageId.length()>512)throw new ProviderHttpClient.ProviderFailure("PROVIDER_ACCEPTANCE_UNCONFIRMED");
        return messageId;
    }
}
