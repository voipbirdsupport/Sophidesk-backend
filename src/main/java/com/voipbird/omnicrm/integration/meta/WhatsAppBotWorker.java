package com.voipbird.omnicrm.integration.meta;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.repository.WhatsAppBotRepository;
import com.voipbird.omnicrm.service.impl.WhatsAppBotService;
import lombok.RequiredArgsConstructor;
import org.slf4j.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.*;
@Component @RequiredArgsConstructor
public class WhatsAppBotWorker {
    private static final Logger log=LoggerFactory.getLogger(WhatsAppBotWorker.class);
    private final WhatsAppBotRepository bot;
    private final WhatsAppBotService service;
    private final ProviderConfigService configs;
    private final MetaOutboundClient meta;
    @Scheduled(fixedDelayString="${app.whatsapp.bot.poll-ms:1000}")
    public void poll(){
        for(int i=0;i<10;i++){
            var item=bot.claim();if(item==null)return;
            String status="UNKNOWN",providerId=null;
            try{
                if(!bot.get(item.integration()).settings().enabled())status="CANCELLED";
                else if(item.inbound().isBefore(Instant.now().minus(Duration.ofHours(24))))status="EXPIRED";
                else {
                    var c=configs.require(item.integration(),IntegrationProvider.WHATSAPP_CLOUD);
                    if(!c.setting("phoneNumberId").equals(item.account()))status="CANCELLED";
                    else {providerId=meta.sendText(c,item.sender(),item.body());status="SENT";}
                }
            }catch(com.voipbird.omnicrm.integration.common.ProviderHttpClient.ProviderFailure e){if(e.getMessage()!=null&&e.getMessage().matches("PROVIDER_HTTP_4[0-9]{2}"))status="FAILED";}
            catch(RuntimeException e){log.warn("WhatsApp bot send unavailable: {}",item.id());}
            bot.finish(item.id(),status,providerId);
        }
    }
    @Scheduled(fixedDelayString="${app.whatsapp.bot.expire-ms:60000}")
    public void expire(){for(var d:bot.due())try{service.expire(d);}catch(RuntimeException e){log.warn("WhatsApp registration handoff deferred: {}",d.integration());}}
}
