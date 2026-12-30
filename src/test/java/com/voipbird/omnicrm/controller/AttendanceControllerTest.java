package com.voipbird.omnicrm.controller;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static com.voipbird.omnicrm.controller.AttendanceController.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AttendanceControllerTest {
    private final Instant start = Instant.parse("2026-12-29T05:00:00Z");

    @Test
    void subtractsMultipleBreaksAndCountsAnOpenBreakAtClockOut() {
        var shift = shift(start.plusSeconds(7200));
        var report = summarize(shift, List.of(event(Action.CLOCK_IN, 0), event(Action.BREAK, 1800),
            event(Action.RESUME, 2400), event(Action.BREAK, 6600), event(Action.CLOCK_OUT, 7200)),
            start.plusSeconds(10800));
        assertEquals(1200, report.breakSeconds());
        assertEquals(6000, report.workedSeconds());
    }

    @Test
    void workedTimeStopsIncreasingDuringAnOpenBreak() {
        var report = summarize(shift(null), List.of(event(Action.CLOCK_IN, 0), event(Action.BREAK, 900)),
            start.plusSeconds(1200));
        assertEquals(300, report.breakSeconds());
        assertEquals(900, report.workedSeconds());
    }

    @Test
    void capsBreakTimeAtEffectiveClockOut() {
        var report = summarize(shift(start.plusSeconds(3600)), List.of(event(Action.CLOCK_IN, 0),
            event(Action.BREAK, 3300), event(Action.RESUME, 4500)), start.plusSeconds(10800));
        assertEquals(300, report.breakSeconds());
        assertEquals(3300, report.workedSeconds());
    }

    private Shift shift(Instant endedAt) {
        return new Shift(UUID.randomUUID(), UUID.randomUUID(), "Test employee", start, endedAt, LocalTime.of(9,0), LocalTime.of(18,0));
    }

    private Event event(Action action, long afterSeconds) {
        return new Event(action, start.plusSeconds(afterSeconds), 0, 0, 10);
    }
}
