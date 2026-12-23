package com.voipbird.omnicrm.sales;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient.ProviderFailure;
import com.voipbird.omnicrm.integration.email.*;
import jakarta.mail.*;
import jakarta.mail.internet.*;
import jakarta.mail.util.ByteArrayDataSource;
import jakarta.activation.DataHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.io.*;
import java.util.*;

@Component @RequiredArgsConstructor
class SalesMailer {
    private final GraphMailClient graph;
    private final MailSessionFactory smtp;
    enum Result { ACCEPTED, UNKNOWN }
    interface Prepared { Result send(); }

    private static InternetAddress address(String value) throws MessagingException {
        var a=new InternetAddress(value,true);
        a.validate();
        if(a.isGroup()||!value.equals(a.getAddress())||value.contains("\r")||value.contains("\n"))
            throw ApiException.bad("Use one email address without a display name.");
        return a;
    }

    Prepared prepare(Config c, SalesEmailController.Request request,String number,byte[] pdf){
        if(pdf.length>2000000)throw ApiException.bad("PDF exceeds 2 MB. Reduce the document size before sending.");
        try {
            var message=new MimeMessage(Session.getInstance(new Properties()));
            message.setFrom(address(c.setting("mailbox")));
            message.setRecipient(Message.RecipientType.TO,address(request.to()));
            message.setSubject(request.subject(),"UTF-8");
            var parts=new MimeMultipart("mixed");
            var body=new MimeBodyPart();
            body.setText(request.body(),"UTF-8");
            parts.addBodyPart(body);
            var attachment=new MimeBodyPart();
            attachment.setDataHandler(new DataHandler(new ByteArrayDataSource(pdf,"application/pdf")));
            attachment.setFileName(number+".pdf");
            attachment.setDisposition(Part.ATTACHMENT);
            parts.addBodyPart(attachment);
            message.setContent(parts);
            message.saveChanges();
            if(MailAccountPolicy.graph(c.settings())){
                var bytes=new ByteArrayOutputStream();
                message.writeTo(bytes);
                var encoded=Base64.getEncoder().encodeToString(bytes.toByteArray());
                var token=graph.token(c);
                graph.verifyMailbox(c,token);
                return ()->{
                    try {graph.send(token,encoded);return Result.ACCEPTED;}
                    catch(ProviderFailure e){
                        String code=e.getMessage();
                        if(code.matches("PROVIDER_HTTP_4[0-9]{2}")&&!Set.of("PROVIDER_HTTP_408","PROVIDER_HTTP_409","PROVIDER_HTTP_425").contains(code))
                            throw ApiException.bad("Microsoft rejected the email (HTTP "+code.substring(14)+"). Check the mailbox and sending permissions.");
                        return Result.UNKNOWN;
                    }
                };
            }
            var connection=smtp.connection(c,true);
            return ()->{
                Transport transport=null;
                boolean started=false;
                try {
                    transport=connection.session().getTransport(connection.protocol());
                    transport.connect(connection.host(),connection.port(),connection.username(),connection.password());
                    started=true;
                    transport.sendMessage(message,message.getAllRecipients());
                    return Result.ACCEPTED;
                } catch(MessagingException e){
                    if(!started)throw ApiException.bad("SMTP connection failed. Check the mailbox settings.");
                    return Result.UNKNOWN;
                } finally {if(transport!=null)try{transport.close();}catch(MessagingException ignored){}}
            };
        }catch(ApiException e){throw e;}
        catch(Exception e){throw ApiException.bad("Email was not sent. Check the addresses and reconnect the mailbox if necessary.");}
    }
}
