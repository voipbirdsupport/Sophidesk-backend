package com.voipbird.omnicrm.model;

import com.voipbird.omnicrm.enums.TaskStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "ticket_tasks")
@Getter
@Setter
public class TicketTask extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false)
    private Ticket ticket;
    @Column(name = "communication_event_id", updatable = false)
    private java.util.UUID communicationEventId;
    @Column(nullable = false, length = 250)
    private String title;
    @Column(length = 4000)
    private String description;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskStatus status = TaskStatus.OPEN;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_user_id")
    private AppUser assignedUser;
    private Instant dueAt;
    private Instant remindAt;
    private Instant reminderAcknowledgedAt;
}
