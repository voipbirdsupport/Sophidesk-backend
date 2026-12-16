package com.voipbird.omnicrm.integration.alisons;

import com.voipbird.omnicrm.enums.CustomerType;

import java.util.Optional;

public interface AliSonsClient {
    default boolean available() {
        return true;
    }

    ClassificationResult lookup(String e164Phone);

    default boolean emailLookupAvailable() {
        return false;
    }

    default Optional<String> lookupPhoneByEmail(String email) {
        throw new UnsupportedOperationException("Email lookup not configured");
    }

    default EmailResult lookupEmail(String email) {
        return new EmailResult(lookupPhoneByEmail(email).orElse(null), null);
    }

    record ClassificationResult(CustomerType type, String externalId, String name, String ownerExtension) {
        public ClassificationResult(CustomerType type, String externalId, String name) {
            this(type, externalId, name, null);
        }
    }

    // A null classification requests a subsequent phone lookup. No-match is an explicit classification.
    record EmailResult(String phone, ClassificationResult classification) {
    }
}
