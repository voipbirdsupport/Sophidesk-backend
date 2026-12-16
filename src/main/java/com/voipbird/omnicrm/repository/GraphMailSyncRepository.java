package com.voipbird.omnicrm.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class GraphMailSyncRepository {
    private final JdbcTemplate jdbc;

    public Cursor initialize(UUID id, String key, String initial, Instant cutoff) {
        jdbc.update("insert into graph_mail_sync(integration_id,mailbox_key,cursor_url,not_before) values (?,?,?,?) on conflict(integration_id,mailbox_key) do nothing", id, key, initial, OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC));
        return jdbc.queryForObject("select cursor_url,not_before from graph_mail_sync where integration_id=? and mailbox_key=?", (rs, n) -> new Cursor(rs.getString(1), rs.getObject(2, OffsetDateTime.class).toInstant()), id, key);
    }

    /**
     * Compare-and-set: concurrent workers cannot move a cursor backwards.
     */
    public boolean advance(UUID id, String key, String prior, String next) {
        return jdbc.update("update graph_mail_sync set cursor_url=?,updated_at=now() where integration_id=? and mailbox_key=? and cursor_url=?", next, id, key, prior) == 1;
    }

    public record Cursor(String link, Instant cutoff) {
    }
}
