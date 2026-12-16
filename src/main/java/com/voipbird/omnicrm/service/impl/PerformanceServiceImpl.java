package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.PerformanceDtos.AgentRow;
import com.voipbird.omnicrm.dto.PerformanceDtos.Metrics;
import com.voipbird.omnicrm.dto.PerformanceDtos.Report;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.repository.PerformanceRepository;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.security.TicketAccess;
import com.voipbird.omnicrm.service.PerformanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PerformanceServiceImpl implements PerformanceService {
    private static final ZoneId DUBAI = ZoneId.of("Asia/Dubai");
    private final PerformanceRepository repository;
    private final TicketAccess access;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:READ')")
    public Report report(LocalDate from, LocalDate to, UUID departmentId, UUID agentId) {
        var actor = CurrentUser.require();
        boolean admin = CurrentUser.isSuperAdmin(actor);
        if (!admin && agentId != null && !agentId.equals(actor.id())) throw ApiException.forbidden();
        if (departmentId != null) access.department(departmentId);
        Instant now = clock.instant();
        LocalDate today = now.atZone(DUBAI).toLocalDate();
        from = from == null ? today : from;
        to = to == null ? today : to;
        if (from.isAfter(to) || from.isAfter(today) || ChronoUnit.DAYS.between(from, to) > 365 || to.isAfter(today))
            throw ApiException.bad("Choose a date range of at most 366 days ending today or earlier (GST)");
        Instant start = from.atStartOfDay(DUBAI).toInstant(), end = to.plusDays(1).atStartOfDay(DUBAI).toInstant();
        if (end.isAfter(now)) end = now;
        UUID agent = admin ? agentId : actor.id();
        var snapshot = repository.snapshot(actor.id(), admin, departmentId, agent);
        var rows = repository.activity(actor.id(), admin, departmentId, agent, start, end);
        var total = rows.stream().map(AgentRow::metrics).reduce(Metrics.zero(), Metrics::plus);
        return new Report(from, to, end, snapshot, total, total.averageResponseSeconds(), rows);
    }
}
