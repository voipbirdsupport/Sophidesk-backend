package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.dto.PerformanceDtos.Metrics;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PerformanceMetricsTest {
    @Test
    void noResponsesHaveNoAverage() {
        assertNull(Metrics.zero().averageResponseSeconds());
    }

    @Test
    void aggregateAverageIsWeighted() {
        var one = new Metrics(1, 0, 1, 0, 0, 1, 1, 1, 60, 1, 1);
        var three = new Metrics(3, 0, 3, 0, 0, 3, 3, 3, 540, 3, 0);
        var all = one.plus(three);
        assertEquals(150.0, all.averageResponseSeconds().doubleValue());
        assertEquals(4L, all.ticketsClosed());
        assertEquals(1L, all.leadsClosed());
    }
}
