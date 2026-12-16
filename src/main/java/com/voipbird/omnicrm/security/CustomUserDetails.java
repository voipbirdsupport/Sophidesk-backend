package com.voipbird.omnicrm.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Set;
import java.util.UUID;

public final class CustomUserDetails implements UserDetails, org.springframework.security.core.CredentialsContainer {
    private final UUID id, sessionId;
    private final String username, displayName;
    private final boolean enabled;
    private final long tokenVersion;
    private final Set<GrantedAuthority> authorities;
    private final Set<UUID> departmentIds;
    private String password;

    public CustomUserDetails(UUID id, UUID sessionId, String username, String displayName, String password, boolean enabled, long tokenVersion, Set<GrantedAuthority> authorities, Set<UUID> departmentIds) {
        this.id = id;
        this.sessionId = sessionId;
        this.username = username;
        this.displayName = displayName;
        this.password = password;
        this.enabled = enabled;
        this.tokenVersion = tokenVersion;
        this.authorities = Set.copyOf(authorities);
        this.departmentIds = Set.copyOf(departmentIds);
    }

    public UUID id() {
        return id;
    }

    public UUID sessionId() {
        return sessionId;
    }

    public long tokenVersion() {
        return tokenVersion;
    }

    public String displayName() {
        return displayName;
    }

    public Set<UUID> departmentIds() {
        return departmentIds;
    }

    public CustomUserDetails authenticated(UUID sid) {
        return new CustomUserDetails(id, sid, username, displayName, null, enabled, tokenVersion, authorities, departmentIds);
    }

    @Override
    public void eraseCredentials() {
        password = null;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public Set<GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }
}
