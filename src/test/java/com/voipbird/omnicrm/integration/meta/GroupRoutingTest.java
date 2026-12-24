package com.voipbird.omnicrm.integration.meta;

import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GroupRoutingTest {
    @Test void agentAndEngineerRequests(){
        for(var text:List.of("Please connect me with engineer now","please connect to the agents","Customer: Please connect me with an engineer now","agent"))
            assertTrue(AssistantQueue.human(text));
        assertFalse(AssistantQueue.human("How much does this cost?"));
    }
    @Test void sameChannelAcknowledgments(){
        var http=mock(ProviderHttpClient.class);
        when(http.request(any(),any(),any(),any())).thenReturn(JsonMapper.builder().build().readTree("{\"messages\":[{\"id\":\"accepted\"}]}"));
        var c=new Config(UUID.randomUUID(),IntegrationProvider.WHATSAPP_CLOUD,UUID.randomUUID(),
            Map.of("phoneNumberId","12345","apiVersion","v22.0"),Map.of("accessToken","mock"));
        var api=new MetaOutboundClient(http);
        api.sendGroup(c,"group-id",SupportRouting.WAIT);
        api.sendText(c,"123456789",SupportRouting.WAIT);
        for(String type:List.of("group","individual"))
            verify(http).request(eq("POST"),any(),any(),argThat(data->data instanceof Map<?,?> m &&
                type.equals(m.get("recipient_type")) && ("group".equals(type)?"group-id":"123456789").equals(m.get("to"))));
    }
}
