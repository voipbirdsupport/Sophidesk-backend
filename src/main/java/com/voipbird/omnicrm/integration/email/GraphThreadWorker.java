package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.repository.GraphThreadRepository;
import com.voipbird.omnicrm.util.Hashing;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.util.*;

/**
 * Bounded per-mailbox history fetch, independent of the Inbox delta cursor.
 */
@Component
@RequiredArgsConstructor
public class GraphThreadWorker {
    private static final Logger log = LoggerFactory.getLogger(GraphThreadWorker.class);
    private static final String PREFER = "IdType=\"ImmutableId\"";
    private final ProviderConfigService configs;
    private final GraphMailClient graph;
    private final GraphThreadRepository threads;
    private final Map<UUID, java.time.Instant> retryAfter = new HashMap<>();
    @Value("${app.email.graph.trust-internal-headers:true}")
    private boolean trustInternal;

    @Scheduled(fixedDelayString = "${app.email.graph.thread-poll-ms:15000}")
    public void poll() {
        var ids = configs.activeIds(IntegrationProvider.EMAIL_SMTP_IMAP);
        retryAfter.keySet().retainAll(ids);
        for (UUID id : ids) {
            if (java.time.Instant.now().isBefore(retryAfter.getOrDefault(id, java.time.Instant.EPOCH))) continue;
            try {
                var c = configs.require(id, IntegrationProvider.EMAIL_SMTP_IMAP);
                if (!MailAccountPolicy.graph(c.settings())) continue;
                String key = Hashing.sha256(c.setting("mailbox").toLowerCase(Locale.ROOT));
                threads.bind(c, key);
                var anchor = threads.undiscovered(c);
                var due = threads.due(c, key);
                if (anchor.isEmpty() && due.isEmpty()) continue;
                String token = graph.token(c);
                graph.verifyMailbox(c, token);
                if (anchor.isPresent()) {
                    discover(c, key, token, anchor.get());
                    threads.bind(c, key);
                }
                var selected = threads.due(c, key);
                if (selected.isPresent()) sync(c, key, token, selected.get());
                retryAfter.remove(id);
            } catch (Exception e) {
                retryAfter.put(id, java.time.Instant.now().plusSeconds(120));
                log.warn("Graph conversation sync failed for mailbox {}: {}", id, e instanceof ProviderHttpClient.ProviderFailure ? e.getMessage() : e.getClass().getSimpleName());
            }
        }
    }

    private void discover(Config c, String key, String token, GraphThreadRepository.Anchor anchor) {
        try {
            var page = graph.get(token, GraphThreadPolicy.search("internetMessageId", anchor.internetId()), PREFER);
            if (!page.path("value").isArray()) throw new IllegalStateException("Invalid Graph search response");
            // Existing V1.6/V1.7 jobs contain the immutable-ID hash, not the raw provider ID.
            // Verify the exact hash before linking; never trust a duplicate internetMessageId alone.
            for (var entry : page.path("value")) {
                String id = entry.path("id").asText("");
                if (!anchor.external().equals("graph:" + Hashing.sha256(key + ":" + id))) continue;
                var message = graph.get(token, GraphMailPolicy.messageUri(id, true), PREFER);
                if (message.path("isDraft").asBoolean(false)) continue;
                String conversation = GraphThreadPolicy.conversation(message.path("conversationId").asText(""));
                threads.discovered(c, anchor, key, conversation);
                return;
            }
            threads.postpone(c, anchor);
        } catch (Exception e) {
            threads.postpone(c, anchor);
            log.warn("Graph history anchor discovery delayed for mailbox {} ({})", c.id(), e instanceof ProviderHttpClient.ProviderFailure ? e.getMessage() : e.getClass().getSimpleName());
        }
    }

    private void sync(Config c, String key, String token, GraphThreadRepository.Thread t) {
        try {
            URI url = t.cursor() == null ? GraphThreadPolicy.search("conversationId", t.conversation()) : GraphThreadPolicy.next(t.cursor());
            var page = graph.get(token, url, PREFER);
            if (!page.path("value").isArray()) throw new IllegalStateException("Invalid Graph conversation response");
            String next = page.path("@odata.nextLink").asText("");
            if (next.isBlank()) next = null;
            else GraphThreadPolicy.next(next);
            for (var entry : page.path("value")) {
                String id = entry.path("id").asText("");
                GraphMailPolicy.messageUri(id, false);
                if (threads.seen(t.id(), Hashing.sha256(key + ":" + id))) continue;
                JsonNode message;
                boolean preview = false;
                try {
                    message = graph.get(token, GraphMailPolicy.messageUri(id, false), PREFER + ", outlook.body-content-type=\"text\"");
                } catch (ProviderHttpClient.ProviderFailure e) {
                    if ("PROVIDER_HTTP_404".equals(e.getMessage())) continue;
                    if (!"PROVIDER_RESPONSE_TOO_LARGE".equals(e.getMessage())) throw e;
                    try {
                        message = graph.get(token, GraphMailPolicy.messageUri(id, true), PREFER);
                        preview = true;
                    } catch (ProviderHttpClient.ProviderFailure ex) {
                        if ("PROVIDER_HTTP_404".equals(ex.getMessage())) continue;
                        throw ex;
                    }
                }
                if (message.path("isDraft").asBoolean(false) || !t.conversation().equals(message.path("conversationId").asText("")))
                    continue;
                threads.record(c, t, GraphThreadMessage.read(key, id, message, preview), trustInternal);
            }
            threads.finish(t, next);
        } catch (Exception e) {
            String code = e instanceof ProviderHttpClient.ProviderFailure ? e.getMessage() : "GRAPH_THREAD_SYNC_FAILED";
            if (t.cursor() != null && Set.of("PROVIDER_HTTP_400", "PROVIDER_HTTP_410").contains(code)) threads.reset(t);
            else threads.postpone(t);
            log.warn("Graph conversation sync delayed for mailbox {}: {}", c.id(), code);
        }
    }
}
