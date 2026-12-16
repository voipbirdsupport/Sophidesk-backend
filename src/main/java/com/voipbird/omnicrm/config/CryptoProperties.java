package com.voipbird.omnicrm.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.crypto")
public record CryptoProperties(@NotBlank String key, @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,32}") String keyId) {
    @Override
    public String toString() {
        return "CryptoProperties[keyId=" + keyId + "]";
    }
}
