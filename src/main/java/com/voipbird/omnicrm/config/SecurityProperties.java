package com.voipbird.omnicrm.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

@Validated
@ConfigurationProperties("app.security")
public record SecurityProperties(@NotBlank String jwtSecret, @NotBlank String issuer,
                                 @Min(1) @Max(30) int accessMinutes, @Min(1) @Max(30) int refreshDays,
                                 @NotEmpty List<@NotBlank String> corsOrigins) {
    @Override
    public String toString() {
        return "SecurityProperties[issuer=" + issuer + "]";
    }
}
