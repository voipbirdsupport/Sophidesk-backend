package com.voipbird.omnicrm.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PerformanceDtos {
    private PerformanceDtos() {
    }

    public record TicketCounts(long total, long open, long inProgress, long resolved, long closed, long openLeads) {
    }

    // Counts are additive; response time is weighted by observed responses, never an average of averages.
    public record Metrics(long inboundAnswered, long inboundMissed, long outboundAnswered, long outboundUnanswered,
                          long messagesSent, long trackableInbound, long followedUp, long responded,
                          long responseSecondsTotal, long ticketsClosed, long leadsClosed) {
        public static Metrics zero() {
            return new Metrics(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        public Double averageResponseSeconds() {
            return responded == 0 ? null : (double) responseSecondsTotal / responded;
        }

        public Metrics plus(Metrics x) {
            return new Metrics(inboundAnswered + x.inboundAnswered, inboundMissed + x.inboundMissed, outboundAnswered + x.outboundAnswered, outboundUnanswered + x.outboundUnanswered, messagesSent + x.messagesSent, trackableInbound + x.trackableInbound, followedUp + x.followedUp, responded + x.responded, responseSecondsTotal + x.responseSecondsTotal, ticketsClosed + x.ticketsClosed, leadsClosed + x.leadsClosed);
        }
    }

    public record AgentRow(UUID userId, String displayName, String extension, Metrics metrics,
                           Double averageResponseSeconds) {
    }

    public record Report(LocalDate from, LocalDate to, Instant observedThrough, TicketCounts tickets, Metrics metrics,
                         Double averageResponseSeconds, List<AgentRow> agents) {
    }
}
