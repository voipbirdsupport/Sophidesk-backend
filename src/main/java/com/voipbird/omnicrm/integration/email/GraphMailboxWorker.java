package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.model.IncomingCommunication;
import com.voipbird.omnicrm.repository.GraphMailSyncRepository;
import com.voipbird.omnicrm.repository.GraphThreadRepository;
import com.voipbird.omnicrm.util.Hashing;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Durable Graph delta paging. One bounded page per poll; each message is durably staged before cursor advancement.
 */
@Component
@RequiredArgsConstructor
public class GraphMailboxWorker {
    private static final Logger log = LoggerFactory.getLogger(GraphMailboxWorker.class);
    private static final String PREFER = "IdType=\"ImmutableId\", odata.maxpagesize=25";
    private final ProviderConfigService configs;
    private final GraphMailClient graph;
    private final GraphMailSyncRepository cursors;
    private final EmailIdentityService identity;
    private final Clock clock;
    private final GraphThreadRepository threads;
    private final Map<UUID, Retry> retry = new HashMap<>();
    @Value("${app.email.graph.trust-internal-headers:true}")
    private boolean trustInternal;

    @Scheduled(fixedDelayString = "${app.email.poll-ms:15000}")
    public void poll() {
        var ids = configs.activeIds(IntegrationProvider.EMAIL_SMTP_IMAP);
        retry.keySet().retainAll(ids);
        for (UUID id : ids) {
            Retry prior = retry.get(id);
            if (prior != null && clock.instant().isBefore(prior.at())) continue;
            try {
                var c = configs.require(id, IntegrationProvider.EMAIL_SMTP_IMAP);
                if (!MailAccountPolicy.graph(c.settings())) continue;
                pollOne(c);
                retry.remove(id);
            } catch (Exception e) {
                int n = prior == null ? 1 : Math.min(8, prior.failures() + 1);
                retry.put(id, new Retry(clock.instant().plusSeconds(Math.min(3600, 15L * (1L << n))), n));
                String code = e instanceof ProviderHttpClient.ProviderFailure ? e.getMessage() : "GRAPH_SYNC_FAILED";
                log.warn("Graph mailbox {} synchronization paused: {}", id, code);
            }
        }
    }

    private void pollOne(Config c) {
        String token = graph.token(c);
        graph.verifyMailbox(c, token);
        String key = Hashing.sha256(c.setting("mailbox").toLowerCase(Locale.ROOT));
        var cursor = cursors.initialize(c.id(), key, GraphMailPolicy.INITIAL, "ALL".equals(c.setting("initialImport")) ? Instant.EPOCH : clock.instant());
        var page = graph.get(token, GraphMailPolicy.deltaUri(cursor.link()), PREFER);
        if (!page.path("value").isArray()) throw new IllegalStateException("Invalid Graph delta response");
        String next = page.path("@odata.nextLink").asText("");
        if (next.isBlank()) next = page.path("@odata.deltaLink").asText("");
        GraphMailPolicy.deltaUri(next);
        threads.bind(c, key);
        int staged = 0;
        for (var entry : page.path("value")) {
            if (entry.has("@removed") || entry.path("isDraft").asBoolean(false)) continue;
            String date = entry.path("receivedDateTime").asText("");
            if (!date.isBlank() && Instant.parse(date).isBefore(cursor.cutoff())) continue;
            String id = entry.path("id").asText("");
            GraphMailPolicy.messageUri(id, false);
            if (identity.received("INTEGRATION:" + c.id(), "graph:" + Hashing.sha256(key + ":" + id))) continue;
            JsonNode message;
            boolean preview = false;
            try {
                message = graph.get(token, GraphMailPolicy.messageUri(id, false), "IdType=\"ImmutableId\", outlook.body-content-type=\"text\"");
            } catch (ProviderHttpClient.ProviderFailure e) {
                if ("PROVIDER_HTTP_404".equals(e.getMessage())) continue;
                if (!"PROVIDER_RESPONSE_TOO_LARGE".equals(e.getMessage())) throw e;
                // Large bodies may exceed the bounded HTTP response. Preserve a preview and explicit notice.
                try {
                    message = graph.get(token, GraphMailPolicy.messageUri(id, true), "IdType=\"ImmutableId\"");
                    preview = true;
                } catch (ProviderHttpClient.ProviderFailure ex) {
                    if ("PROVIDER_HTTP_404".equals(ex.getMessage())) continue;
                    throw ex;
                }
            }
            if (importOne(c, key, cursor.cutoff(), id, message, preview)) staged++;
        }
        cursors.advance(c.id(), key, cursor.link(), next);
        if (staged > 0) log.info("Graph mailbox {} staged {} message(s)", c.id(), staged);
    }

    private boolean importOne(Config c, String key, Instant cutoff, String id, JsonNode m, boolean preview) {
        if (m.path("isDraft").asBoolean(false)) return false;
        Instant at = Instant.parse(m.path("receivedDateTime").asText(""));
        if (at.isBefore(cutoff)) return false;
        // Actual provider metadata and unique text, not a fabricated split of quoted history.
        var message = GraphThreadMessage.read(key, id, m, preview);
        if (threads.captureReply(c, key, message, trustInternal)) return true;
        String sender = GraphThreadMessage.address(m.path("from").path("emailAddress").path("address").asText(""));
        String external = "graph:" + message.key();
        identity.acceptGraph(new IncomingCommunication("INTEGRATION:" + c.id(), external, c.departmentId(), Channel.EMAIL, message.subject(), null, sender, sender, "EMAIL_INBOUND", sender, c.setting("mailbox"), message.body(), null, null, null, at), message.internetId(), key, message.conversationId());
        return true;
    }

    private record Retry(Instant at, int failures) {
    }
}
