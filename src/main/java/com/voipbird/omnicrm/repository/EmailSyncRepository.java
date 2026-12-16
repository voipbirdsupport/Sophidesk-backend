package com.voipbird.omnicrm.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.OptionalLong;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class EmailSyncRepository {
    private final JdbcTemplate jdbc;

    public OptionalLong cursor(UUID id, String key, long validity) {
        var rows = jdbc.query("select last_uid from email_sync_state where integration_id=? and mailbox_key=? and uid_validity=?", (rs, n) -> rs.getLong(1), id, key, validity);
        return rows.isEmpty() ? OptionalLong.empty() : OptionalLong.of(rows.getFirst());
    }

    public boolean priorValidity(UUID id, String key, long validity) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from email_sync_state where integration_id=? and mailbox_key=? and uid_validity<>?)", Boolean.class, id, key, validity));
    }

    public void advance(UUID id, String key, long validity, long uid) {
        jdbc.update("""
                insert into email_sync_state(integration_id,mailbox_key,uid_validity,last_uid) values (?,?,?,?)
                on conflict(integration_id,mailbox_key,uid_validity) do update set last_uid=greatest(email_sync_state.last_uid,excluded.last_uid),updated_at=now()
                """, id, key, validity, uid);
    }
}
