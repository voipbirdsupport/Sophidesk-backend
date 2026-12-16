package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.model.OutboundMessage;
import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Date;

@Component
@RequiredArgsConstructor
public class SmtpOutboundClient {
    private final MailSessionFactory mail;

    public String send(Config c, OutboundMessage m) {
        Transport transport = null;
        boolean dispatchStarted = false;
        try {
            var connection = mail.connection(c, true);
            var from = new InternetAddress(c.setting("mailbox"), true);
            from.validate();
            var to = new InternetAddress(m.recipient(), true);
            to.validate();
            if (from.isGroup() || to.isGroup() || !from.getAddress().equals(c.setting("mailbox")) || !to.getAddress().equals(m.recipient()))
                throw new MessagingException("Invalid single mailbox address");
            MimeMessage message = new MimeMessage(connection.session());
            message.setFrom(from);
            message.setRecipient(Message.RecipientType.TO, to);
            // Plain-text reply, without arbitrary recipients or headers supplied by the browser.
            String parent = EmailThreadId.safe(m.replyToMessageId());
            if (parent != null) {
                message.setHeader("In-Reply-To", parent);
                message.setHeader("References", parent);
            }
            String subject = m.subject().replace('\r', ' ').replace('\n', ' ');
            message.setSubject(subject.regionMatches(true, 0, "Re:", 0, 3) ? subject : "Re: " + subject, StandardCharsets.UTF_8.name());
            message.setText(m.body(), StandardCharsets.UTF_8.name());
            message.setSentDate(new Date());
            message.saveChanges();
            String id = message.getMessageID();
            if (id == null || id.length() > 512) throw new MessagingException("Invalid message ID");
            transport = connection.session().getTransport(connection.protocol());
            transport.connect(connection.host(), connection.port(), connection.username(), connection.password());
            dispatchStarted = true;
            transport.sendMessage(message, new Address[]{to});
            return id;
        } catch (Exception e) {
            throw new SendFailure(dispatchStarted);
        } finally {
            if (transport != null) try {
                transport.close();
            } catch (MessagingException ignored) {
            }
        }
    }

    public static final class SendFailure extends RuntimeException {
        private final boolean uncertain;

        public SendFailure(boolean uncertain) {
            super(uncertain ? "SMTP_ACCEPTANCE_UNCONFIRMED" : "SMTP_PRE_SEND_FAILED");
            this.uncertain = uncertain;
        }

        public boolean uncertain() {
            return uncertain;
        }
    }
}
