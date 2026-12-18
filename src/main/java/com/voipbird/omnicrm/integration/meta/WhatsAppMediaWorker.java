package com.voipbird.omnicrm.integration.meta;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.repository.WhatsAppMediaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
@Component @RequiredArgsConstructor
public class WhatsAppMediaWorker {
    private final WhatsAppMediaRepository media;
    private final ProviderConfigService configs;
    private final WhatsAppMediaClient client;
    @Scheduled(fixedDelayString="${app.whatsapp.media.poll-ms:3000}")
    public void poll(){for(int i=0;i<3;i++){var m=media.claim();if(m==null)return;try{
        var bytes=client.get(configs.require(m.integration(),IntegrationProvider.WHATSAPP_CLOUD),m);
        media.downloaded(m.id(),bytes,m.mime(),WhatsAppMediaTypes.hash(bytes));
    }catch(RuntimeException e){media.failed(m.id());}}}
}
