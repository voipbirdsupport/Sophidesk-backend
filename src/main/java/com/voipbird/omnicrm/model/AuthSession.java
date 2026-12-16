package com.voipbird.omnicrm.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "auth_sessions")
@Getter
@Setter
public class AuthSession extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;
    @Column(nullable = false)
    private long tokenVersion;
    @Column(nullable = false)
    private Instant expiresAt;
    private Instant revokedAt;
}
