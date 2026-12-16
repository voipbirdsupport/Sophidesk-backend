package com.voipbird.omnicrm.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "app_users")
@Getter
@Setter
public class AppUser extends BaseEntity {
    @Column(nullable = false, unique = true, length = 80, updatable = false)
    private String username;
    @Column(nullable = false, unique = true, length = 254)
    private String email;
    @Column(nullable = false, length = 150)
    private String displayName;
    @Column(nullable = false, length = 100)
    private String passwordHash;
    @Column(unique = true, length = 8)
    private String extension;
    @Column(nullable = false)
    private boolean active = true;
    @Column(nullable = false)
    private boolean systemAdmin;
    @Column(nullable = false)
    private long tokenVersion;
    private Instant deletedAt;
    @ManyToMany
    @JoinTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"), inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<AppRole> roles = new HashSet<>();
    @ManyToMany
    @JoinTable(name = "user_departments", joinColumns = @JoinColumn(name = "user_id"), inverseJoinColumns = @JoinColumn(name = "department_id"))
    private Set<Department> departments = new HashSet<>();
}
