package com.voipbird.omnicrm.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {
    }

    public record Login(@NotBlank @Size(max = 80) String username, @NotBlank @Size(max = 72) String password) {
        @Override
        public String toString() {
            return "Login[redacted]";
        }
    }

    public record Refresh(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String refreshToken) {
        @Override
        public String toString() {
            return "TokenData[redacted]";
        }
    }

    public record ChangePassword(@NotBlank @Size(max = 72) String currentPassword,
                                 @NotBlank @Size(min = 12, max = 72) String newPassword) {
        @Override
        public String toString() {
            return "ChangePassword[redacted]";
        }
    }

    public record Tokens(String tokenType, String accessToken, long expiresIn, String refreshToken) {
        @Override
        public String toString() {
            return "TokenData[redacted]";
        }
    }

    public record Me(UUID id, String username, String displayName, String extension, Set<String> authorities,
                     Set<UUID> departmentIds) {
    }
}
