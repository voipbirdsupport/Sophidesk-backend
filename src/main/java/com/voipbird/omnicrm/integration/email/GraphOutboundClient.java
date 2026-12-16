package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.model.OutboundMessage;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.Properties;

@Component
@RequiredArgsConstructor
public class GraphOutboundClient {
    private final GraphMailClient graph;

    public String send(Config c, OutboundMessage m) {
        // Validate and obtain token before dispatch; no send has occurred if this stage fails.
        final String token, encoded, messageId;
        try {
            token = graph.token(c);
            graph.verifyMailbox(c, token);
            var from = new InternetAddress(c.setting("mailbox"), true);
            from.validate();
            var to = new InternetAddress(m.recipient(), true);
            to.validate();
            if (from.isGroup() || to.isGroup() || !from.getAddress().equals(c.setting("mailbox")) || !to.getAddress().equals(m.recipient()))
                throw new MessagingException("Invalid recipient");
            var mail = new MimeMessage(Session.getInstance(new Properties()));
            mail.setFrom(from);
            mail.setRecipient(Message.RecipientType.TO, to);
            String parent = EmailThreadId.safe(m.replyToMessageId());
            if (parent != null) {
                mail.setHeader("In-Reply-To", parent);
                mail.setHeader("References", parent);
            }
            String subject = m.subject().replace('\r', ' ').replace('\n', ' ');
            mail.setSubject(subject.regionMatches(true, 0, "Re:", 0, 3) ? subject : "Re: " + subject, StandardCharsets.UTF_8.name());
            mail.setText(m.body(), StandardCharsets.UTF_8.name());
            mail.setSentDate(new Date());
            mail.saveChanges();
            messageId = mail.getMessageID();
            if (messageId == null || messageId.length() > 512) throw new MessagingException("Invalid message ID");
            var bytes = new ByteArrayOutputStream();
            mail.writeTo(bytes);
            encoded = Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (Exception e) {
            throw new SmtpOutboundClient.SendFailure(false);
        }
        // 202 only means accepted. Uncertain sends are handled by the persistent outbound queue.
        graph.send(token, encoded);
        return messageId;
    }
}
