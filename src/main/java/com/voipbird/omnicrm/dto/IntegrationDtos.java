package com.voipbird.omnicrm.dto;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class IntegrationDtos {
    private IntegrationDtos() {
    }

    public record Create(@NotNull IntegrationProvider provider, @NotBlank @Size(max = 120) String name,
                         UUID departmentId,
                         @NotNull @Size(max = 30) Map<@NotBlank @Size(max = 64) String, @NotBlank @Size(max = 2000) String> settings,
                         @NotNull @Size(max = 20) Map<@NotBlank @Size(max = 64) String, @NotBlank @Size(max = 8192) String> credentials) {
        @Override
        public String toString() {
            return "IntegrationCreate[redacted]";
        }
    }

    public record Update(@NotBlank @Size(max = 120) String name, UUID departmentId, @NotNull Boolean active,
                         @NotNull @Size(max = 30) Map<@NotBlank @Size(max = 64) String, @NotBlank @Size(max = 2000) String> settings,
                         @NotNull @Size(max = 20) Map<@NotBlank @Size(max = 64) String, @NotBlank @Size(max = 8192) String> credentials,
                         @NotNull @Size(max = 20) Set<@NotBlank @Size(max = 64) String> removeCredentials,
                         @NotNull @PositiveOrZero Long version) {
        @Override
        public String toString() {
            return "IntegrationUpdate[redacted]";
        }
    }

    public record View(UUID id, IntegrationProvider provider, String name, boolean active, UUID departmentId,
                       Map<String, String> settings, Set<String> configuredCredentialKeys, boolean webhookKeyConfigured,
                       long version) {
    }

    public record Created(View integration, String webhookKey) {
        @Override
        public String toString() {
            return "IntegrationCreated[redacted]";
        }
    }

    public record Rotate(@NotNull @PositiveOrZero Long version) {
    }

    public record Rotated(UUID integrationId, String webhookKey, long version) {
        @Override
        public String toString() {
            return "WebhookKey[redacted]";
        }
    }
}
