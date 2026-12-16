package com.voipbird.omnicrm.integration.threecx;

import com.voipbird.omnicrm.dto.TicketDtos.IngestResult;
import com.voipbird.omnicrm.dto.WebhookDtos.Call;
import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.common.WebhookAuthenticator;
import com.voipbird.omnicrm.model.IncomingCommunication;
import com.voipbird.omnicrm.service.CommunicationIngestService;
import com.voipbird.omnicrm.util.Hashing;
import com.voipbird.omnicrm.util.PhoneNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
public class ThreeCxJournalService {
    private final WebhookAuthenticator authenticator;
    private final CommunicationIngestService ingest;

    private static String canonical(Object... fields) {
        var b = new StringBuilder();
        for (Object o : fields) {
            if (o == null) b.append("-1:");
            else {
                String s = o.toString();
                b.append(s.length()).append(':').append(s);
            }
        }
        return b.toString();
    }

    public IngestResult report(UUID integrationId, String key, Call r) {
        var route = authenticator.verify(integrationId, key);
        if (route.provider() != IntegrationProvider.THREE_CX) throw new BadCredentialsException("Invalid integration");
        if (r.endTimeMillis() < r.startTimeMillis()) throw ApiException.bad("Call end precedes call start");
        String type = switch (r.callType().trim().toUpperCase(Locale.ROOT)) {
            case "INBOUND" -> "INBOUND_ANSWERED";
            case "OUTBOUND" -> "OUTBOUND_ANSWERED";
            case "MISSED" -> "INBOUND_MISSED";
            case "NOTANSWERED", "UNANSWERED" -> "OUTBOUND_UNANSWERED";
            default -> throw ApiException.bad("Unsupported 3CX call type");
        };
        String phone;
        try {
            phone = PhoneNormalizer.normalize(r.number());
        } catch (ApiException e) {
            phone = null;
        }
        String agent = r.agent() != null && r.agent().trim().matches("[0-9]{3,8}") ? r.agent().trim() : null;
        if (agent != null && agent.equals(Objects.toString(r.queueExtension(), "").trim())) agent = null;
        String[] d = r.duration().split(":");
        long seconds = Long.parseLong(d[0]) * 3600 + Long.parseLong(d[1]) * 60 + Long.parseLong(d[2]);
        String canonical = canonical(type, Objects.toString(phone, r.number()), agent, r.queueExtension(), r.startTimeMillis(), r.endTimeMillis(), seconds);
        // ReportCall does not document a stable call ID. Prefer an upstream CDR ID if available.
        String external = r.externalCallId() == null || r.externalCallId().isBlank() ? "3cx-fingerprint:" + Hashing.sha256(canonical) : r.externalCallId().trim();
        boolean inbound = type.startsWith("INBOUND");
        String raw = r.number() == null || r.number().isBlank() ? null : r.number().trim();
        String recording = r.recordingRef(); // Do not persist signed URL query strings or userinfo.
        if (recording != null) {
            try {
                var u = java.net.URI.create(recording);
                if (u.getUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null) recording = null;
            } catch (IllegalArgumentException e) {
                recording = null;
            }
        }
        String queue = r.queueExtension() == null || r.queueExtension().isBlank() ? null : r.queueExtension().trim();
        String note = "3CX call ended at " + Instant.ofEpochMilli(r.endTimeMillis()) + (queue == null ? "" : "; queue " + queue);
        var result = ingest.ingest(new IncomingCommunication("INTEGRATION:" + route.id(), external, route.departmentId(), Channel.CALL, "3CX " + type.replace('_', ' '), phone, null, null, type, inbound ? raw : agent, inbound ? agent : raw, note, agent, seconds, recording, Instant.ofEpochMilli(r.startTimeMillis()), Instant.ofEpochMilli(r.endTimeMillis())));
        log.info("3CX journal accepted integration={} type={} ticket={} taskCreated={}", integrationId, type, result.ticketId(), result.taskCreated());
        return result;
    }
}
