package com.voipbird.omnicrm.model;

import java.util.UUID;

/**
 * Department-scoped contact master. Ticket addresses remain historical snapshots.
 */
public record CustomerProfile(UUID id, UUID departmentId, String name, String email,
                              String phone1, String phone2, String whatsapp1, String whatsapp2, long version) {
    @Override
    public String toString() {
        return "CustomerProfile[redacted]";
    }
}
