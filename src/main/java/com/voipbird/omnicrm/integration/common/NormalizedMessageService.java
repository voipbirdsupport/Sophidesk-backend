package com.voipbird.omnicrm.integration.common;

import com.voipbird.omnicrm.dto.TicketDtos.IngestResult;
import com.voipbird.omnicrm.dto.WebhookDtos.Message;
import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.model.IncomingCommunication;
import com.voipbird.omnicrm.service.CommunicationIngestService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NormalizedMessageService {
    private final WebhookAuthenticator auth;
    private final CommunicationIngestService ingest;

    // Trusted relay contract. Native provider signatures and event parsing belong to their own adapters.
    public IngestResult receive(UUID id, String key, Message r) {
        var route = auth.verify(id, key);
        Channel ch = route.provider().channel();
        if (ch == null || ch == Channel.CALL) throw new BadCredentialsException("Invalid integration");
        if (r.externalEventId().startsWith("meta:") || r.externalEventId().startsWith("imap:"))
            throw com.voipbird.omnicrm.exception.ApiException.bad("Reserved native event identifier");
        return ingest.ingest(new IncomingCommunication("INTEGRATION:" + id, r.externalEventId(), route.departmentId(), ch, r.subject().trim(), r.phone(), r.email(), r.contactHandle(), r.eventType(), r.fromAddress(), r.toAddress(), r.messageBody(), null, null, null, r.occurredAt()));
    }
}
