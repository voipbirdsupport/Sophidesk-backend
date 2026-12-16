package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.repository.RateLimitRepository;
import com.voipbird.omnicrm.util.Hashing;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthRateLimiter {
    private final RateLimitRepository repository;

    public void login(String ip, String username) {
        limit("login-ip", ip, 40);
        limit("login-user", username.trim().toLowerCase(Locale.ROOT), 10);
    }

    public void changePassword(UUID userId) {
        limit("pwd-change", userId.toString(), 10);
    }

    public void refresh(String ip) {
        limit("refresh-ip", ip, 120);
    }

    private void limit(String type, String value, int maximum) {
        if (repository.hit(type + ":" + Hashing.sha256(value)) > maximum)
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many requests; retry later");
    }

    @Scheduled(fixedDelay = 3600000)
    public void cleanup() {
        repository.cleanup();
    }
}
