package com.voipbird.omnicrm.model;

import com.voipbird.omnicrm.enums.Channel;

import java.time.Instant;
import java.util.UUID;

// The source key and department must come from a trusted service, never an external payload.
public record IncomingCommunication(String sourceKey, String externalEventId, UUID departmentId, Channel channel,
                                    String subject,
                                    String phone, String email, String contactHandle, String eventType,
                                    String fromAddress, String toAddress, String messageBody,
                                    String agentExtension, Long durationSeconds, String recordingRef,
                                    Instant occurredAt, Instant callEndedAt) {
    public IncomingCommunication(String sourceKey, String externalEventId, UUID departmentId, Channel channel, String subject,
                                 String phone, String email, String contactHandle, String eventType, String fromAddress, String toAddress, String messageBody,
                                 String agentExtension, Long durationSeconds, String recordingRef, Instant occurredAt) {
        this(sourceKey, externalEventId, departmentId, channel, subject, phone, email, contactHandle, eventType, fromAddress, toAddress, messageBody, agentExtension, durationSeconds, recordingRef, occurredAt, null);
    }

    @Override
    public String toString() {
        return "IncomingCommunication[redacted]";
    }
}
