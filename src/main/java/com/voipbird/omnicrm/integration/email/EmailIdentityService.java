package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.model.IncomingCommunication;
import com.voipbird.omnicrm.repository.CommunicationIngestRepository;
import com.voipbird.omnicrm.repository.EmailIdentityRepository;
import com.voipbird.omnicrm.repository.EmailIdentityRepository.Claim;
import com.voipbird.omnicrm.service.CommunicationIngestService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
public class EmailIdentityService {
    private final EmailIdentityRepository jobs;
    private final CommunicationIngestService ingest;
    private final CommunicationIngestRepository receipts;

    @Transactional
    public void accept(IncomingCommunication e, String originalMessageId) {
        if (e.email() == null || e.email().isBlank()) ingest.ingest(e);
        else jobs.stage(e, originalMessageId);
    }

    @Transactional
    public void acceptGraph(IncomingCommunication e, String originalMessageId, String mailboxKey, String conversationId) {
        if (e.email() == null || e.email().isBlank()) {
            ingest.ingest(e);
            return;
        }
        jobs.stage(e, originalMessageId);
        jobs.graphMetadata(e.sourceKey(), e.externalEventId(), mailboxKey, conversationId);
    }

    @Transactional(readOnly = true)
    public boolean received(String source, String external) {
        return jobs.exists(source, external);
    }

    @Transactional
    public Optional<Claim> claim() {
        return jobs.claim();
    }

    @Transactional
    public void complete(Claim c, com.voipbird.omnicrm.integration.alisons.AliSonsClient.EmailResult identity) {
        if (!jobs.owns(c)) return;
        var e = c.event();
        var resolved = new IncomingCommunication(e.sourceKey(), e.externalEventId(), e.departmentId(), e.channel(), e.subject(), identity.phone(), e.email(), e.contactHandle(), e.eventType(), e.fromAddress(), e.toAddress(), e.messageBody(), e.agentExtension(), e.durationSeconds(), e.recordingRef(), e.occurredAt());
        var result = identity.classification() == null ? ingest.ingest(resolved) : ingest.ingestResolved(resolved, identity.classification());
        jobs.complete(c, result.ticketId());
        log.info("Email ticket imported: ticketId={} newTicket={}", result.ticketId(), result.created());
    }

    /**
     * Receipt, ticket, task, pending classification and queue completion commit together.
     */
    @Transactional
    public void completeWithoutIdentity(Claim c) {
        if (!jobs.owns(c)) return;
        var result = ingest.ingest(c.event());
        receipts.enqueueAwaitingEmail(result.ticketId());
        jobs.complete(c, result.ticketId());
        log.info("Email ticket imported without A&S lookup: ticketId={} newTicket={}", result.ticketId(), result.created());
    }

    @Transactional
    public void retry(Claim c) {
        if (jobs.owns(c)) jobs.retry(c);
    }
}
