package com.voipbird.omnicrm.model;
import jakarta.persistence.*;
import lombok.*;
@Entity @Table(name="departments") @Getter @Setter
public class Department extends BaseEntity {
    @Column(nullable=false,unique=true,length=50,updatable=false) private String code;
    @Column(nullable=false,length=120) private String name;
    @Column(length=500) private String description;
    @Column(nullable=false) private boolean active=true;
}
