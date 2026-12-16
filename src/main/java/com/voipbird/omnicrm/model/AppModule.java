package com.voipbird.omnicrm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "app_modules")
@Getter
@Setter
public class AppModule extends BaseEntity {
    @Column(nullable = false, unique = true, length = 50, updatable = false)
    private String code;
    @Column(nullable = false, length = 100)
    private String name;
    @Column(length = 500)
    private String description;
    @Column(nullable = false)
    private boolean systemModule;
    @Column(nullable = false)
    private boolean active = true;
}
