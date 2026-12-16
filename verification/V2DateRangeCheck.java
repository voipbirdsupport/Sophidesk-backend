import com.voipbird.omnicrm.util.OperationalDateRange;

import java.time.*;

class V2DateRangeCheck {
    public static void main(String[] a) {
        var clock = Clock.fixed(Instant.parse("2026-12-15T20:00:00Z"), ZoneOffset.UTC);
        var today = OperationalDateRange.resolve(null, null, null, clock);
        if (!today.start().equals(Instant.parse("2026-12-15T20:00:00Z")) || !today.end().equals(Instant.parse("2026-12-16T20:00:00Z")))
            throw new AssertionError("Dubai day");
        var range = OperationalDateRange.resolve("2026-12-10", "2026-12-15", null, clock);
        if (!range.start().equals(Instant.parse("2026-12-09T20:00:00Z")) || !range.end().equals(Instant.parse("2026-12-15T20:00:00Z")))
            throw new AssertionError("Inclusive range");
        if (!OperationalDateRange.resolve(null, null, "all", clock).all()) throw new AssertionError("All dates");
        try {
            OperationalDateRange.resolve("2026-12-16", "2026-12-15", null, clock);
            throw new AssertionError("Reversed dates");
        } catch (IllegalArgumentException expected) {
        }
        System.out.println("UAE date range: 4 checks passed");
    }
}
