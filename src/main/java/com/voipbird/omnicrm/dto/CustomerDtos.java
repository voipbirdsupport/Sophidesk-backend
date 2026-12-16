package com.voipbird.omnicrm.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class CustomerDtos {
    private CustomerDtos() {
    }

    public record RelatedTicket(java.util.UUID id, String subject, com.voipbird.omnicrm.enums.TicketStatus status,
                                com.voipbird.omnicrm.enums.Channel channel, java.time.Instant createdAt) {
    }

    public record Update(@Size(max = 250) String name, @Email @Size(max = 254) String email,
                         @Size(max = 40) String phone1, @Size(max = 40) String phone2,
                         @Size(max = 40) String whatsapp1, @Size(max = 40) String whatsapp2,
                         java.util.UUID profileId, @NotNull @PositiveOrZero Long version) {
        @Override
        public String toString() {
            return "CustomerUpdate[redacted]";
        }
    }
}
