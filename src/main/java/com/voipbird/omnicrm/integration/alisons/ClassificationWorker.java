package com.voipbird.omnicrm.integration.alisons;

import com.voipbird.omnicrm.service.impl.ClassificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ClassificationWorker {
    private static final Logger log = LoggerFactory.getLogger(ClassificationWorker.class);
    private final ObjectProvider<AliSonsClient> clients;
    private final ClassificationService service;

    public ClassificationWorker(ObjectProvider<AliSonsClient> clients, ClassificationService service) {
        this.clients = clients;
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${app.classification.poll-ms:2000}")
    public void poll() {
        var client = clients.getIfAvailable();
        if (client == null) return;
        boolean emailLookup;
        try {
            if (!client.available()) return;
            emailLookup = client.emailLookupAvailable();
        } catch (RuntimeException e) {
            log.warn("A&S configuration unavailable: {}", e.getClass().getSimpleName());
            return;
        }
        var claim = service.claim(emailLookup);
        if (claim.isEmpty()) return;
        var c = claim.get();
        if (c.phone() != null && c.attempts() > 8) {
            service.fail(c);
            return;
        }
        try {
            if (c.phone() != null) {
                service.complete(c, client.lookup(c.phone()), null);
            } else {
                var result = client.lookupEmail(c.email());
                if (result == null) throw new IllegalArgumentException("Missing email lookup response");
                String phone = com.voipbird.omnicrm.util.PhoneNormalizer.normalize(result.phone());
                var classification = result.classification();
                if (classification == null) {
                    if (phone == null) throw new IllegalArgumentException("Missing resolved phone");
                    classification = client.lookup(phone);
                }
                service.complete(c, classification, phone);
            }
        } catch (RuntimeException e) {
            log.warn("A&S classification failed: ticket={} attempt={} errorType={}", c.ticketId(), c.attempts(), e.getClass().getSimpleName());
            service.fail(c);
        }
    }
}
