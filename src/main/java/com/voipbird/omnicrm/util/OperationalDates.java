package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.exception.ApiException;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Applied only by operational list queries, never by detail, lookup or integration writes.
 */
public final class OperationalDates {
    private OperationalDates() {
    }

    public static OperationalDateRange current() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs))
            return OperationalDateRange.resolve(null, null, "all", Clock.systemUTC());
        var r = attrs.getRequest();
        try {
            return OperationalDateRange.resolve(r.getParameter("from"), r.getParameter("to"), r.getParameter("range"), Clock.systemUTC());
        } catch (java.time.DateTimeException | IllegalArgumentException e) {
            throw ApiException.bad("Invalid date range; use YYYY-MM-DD and from <= to");
        }
    }

    public static Predicate predicate(Path<?> root, String field, CriteriaBuilder cb) {
        var d = current();
        return d.all() ? cb.conjunction() : cb.and(cb.greaterThanOrEqualTo(root.<Instant>get(field), d.start()), cb.lessThan(root.<Instant>get(field), d.end()));
    }

    public static String named(String field, MapSqlParameterSource p) {
        var d = current();
        if (d.all()) return "";
        p.addValue("dateStart", OffsetDateTime.ofInstant(d.start(), ZoneOffset.UTC)).addValue("dateEnd", OffsetDateTime.ofInstant(d.end(), ZoneOffset.UTC));
        return " AND " + field + " >= :dateStart AND " + field + " < :dateEnd";
    }

    public static String positional(String field, java.util.List<Object> args) {
        var d = current();
        if (d.all()) return "";
        args.add(OffsetDateTime.ofInstant(d.start(), ZoneOffset.UTC));
        args.add(OffsetDateTime.ofInstant(d.end(), ZoneOffset.UTC));
        return " AND " + field + " >= ? AND " + field + " < ?";
    }
}
