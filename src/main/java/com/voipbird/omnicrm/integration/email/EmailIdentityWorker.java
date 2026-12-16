package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.integration.alisons.AliSonsClient;
import com.voipbird.omnicrm.integration.alisons.AliSonsClient.EmailResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * A provider lookup can improve routing, but must never be required to import mail.
 */
@Component
public class EmailIdentityWorker {
    private static final Logger log = LoggerFactory.getLogger(EmailIdentityWorker.class);
    private final AliSonsClient aliSons;
    private final EmailIdentityService service;

    public EmailIdentityWorker(AliSonsClient aliSons, EmailIdentityService service) {
        this.aliSons = aliSons;
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${app.email.identity-poll-ms:2000}")
    public void poll() {
        service.claim().ifPresent(c -> {
            EmailResult identity = null;
            try {
                if (aliSons.emailLookupAvailable()) {
                    identity = aliSons.lookupEmail(c.event().email());
                }
            } catch (RuntimeException e) {
                // No remote error payload or personal data in logs.
                log.warn("Email lookup unavailable; importing without classification (errorType={})", e.getClass().getSimpleName());
            }
            try {
                if (identity == null || (identity.classification() == null &&
                        (identity.phone() == null || identity.phone().isBlank()))) {
                    service.completeWithoutIdentity(c);
                } else {
                    try {
                        service.complete(c, identity);
                    } catch (RuntimeException e) {
                        // A malformed identity or failed resolved import must not hold mail hostage.
                        // complete() is transactional; fallback rechecks the original lease.
                        log.warn("Resolved email import failed; trying unclassified import (errorType={})", e.getClass().getSimpleName());
                        service.completeWithoutIdentity(c);
                    }
                }
            } catch (RuntimeException e) {
                // The transactional import has rolled back. The lease remains recoverable.
                log.warn("Email ticket import failed; retrying (errorType={})", e.getClass().getSimpleName());
                service.retry(c);
            }
        });
    }
}
