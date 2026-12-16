package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.enums.Channel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CallTaskPolicyTest {
    @Test
    void ownerUnansweredIsCompletedHistory() {
        assertEquals("COMPLETED", CallTaskPolicy.status(Channel.CALL, "OUTBOUND_UNANSWERED", "720", "720", true));
    }

    @Test
    void anotherAgentUnansweredIsOpen() {
        assertEquals("OPEN", CallTaskPolicy.status(Channel.CALL, "OUTBOUND_UNANSWERED", "100", "720", true));
    }

    @Test
    void missingOwnerIsNotAnOwnerMatch() {
        assertEquals("OPEN", CallTaskPolicy.status(Channel.CALL, "OUTBOUND_UNANSWERED", "720", null, true));
    }

    @Test
    void noEligibleAgentCannotClaimOwnership() {
        assertEquals("OPEN", CallTaskPolicy.status(Channel.CALL, "OUTBOUND_UNANSWERED", "720", "720", false));
    }

    @Test
    void missingExtensionsNeverMatch() {
        assertEquals("OPEN", CallTaskPolicy.status(Channel.CALL, "OUTBOUND_UNANSWERED", null, null, true));
    }

    @Test
    void answeredCallsAndMissedCallsRemainDistinct() {
        assertEquals("COMPLETED", CallTaskPolicy.status(Channel.CALL, "INBOUND_ANSWERED", "720", null, true));
        assertEquals("COMPLETED", CallTaskPolicy.status(Channel.CALL, "OUTBOUND_ANSWERED", "100", "720", true));
        assertEquals("OPEN", CallTaskPolicy.status(Channel.CALL, "INBOUND_MISSED", "720", "720", true));
    }

    @Test
    void nonCallEventsAreUnchanged() {
        assertEquals("OPEN", CallTaskPolicy.status(Channel.EMAIL, "EMAIL_INBOUND", null, null, false));
    }
}
