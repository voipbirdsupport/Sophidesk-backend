package com.voipbird.omnicrm.integration.meta;

import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.sales.SalesController;
import com.voipbird.omnicrm.exception.ApiException;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AssistantTest {
    @Test void directHumanRequestsDoNotNeedAModel(){
        for(String request:List.of("agent","Please open a ticket","I want to speak with a person","تذكرة"))
            assertTrue(AssistantQueue.human(request));
        assertFalse(AssistantQueue.human("What are your business hours?"));
    }
    @Test void onlyConfiguredProviderReceivesChatAndInventoryIsOptIn(){
        var db=mock(JdbcTemplate.class);
        var http=mock(ProviderHttpClient.class);
        var env=new MockEnvironment().withProperty("SOPHIDESK_OPENAI_API_KEY","example");
        var service=new AssistantSettings(db,null,new AiKeys(mock(JdbcTemplate.class),env,null,null),null,http);
        var c=new AssistantSettings.Config(UUID.randomUUID(),AssistantSettings.Provider.OPENAI,"gpt-4.1-mini",
            "Public contact information",false,true,UUID.randomUUID(),"123");
        when(http.request(eq("POST"),eq(c.provider().url),eq(Map.of("Authorization","Bearer example")),any()))
            .thenReturn(JsonMapper.builder().build().readTree("""
            {"choices":[{"message":{"content":"Hello"},"finish_reason":"stop"}]}
            """));
        assertEquals("Hello",service.answer(c,List.of(),"Hi"));
        verifyNoInteractions(db);
        assertThrows(ApiException.class,()->new AssistantSettings(db,null,new AiKeys(mock(JdbcTemplate.class),new MockEnvironment(),null,null),null,http).answer(c,List.of(),"Hi"));
        verify(http,times(1)).request(any(),any(),any(),any());
    }
    @Test void literalSearchAndGuardedDeletes(){
        var db=mock(JdbcTemplate.class);
        var sales=new SalesController(db,null);
        String input="O'Reilly %_";
        sales.findCustomer(input);
        sales.findItem(input,"INR");
        verify(db).queryForList(argThat((String sql)->sql.contains("position(lower(?)")&&!sql.contains(input)),eq(input),eq(input));
        verify(db).queryForList(argThat((String sql)->sql.contains("currency=?")&&!sql.contains(input)),eq("INR"),eq(input),eq(input));
        UUID id=UUID.randomUUID();
        assertThrows(ApiException.class,()->sales.remove("invoices",id,0));
        verify(db).update(contains("NOT sent AND paid=0 AND estimate_id IS NULL"),eq(id),eq(0L));
        assertThrows(ApiException.class,()->sales.remove("unknown",id,0));
    }

    @Test void handoffCreatesRoutableTicketAndMarksNotification(){
        var db=mock(JdbcTemplate.class);
        var bot=mock(com.voipbird.omnicrm.repository.WhatsAppBotRepository.class);
        var ingest=mock(com.voipbird.omnicrm.service.CommunicationIngestService.class);
        var queue=new AssistantQueue(db,null,bot,null,ingest,null,null,null);
        var t=new AssistantQueue.Turn(17,UUID.randomUUID(),UUID.randomUUID(),"123456789","123",
            "meta:example","open ticket",java.time.Instant.now(),UUID.randomUUID(),false);
        var ticket=UUID.randomUUID();
        when(ingest.ingestLocal(any())).thenReturn(new com.voipbird.omnicrm.dto.TicketDtos.IngestResult(ticket,true,false,null,null));
        queue.handoff(t);
        verify(ingest).ingestLocal(argThat(e->e.departmentId().equals(t.department())&&e.fromAddress().equals(t.sender())
            &&e.toAddress().equals(t.account())&&e.externalEventId().equals(t.key())&&e.messageBody().equals(t.body())));
        verify(db).update(contains("state='HANDOFF'"),eq(ticket),eq(17L));
    }
}
