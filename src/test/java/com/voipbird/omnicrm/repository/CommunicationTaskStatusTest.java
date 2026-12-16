package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.enums.Channel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CommunicationTaskStatusTest {
    @Test
    void answeredCallsAreCompleted() {
        assertEquals("COMPLETED", CommunicationIngestRepository.taskStatus(Channel.CALL, "INBOUND_ANSWERED"));
        assertEquals("COMPLETED", CommunicationIngestRepository.taskStatus(Channel.CALL, "OUTBOUND_ANSWERED"));
    }

    @Test
    void missedCallsAndMessagesAreOpen() {
        assertEquals("OPEN", CommunicationIngestRepository.taskStatus(Channel.CALL, "INBOUND_MISSED"));
        assertEquals("OPEN", CommunicationIngestRepository.taskStatus(Channel.CALL, "OUTBOUND_UNANSWERED"));
        assertEquals("OPEN", CommunicationIngestRepository.taskStatus(Channel.EMAIL, "EMAIL_INBOUND"));
        assertEquals("OPEN", CommunicationIngestRepository.taskStatus(Channel.WHATSAPP, "WHATSAPP_INBOUND"));
    }
}
