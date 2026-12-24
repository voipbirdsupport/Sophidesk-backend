package com.voipbird.omnicrm.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EncryptedLoginRequest(@NotBlank @Size(max=4096) String encryptedPayload) {
    @Override public String toString() { return "EncryptedLoginRequest[redacted]"; }
}
