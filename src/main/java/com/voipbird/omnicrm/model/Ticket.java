package com.voipbird.omnicrm.model;

import com.voipbird.omnicrm.enums.*;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "tickets")
@Getter
@Setter
@org.hibernate.annotations.SQLRestriction("deleted_at IS NULL")
public class Ticket extends BaseEntity {
    @Column(nullable = false, length = 100, updatable = false)
    private String sourceKey;
    @Column(nullable = false, length = 200, updatable = false)
    private String externalEventId;
    @Column(nullable = false, length = 64, updatable = false)
    private String eventFingerprint;
    @Column(nullable = false, length = 250)
    private String subject;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Channel channel;
    @Column(length = 16)
    private String phone;
    @Column(length = 254)
    private String email;
    @Column(length = 250)
    private String contactHandle;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CustomerType customerType;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ClassificationState classificationState;
    @Column(length = 150)
    private String customerExternalId;
    @Column(length = 250)
    private String customerName;
    @Column(name = "customer_profile_id")
    private java.util.UUID customerProfileId;
    @Column(length = 8)
    private String customerOwnerExtension;
    private java.time.Instant deletedAt;
    @Column(name = "deleted_by")
    private java.util.UUID deletedBy;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketStatus status;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Priority priority;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_user_id")
    private AppUser assignedUser;
}
