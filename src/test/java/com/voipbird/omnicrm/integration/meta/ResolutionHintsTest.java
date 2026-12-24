package com.voipbird.omnicrm.integration.meta;

import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.integration.meta.ResolutionHints.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ResolutionHintsTest {
    final List<Example> examples=List.of(new Example("Finridge Wi-Fi not working","Restarted router for Zakir 0500000000. Password: secret"),
        new Example("Email not working","Reinstalled Outlook"),new Example("wifi","Router restart failed"));
    @Test void matchesAcrossCustomersButExcludesUnrelatedAndFailedFixes(){
        var matches=ResolutionHints.matches("Acme wireless offline",examples);
        assertEquals(1,matches.size());
        assertEquals("restart router",matches.getFirst().fix());
        assertTrue(ResolutionHints.matches("not working",examples).isEmpty());
        var hints=new ResolutionHints(null,null,null,null);
        assertEquals("LOCAL",hints.suggest(Set.of("wifi"),matches,null).source());
    }
    @Test void providerOnlyReceivesTechnicalKeywords(){
        var http=mock(ProviderHttpClient.class);
        var keys=mock(AiKeys.class);
        when(keys.token(any())).thenReturn("test");
        when(http.request(any(),any(),any(),any())).thenReturn(JsonMapper.builder().build()
            .readTree("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"Check router status.\"}}]}"));
        var hints=new ResolutionHints(null,null,keys,http);
        var current="Acme wireless offline";
        var result=hints.suggest(ResolutionHints.terms(current),ResolutionHints.matches(current,examples),
            new Model(AssistantSettings.Provider.OPENAI,"test"));
        assertEquals("AI",result.source());
        verify(http).request(any(),any(),any(),argThat(payload->{
            String text=payload.toString().toLowerCase(Locale.ROOT);
            return text.contains("restart router")&&List.of("acme","finridge","zakir","0500000000","secret").stream().noneMatch(text::contains);
        }));
    }
}
