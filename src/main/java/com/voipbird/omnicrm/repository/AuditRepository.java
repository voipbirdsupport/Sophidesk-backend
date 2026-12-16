package com.voipbird.omnicrm.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class AuditRepository {
    private final JdbcTemplate jdbc;

    public void insert(UUID actor, String action, String type, UUID entity) {
        jdbc.update("insert into audit_events(id,actor_id,action,entity_type,entity_id) values (?,?,?,?,?)", UUID.randomUUID(), actor, action, type, entity);
    }
}
