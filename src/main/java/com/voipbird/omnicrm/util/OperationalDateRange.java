package com.voipbird.omnicrm.util;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Inclusive UAE calendar dates, exclusive next-day boundary.
 */
public record OperationalDateRange(Instant start, Instant end) {
    public static final ZoneId UAE = ZoneId.of("Asia/Dubai");

    public static OperationalDateRange resolve(String from, String to, String range, Clock clock) {
        if ("all".equals(range)) {
            if (from != null || to != null) throw new IllegalArgumentException("Choose all dates or a date range");
            return new OperationalDateRange(null, null);
        }
        if (range != null && !range.equals("today")) throw new IllegalArgumentException("Invalid date range");
        LocalDate today = LocalDate.now(clock.withZone(UAE));
        LocalDate first = from == null ? today : LocalDate.parse(from);
        LocalDate last = to == null ? first : LocalDate.parse(to);
        if (last.isBefore(first) || first.getYear() < 1900 || last.getYear() > 9998)
            throw new IllegalArgumentException("Invalid date range");
        return new OperationalDateRange(first.atStartOfDay(UAE).toInstant(), last.plusDays(1).atStartOfDay(UAE).toInstant());
    }

    public boolean all() {
        return start == null;
    }
}
