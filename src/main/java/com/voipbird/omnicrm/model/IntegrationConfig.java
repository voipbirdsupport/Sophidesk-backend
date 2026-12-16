package com.voipbird.omnicrm.model;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.HashMap;
import java.util.Map;

@Entity
@Table(name = "integration_configs")
@Getter
@Setter
public class IntegrationConfig extends BaseEntity {
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40, updatable = false)
    private IntegrationProvider provider;
    @Column(nullable = false, length = 120)
    private String name;
    @Column(nullable = false)
    private boolean active;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department department;
    @Column(length = 64)
    private String webhookKeyHash;
    @ElementCollection
    @CollectionTable(name = "integration_public_settings", joinColumns = @JoinColumn(name = "integration_id"))
    @MapKeyColumn(name = "key_name", length = 64)
    @Column(name = "setting_value", columnDefinition = "text", nullable = false)
    private Map<String, String> settings = new HashMap<>();
    @ElementCollection
    @CollectionTable(name = "integration_credentials", joinColumns = @JoinColumn(name = "integration_id"))
    @MapKeyColumn(name = "key_name", length = 64)
    @Column(name = "ciphertext", columnDefinition = "text", nullable = false)
    private Map<String, String> credentials = new HashMap<>();
}
