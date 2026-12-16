package com.voipbird.omnicrm.service;

import java.util.UUID;

public interface AuditService {
    void record(String action, String entityType, UUID entityId);

    void recordAs(UUID actor, String action, String entityType, UUID entityId);
}
