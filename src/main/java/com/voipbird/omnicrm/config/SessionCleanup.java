package com.voipbird.omnicrm.config;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SessionCleanup {
    private final JdbcTemplate jdbc;

    @Scheduled(fixedDelay = 3600000)
    public void purgeExpired() {
        // Never remove refresh-token replay history while its session could still be used.
        jdbc.update("""
                delete from auth_sessions where id in (select id from auth_sessions where expires_at<now()-interval '7 days' order by expires_at limit 500 for update skip locked)
                """);
    }
}
