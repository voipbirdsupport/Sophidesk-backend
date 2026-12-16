package com.voipbird.omnicrm.security.jwt;

import com.voipbird.omnicrm.config.SecurityProperties;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtServiceTest {
    @Test
    void createsValidAccessTokenAndRejectsExpiredToken() {
        byte[] key = new byte[64];
        new java.security.SecureRandom().nextBytes(key);
        var p = new SecurityProperties(Base64.getEncoder().encodeToString(key), "test-issuer", 15, 14, List.of("http://localhost:5173"));
        var start = Instant.parse("2026-12-14T00:00:00Z");
        var jwt = new JwtService(p, Clock.fixed(start, ZoneOffset.UTC));
        UUID user = UUID.randomUUID(), session = UUID.randomUUID();
        String raw = jwt.generate(user, session, 3);
        assertEquals(new JwtService.AccessClaims(user, session, 3), jwt.parse(raw));
        var expired = new JwtService(p, Clock.fixed(start.plusSeconds(901), ZoneOffset.UTC));
        assertThrows(JwtException.class, () -> expired.parse(raw));
    }
}
