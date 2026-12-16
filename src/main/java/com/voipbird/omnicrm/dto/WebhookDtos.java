package com.voipbird.omnicrm.dto;

import jakarta.validation.constraints.*;

import java.time.Instant;

public final class WebhookDtos {
    private WebhookDtos() {
    }

    public record Lookup(@Size(max = 80) String number) {
    }

    public record Call(@Size(max = 200) String externalCallId, @NotBlank @Size(max = 30) String callType,
                       @Size(max = 80) String number,
                       @Size(max = 20) String agent, @Size(max = 20) String queueExtension,
                       @NotNull @Positive Long startTimeMillis, @NotNull @Positive Long endTimeMillis,
                       @NotBlank @Pattern(regexp = "[0-9]{1,5}:[0-5][0-9]:[0-5][0-9]") String duration,
                       @Size(max = 1000) String recordingRef) {
        @Override
        public String toString() {
            return "Call[redacted]";
        }
    }

    public record Message(@NotBlank @Size(max = 200) String externalEventId, @NotBlank @Size(max = 250) String subject,
                          @Size(max = 40) String phone, @Email @Size(max = 254) String email,
                          @Size(max = 250) String contactHandle,
                          @NotBlank @Size(max = 80) String eventType, @Size(max = 250) String fromAddress,
                          @Size(max = 250) String toAddress,
                          @Size(max = 16000) String messageBody, @NotNull Instant occurredAt) {
        @Override
        public String toString() {
            return "Message[redacted]";
        }
    }
}
