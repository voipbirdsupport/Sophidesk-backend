package com.voipbird.omnicrm.util;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class OperationalDateRangeTest {
    @Test
    void dubaiMidnightAndInclusiveEnd() {
        var clock = Clock.fixed(Instant.parse("2026-12-15T20:00:00Z"), ZoneOffset.UTC);
        var today = OperationalDateRange.resolve(null, null, null, clock);
        assertEquals(Instant.parse("2026-12-15T20:00:00Z"), today.start());
        assertEquals(Instant.parse("2026-12-16T20:00:00Z"), today.end());
        var range = OperationalDateRange.resolve("2026-12-10", "2026-12-15", null, clock);
        assertEquals(Instant.parse("2026-12-09T20:00:00Z"), range.start());
        assertEquals(Instant.parse("2026-12-15T20:00:00Z"), range.end());
        assertTrue(OperationalDateRange.resolve(null, null, "all", clock).all());
        assertThrows(IllegalArgumentException.class, () -> OperationalDateRange.resolve("2026-12-16", "2026-12-15", null, clock));
    }
}
