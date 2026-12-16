package com.voipbird.omnicrm.integration.email;

/**
 * Conservative ASCII Message-ID subset, never propagate untrusted control characters or arbitrary headers.
 */
public final class EmailThreadId {
    private EmailThreadId() {
    }

    public static String safe(String id) {
        if (id == null || id.length() > 512 || !id.matches("<[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9.-]+>"))
            return null;
        return id;
    }
}
