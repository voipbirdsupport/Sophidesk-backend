package com.voipbird.omnicrm.integration.common;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.enums.OutboundStatus;
import com.voipbird.omnicrm.integration.email.SmtpOutboundClient;
import com.voipbird.omnicrm.integration.meta.MetaOutboundClient;
import com.voipbird.omnicrm.model.OutboundMessage;
import com.voipbird.omnicrm.repository.InboxRepository;
import com.voipbird.omnicrm.repository.OutboundMessageRepository;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.security.CustomUserDetails;
import com.voipbird.omnicrm.security.CustomUserDetailsService;
import com.voipbird.omnicrm.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OutboundWorker {
    private static final Logger log = LoggerFactory.getLogger(OutboundWorker.class);
    private final OutboundMessageRepository messages;
    private final InboxRepository inbox;
    private final ProviderConfigService configs;
    private final CustomUserDetailsService users;
    private final MetaOutboundClient meta;
    private final SmtpOutboundClient smtp;
    private final com.voipbird.omnicrm.integration.email.GraphOutboundClient graph;
    private final AuditService audit;

    private static boolean allowed(CustomUserDetails u, UUID department) {
        if (!u.isEnabled()) return false;
        if (CurrentUser.isSuperAdmin(u)) return true;
        var grants = u.getAuthorities().stream().map(a -> a.getAuthority()).collect(java.util.stream.Collectors.toSet());
        return u.departmentIds().contains(department) && grants.containsAll(Set.of("INBOX:READ", "INBOX:CREATE", "TICKETS:READ"));
    }

    @Scheduled(fixedDelayString = "${app.outbound.poll-ms:1000}")
    public void poll() {
        for (int i = 0; i < 10; i++) {
            var next = messages.claim();
            if (next.isEmpty()) return;
            dispatch(next.get());
        }
    }

    private void dispatch(OutboundMessage m) {
        final ProviderConfigService.Config c;
        try {
            var r = inbox.route(m.ticketId(), m.inboundEventId()).orElseThrow();
            var user = users.loadById(m.requestedBy());
            if (!allowed(user, r.departmentId()) || !Objects.equals(r.integrationId(), m.integrationId()) || !r.sender().equals(m.sender()) || !r.recipient().equals(m.recipient()))
                throw new IllegalStateException("Reply no longer authorized");
            c = configs.require(m.integrationId(), m.provider());
            ReplyPolicy.validate(r, c, m.body(), Instant.now());
        } catch (RuntimeException e) {
            fail(m, OutboundStatus.FAILED, "PRE_SEND_VALIDATION_FAILED");
            return;
        }
        final String providerId;
        try {
            providerId = m.provider() == IntegrationProvider.EMAIL_SMTP_IMAP ? (com.voipbird.omnicrm.integration.email.MailAccountPolicy.graph(c.settings()) ? graph.send(c, m) : smtp.send(c, m)) : meta.send(c, m);
        } catch (SmtpOutboundClient.SendFailure e) {
            fail(m, e.uncertain() ? OutboundStatus.UNKNOWN : OutboundStatus.FAILED, e.getMessage());
            return;
        } catch (ProviderHttpClient.ProviderFailure e) {
            String code = e.getMessage();
            boolean definite = code != null && code.matches("PROVIDER_HTTP_4[0-9]{2}") && !Set.of("PROVIDER_HTTP_408", "PROVIDER_HTTP_409", "PROVIDER_HTTP_425").contains(code);
            fail(m, definite ? OutboundStatus.FAILED : OutboundStatus.UNKNOWN, code == null ? "PROVIDER_REQUEST_FAILED" : code);
            return;
        } catch (IllegalArgumentException | IllegalStateException e) {
            fail(m, OutboundStatus.FAILED, "PROVIDER_CONFIG_INVALID");
            return;
        } catch (RuntimeException e) {
            fail(m, OutboundStatus.UNKNOWN, "SEND_RESULT_UNCONFIRMED");
            return;
        }
        try {
            if (messages.sent(m, providerId))
                audit.recordAs(m.requestedBy(), "REPLY_ACCEPTED", "OUTBOUND_MESSAGE", m.id());
            else log.warn("Outbound acceptance could not be matched to an active lease: {}", m.id());
        } catch (RuntimeException e) {
            // The provider may have accepted the send. Never replay after a database/audit error.
            log.warn("Outbound acceptance persistence requires reconciliation: {}", m.id());
            try {
                messages.fail(m, OutboundStatus.UNKNOWN, "RESULT_PERSISTENCE_FAILED");
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void fail(OutboundMessage m, OutboundStatus status, String code) {
        if (messages.fail(m, status, code))
            audit.recordAs(m.requestedBy(), "REPLY_" + status.name(), "OUTBOUND_MESSAGE", m.id());
    }
}
