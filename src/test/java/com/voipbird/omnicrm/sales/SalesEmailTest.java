package com.voipbird.omnicrm.sales;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.*;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient.ProviderFailure;
import com.voipbird.omnicrm.integration.email.*;
import jakarta.mail.*;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;
import java.io.*;
import java.util.*;
import static com.voipbird.omnicrm.enums.IntegrationProvider.EMAIL_SMTP_IMAP;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SalesEmailTest {
    final GraphMailClient graph=mock(GraphMailClient.class);
    final MailSessionFactory smtp=mock(MailSessionFactory.class);
    final SalesMailer mail=new SalesMailer(graph,smtp);
    final SalesEmailController.Request request=new SalesEmailController.Request(UUID.randomUUID(),"sales@example.test",0L,
        "buyer@example.test","Estimate for Dubai","Hello, attached. مرحبا");
    Config config(String mode){
        return new Config(request.mailbox(),EMAIL_SMTP_IMAP,UUID.randomUUID(),Map.of("mailAuthMode",mode,"mailbox",request.from()),Map.of());
    }
    byte[] pdf(boolean invoice)throws Exception {
        var saved=JsonMapper.builder().build().readTree("""
            {"company":{"name":"Demo","bank":"Example Bank"},"billing":{"name":"Buyer","arabic":"دبي"},
            "document":{"date":"2026-12-01","currency":"AED","inclusive":false,"lines":[{"quantity":"2","product":"Phone","rate":"550",
            "tax":"5","discount":"50"}]},"amount":"577.50","balance":"550.00","due":"2026-12-31"}
            """);
        return new SalesPdf().render(saved,invoice?"INV-000001":"EST-000001",invoice);
    }
    @Test void graphSendsReadableEstimate()throws Exception {
        var c=config("GRAPH_OAUTH2");
        when(graph.token(c)).thenReturn("test");
        var prepared=mail.prepare(c,request,"EST-000001",pdf(false));
        verify(graph,never()).send(any(),any());
        assertEquals(SalesMailer.Result.ACCEPTED,prepared.send());
        var data=ArgumentCaptor.forClass(String.class);
        verify(graph).send(eq("test"),data.capture());
        var mime=new MimeMessage(Session.getInstance(new Properties()),new ByteArrayInputStream(Base64.getDecoder().decode(data.getValue())));
        assertEquals(request.to(),mime.getAllRecipients()[0].toString());
        assertEquals(request.subject(),mime.getSubject());
        var parts=(Multipart)mime.getContent();
        assertEquals(request.body(),parts.getBodyPart(0).getContent());
        var file=parts.getBodyPart(1);
        assertTrue(file.isMimeType("application/pdf"));
        assertEquals("EST-000001.pdf",file.getFileName());
        try(var reader=new PdfReader(file.getInputStream())){
            var text=new PdfTextExtractor(reader).getTextFromPage(1);
            for(String expected:List.of("EST-000001","Phone","577.50","27.50","Example Bank"))assertTrue(text.contains(expected),text);
        }
    }
    @Test void smtpInvoice()throws Exception {
        var c=config("PASSWORD");
        var session=mock(Session.class);
        var transport=mock(Transport.class);
        when(session.getTransport("smtps")).thenReturn(transport);
        when(smtp.connection(c,true)).thenReturn(new MailSessionFactory.Connection(session,"smtps","example.test",465,"test","test"));
        assertEquals(SalesMailer.Result.ACCEPTED,mail.prepare(c,request,"INV-000001",pdf(true)).send());
        var msg=ArgumentCaptor.forClass(Message.class);
        verify(transport).sendMessage(msg.capture(),any());
        var file=((Multipart)msg.getValue().getContent()).getBodyPart(1);
        assertEquals("INV-000001.pdf",file.getFileName());
        try(var reader=new PdfReader(file.getInputStream())){
            var text=new PdfTextExtractor(reader).getTextFromPage(1);
            assertTrue(text.contains("Balance due")&&text.contains("2026-12-31"),text);
        }
        verify(transport).close();
    }
    @Test void rejectionAndAmbiguousResponse()throws Exception {
        var c=config("GRAPH_OAUTH2");
        when(graph.token(c)).thenReturn("test");
        doThrow(new ProviderFailure("PROVIDER_HTTP_403"),new ProviderFailure("PROVIDER_REQUEST_FAILED")).when(graph).send(any(),any());
        var send=mail.prepare(c,request,"EST-000001",pdf(false));
        assertTrue(assertThrows(ApiException.class,send::send).getMessage().contains("403"));
        assertEquals(SalesMailer.Result.UNKNOWN,send.send());
        verify(graph,times(2)).send(any(),any());
    }
}
