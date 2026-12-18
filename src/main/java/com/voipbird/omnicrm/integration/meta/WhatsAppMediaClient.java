package com.voipbird.omnicrm.integration.meta;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.repository.WhatsAppMediaRepository.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.util.*;
@Component @RequiredArgsConstructor
public class WhatsAppMediaClient {
    private final ProviderHttpClient http;
    private String base(Config c){String v=c.setting("apiVersion");if(!v.matches("v[0-9]{1,3}\\.[0-9]{1,2}"))throw new IllegalArgumentException("Invalid Graph version");return "https://graph.facebook.com/"+v+"/";}
    private String account(Config c,Data d){String a=c.setting("phoneNumberId");if(!a.matches("[0-9]{1,30}")||!a.equals(d.account()))throw new IllegalArgumentException("Media account changed");return a;}
    public byte[] get(Config c,Data d){
        String account=account(c,d);if(d.providerMedia()==null||!d.providerMedia().matches("[0-9]{1,100}"))throw new IllegalArgumentException("Invalid media ID");
        var meta=http.request("GET",URI.create(base(c)+d.providerMedia()+"?phone_number_id="+account),Map.of("Authorization","Bearer "+c.secret("accessToken")),null);
        if(meta.path("file_size").asLong(0)>WhatsAppMediaTypes.LIMIT)throw new IllegalArgumentException("Media exceeds configured limit");
        URI url=URI.create(meta.path("url").asText(""));String host=url.getHost();
        if(!"https".equalsIgnoreCase(url.getScheme())||url.getUserInfo()!=null||url.getFragment()!=null||url.getPort()!=-1&&url.getPort()!=443||host==null||!Set.of("lookaside.fbsbx.com","lookaside.facebook.com","graph.facebook.com").contains(host.toLowerCase(Locale.ROOT)))throw new IllegalArgumentException("Unapproved media host");
        var bytes=http.download(url,c.secret("accessToken"),WhatsAppMediaTypes.LIMIT);
        if(!WhatsAppMediaTypes.valid(d.mime(),bytes))throw new IllegalArgumentException("Unsupported media content");
        return bytes;
    }
    public String send(Config c,Data d,String recipient){
        String account=account(c,d);if(!recipient.matches("[1-9][0-9]{6,14}")||!WhatsAppMediaTypes.valid(d.mime(),d.content()))throw new IllegalArgumentException("Invalid attachment");
        var uploaded=http.multipart(URI.create(base(c)+account+"/media"),c.secret("accessToken"),WhatsAppMediaTypes.filename(d.filename()),d.mime(),d.content());
        String id=uploaded.path("id").asText("");if(!id.matches("[0-9]{1,100}"))throw new ProviderHttpClient.ProviderFailure("PROVIDER_ACCEPTANCE_UNCONFIRMED");
        var item=new LinkedHashMap<String,Object>();item.put("id",id);
        if("document".equals(d.kind()))item.put("filename",d.filename());
        if(d.caption()!=null&&!d.caption().isBlank())item.put("caption",d.caption());
        var response=http.request("POST",URI.create(base(c)+account+"/messages"),Map.of("Authorization","Bearer "+c.secret("accessToken")),Map.of("messaging_product","whatsapp","recipient_type","individual","to",recipient,"type",d.kind(),d.kind(),item));
        String wamid=response.path("messages").path(0).path("id").asText("");if(wamid.isBlank()||wamid.length()>512)throw new ProviderHttpClient.ProviderFailure("PROVIDER_ACCEPTANCE_UNCONFIRMED");return wamid;
    }
}
