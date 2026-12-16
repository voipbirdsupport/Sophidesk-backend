package com.voipbird.omnicrm.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class IdentityDtos {
    private IdentityDtos() {
    }

    public record CatalogCreate(@NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{1,49}") String code,
                                @NotBlank @Size(max = 100) String name, @Size(max = 500) String description) {
    }

    public record CatalogUpdate(@NotBlank @Size(max = 100) String name, @Size(max = 500) String description,
                                @NotNull Boolean active, @NotNull @PositiveOrZero Long version) {
    }

    public record CatalogView(UUID id, String code, String name, String description, boolean active,
                              boolean systemModule, long version) {
    }

    public record GrantRequest(@NotNull UUID moduleId, boolean read, boolean create, boolean update, boolean delete) {
    }

    public record GrantView(UUID moduleId, String moduleCode, boolean read, boolean create, boolean update,
                            boolean delete) {
    }

    public record RoleCreate(@NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{1,49}") String code,
                             @NotBlank @Size(max = 100) String name, @Size(max = 500) String description,
                             @NotNull @Size(max = 100) List<@NotNull @Valid GrantRequest> grants) {
    }

    public record RoleUpdate(@NotBlank @Size(max = 100) String name, @Size(max = 500) String description,
                             @NotNull Boolean active,
                             @NotNull @Size(max = 100) List<@NotNull @Valid GrantRequest> grants,
                             @NotNull @PositiveOrZero Long version) {
    }

    public record RoleView(UUID id, String code, String name, String description, boolean active,
                           List<GrantView> grants, long version) {
    }

    public record UserCreate(@NotBlank @Pattern(regexp = "[a-zA-Z0-9][a-zA-Z0-9._-]{2,79}") String username,
                             @NotBlank @Email @Size(max = 254) String email,
                             @NotBlank @Size(max = 150) String displayName,
                             @NotBlank @Size(min = 12, max = 72) String password,
                             @Pattern(regexp = "[0-9]{3,8}") String extension,
                             @NotNull @Size(max = 50) Set<@NotNull UUID> roleIds,
                             @NotNull @Size(max = 100) Set<@NotNull UUID> departmentIds) {
        @Override
        public String toString() {
            return "UserCreate[redacted]";
        }
    }

    public record UserUpdate(@NotBlank @Email @Size(max = 254) String email,
                             @NotBlank @Size(max = 150) String displayName,
                             @Pattern(regexp = "[0-9]{3,8}") String extension, @NotNull Boolean active,
                             @NotNull @Size(max = 50) Set<@NotNull UUID> roleIds,
                             @NotNull @Size(max = 100) Set<@NotNull UUID> departmentIds,
                             @NotNull @PositiveOrZero Long version) {
    }

    public record UserView(UUID id, String username, String email, String displayName, String extension, boolean active,
                           boolean systemAdmin, Set<UUID> roleIds, Set<UUID> departmentIds, Instant createdAt,
                           long version) {
    }

    public record PasswordReset(@NotBlank @Size(min = 12, max = 72) String password) {
        @Override
        public String toString() {
            return "PasswordReset[redacted]";
        }
    }
}
