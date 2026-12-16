package com.voipbird.omnicrm.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "role_module_grants", uniqueConstraints = @UniqueConstraint(columnNames = {"role_id", "module_id"}))
@Getter
@Setter
public class RoleGrant extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "role_id", nullable = false)
    private AppRole role;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "module_id", nullable = false)
    private AppModule module;
    @Column(nullable = false)
    private boolean canRead;
    @Column(nullable = false)
    private boolean canCreate;
    @Column(nullable = false)
    private boolean canUpdate;
    @Column(nullable = false)
    private boolean canDelete;
}
