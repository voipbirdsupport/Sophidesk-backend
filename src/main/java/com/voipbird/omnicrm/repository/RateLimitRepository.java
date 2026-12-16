package com.voipbird.omnicrm.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class RateLimitRepository {
    private final JdbcTemplate jdbc;

    public int hit(String bucket) {
        return jdbc.queryForObject("""
                INSERT INTO auth_rate_limits(bucket,window_start,hits) VALUES (?,date_trunc('minute',now()),1)
                ON CONFLICT(bucket,window_start) DO UPDATE SET hits=auth_rate_limits.hits+1 RETURNING hits
                """, Integer.class, bucket);
    }

    public void cleanup() {
        jdbc.update("delete from auth_rate_limits where window_start<now()-interval '1 day'");
    }
}
