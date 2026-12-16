package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.AuditView;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.service.AuditQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditQueryServiceImpl implements AuditQueryService {
    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public PageResponse<AuditView> list(int page, int size) {
        var args = new java.util.ArrayList<Object>();
        String where = " WHERE true" + com.voipbird.omnicrm.util.OperationalDates.positional("occurred_at", args);
        long total = jdbc.queryForObject("select count(*) from audit_events" + where, Long.class, args.toArray());
        args.add(size);
        args.add((long) page * size);
        var records = jdbc.query("select id,actor_id,action,entity_type,entity_id,occurred_at from audit_events" + where + " order by occurred_at desc,id desc limit ? offset ?", (r, n) -> new AuditView(r.getObject("id", UUID.class), r.getObject("actor_id", UUID.class), r.getString("action"), r.getString("entity_type"), r.getObject("entity_id", UUID.class), r.getObject("occurred_at", OffsetDateTime.class).toInstant()), args.toArray());
        return new PageResponse<>(records, page, size, total, (int) Math.min(Integer.MAX_VALUE, (total + size - 1) / size));
    }
}
