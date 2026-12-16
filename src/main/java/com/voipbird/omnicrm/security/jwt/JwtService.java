package com.voipbird.omnicrm.security.jwt;

import com.voipbird.omnicrm.config.SecurityProperties;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtService {
    private final SecretKey key;
    private final JwtParser parser;
    private final SecurityProperties config;
    private final Clock clock;

    public JwtService(SecurityProperties config, Clock clock) {
        this.config = config;
        this.clock = clock;
        byte[] raw = Base64.getDecoder().decode(config.jwtSecret());
        if (raw.length < 64) throw new IllegalStateException("JWT_SECRET must decode to at least 64 bytes");
        key = Keys.hmacShaKeyFor(raw);
        Arrays.fill(raw, (byte) 0);
        parser = Jwts.parser().verifyWith(key).requireIssuer(config.issuer()).require("typ", "access").clock(() -> Date.from(clock.instant())).build();
    }

    public String generate(UUID userId, UUID sessionId, long tokenVersion) {
        Instant now = clock.instant();
        return Jwts.builder().issuer(config.issuer()).subject(userId.toString()).id(UUID.randomUUID().toString())
                .issuedAt(Date.from(now)).expiration(Date.from(now.plus(Duration.ofMinutes(config.accessMinutes()))))
                .claim("typ", "access").claim("sid", sessionId.toString()).claim("ver", tokenVersion).signWith(key, Jwts.SIG.HS512).compact();
    }

    public AccessClaims parse(String token) {
        Jws<Claims> jws = parser.parseSignedClaims(token);
        Claims c = jws.getPayload();
        if (!"HS512".equals(jws.getHeader().getAlgorithm()) || c.getExpiration() == null || c.getIssuedAt() == null || c.getId() == null)
            throw new MalformedJwtException("Invalid access token claims");
        Number version = c.get("ver", Number.class);
        if (version == null || c.get("sid", String.class) == null || c.getSubject() == null)
            throw new MalformedJwtException("Missing access token claims");
        return new AccessClaims(UUID.fromString(c.getSubject()), UUID.fromString(c.get("sid", String.class)), version.longValue());
    }

    public long expiresIn() {
        return config.accessMinutes() * 60L;
    }

    public record AccessClaims(UUID userId, UUID sessionId, long tokenVersion) {
    }
}
