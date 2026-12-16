package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.model.IncomingCommunication;
import com.voipbird.omnicrm.repository.EmailSyncRepository;
import com.voipbird.omnicrm.util.Hashing;
import jakarta.mail.*;
import jakarta.mail.internet.InternetAddress;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Date;
import java.util.TreeMap;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ImapMailboxWorker {
    private static final Logger log = LoggerFactory.getLogger(ImapMailboxWorker.class);
    private final ProviderConfigService configs;
    private final MailSessionFactory mail;
    private final EmailSyncRepository sync;
    private final EmailIdentityService identity;

    @Scheduled(fixedDelayString = "${app.email.poll-ms:15000}")
    public void poll() {
        for (UUID id : configs.activeIds(IntegrationProvider.EMAIL_SMTP_IMAP)) {
            try {
                var c = configs.require(id, IntegrationProvider.EMAIL_SMTP_IMAP);
                if (!MailAccountPolicy.graph(c.settings())) pollOne(c);
            } catch (Exception e) {
                log.warn("Email synchronization failed for integration {} (check configuration, mailbox and UIDVALIDITY)", id);
            }
        }
    }

    private void pollOne(Config c) throws Exception {
        var connection = mail.connection(c, false);
        String folderName = c.settings().getOrDefault("folder", "INBOX");
        String key = Hashing.sha256(connection.host() + ":" + connection.port() + ":" + connection.username() + ":" + folderName);
        Store store = connection.session().getStore(connection.protocol());
        try {
            store.connect(connection.host(), connection.port(), connection.username(), connection.password());
            Folder folder = store.getFolder(folderName);
            folder.open(Folder.READ_ONLY);
            try {
                if (!(folder instanceof UIDFolder uidFolder))
                    throw new IllegalStateException("IMAP UID support required");
                long validity = uidFolder.getUIDValidity(), next = uidFolder.getUIDNext();
                if (validity <= 0 || next <= 0) throw new IllegalStateException("Mailbox UID state unavailable");
                var cursor = sync.cursor(c.id(), key, validity);
                long last;
                if (cursor.isPresent()) last = cursor.getAsLong();
                else {
                    if (sync.priorValidity(c.id(), key, validity))
                        throw new IllegalStateException("UIDVALIDITY changed; review mailbox before resuming");
                    last = switch (c.setting("initialImport")) {
                        case "ALL" -> 0L;
                        case "NEW_ONLY" -> next - 1;
                        default -> throw new IllegalStateException("Invalid initial import mode");
                    };
                    sync.advance(c.id(), key, validity, last);
                }
                if (last >= next - 1) return;
                // Bound the UID range and message count; advance only after each durable inbox or ticket commit.
                long end = Math.min(next - 1, last + 499);
                var messages = uidFolder.getMessagesByUID(last + 1, end);
                var batch = new TreeMap<Long, Message>();
                for (Message message : messages)
                    if (message != null) {
                        long uid = uidFolder.getUID(message);
                        if (uid > last && uid <= end) batch.put(uid, message);
                    }
                int count = 0;
                for (var item : batch.entrySet()) {
                    if (count++ >= 25) return;
                    importOne(c, key, validity, item.getKey(), item.getValue());
                    sync.advance(c.id(), key, validity, item.getKey());
                }
                // Gaps can be expunged UIDs; this closed snapshot contains no other messages up to end.
                sync.advance(c.id(), key, validity, end);
            } finally {
                if (folder.isOpen()) folder.close(false);
            }
        } finally {
            if (store.isConnected()) store.close();
        }
    }

    private void importOne(Config c, String key, long validity, long uid, Message m) throws Exception {
        Address[] from = m.getFrom();
        String sender = null;
        if (from != null && from.length == 1 && from[0] instanceof InternetAddress a) {
            String raw = a.getAddress();
            if (raw != null && raw.length() <= 250) {
                try {
                    var validated = new InternetAddress(raw, true);
                    validated.validate();
                    if (raw.contains("@")) sender = validated.getAddress();
                } catch (MessagingException ignored) {
                }
            }
        }
        String subject = m.getSubject();
        if (subject == null || subject.isBlank()) subject = "(No subject)";
        Date date = m.getReceivedDate();
        if (date == null) date = m.getSentDate();
        Instant at = date == null ? Instant.EPOCH : date.toInstant();
        String body = EmailContentReader.read(m);
        String externalId = "imap:" + key + ":" + validity + ":" + uid;
        String[] ids = m.getHeader("Message-ID");
        String messageId = ids != null && ids.length == 1 ? EmailThreadId.safe(ids[0]) : null;
        identity.accept(new IncomingCommunication("INTEGRATION:" + c.id(), externalId, c.departmentId(), Channel.EMAIL, EmailContentReader.clip(subject, 250), null, sender, sender, "EMAIL_INBOUND", sender, c.setting("mailbox"), body, null, null, null, at), messageId);
    }
}
