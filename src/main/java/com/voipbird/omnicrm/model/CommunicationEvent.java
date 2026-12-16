package com.voipbird.omnicrm.model;

import com.voipbird.omnicrm.enums.Channel;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "communication_events")
@Getter
@Setter
public class CommunicationEvent extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false)
    private Ticket ticket;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Channel channel;
    @Column(nullable = false, length = 80)
    private String eventType;
    @Column(length = 250)
    private String fromAddress;
    @Column(length = 250)
    private String toAddress;
    @Column(columnDefinition = "text")
    private String messageBody;
    @Column(length = 8)
    private String agentExtension;
    private Long durationSeconds;
    @Column(length = 1000)
    private String recordingRef;
    @Column(nullable = false)
    private Instant occurredAt;
    @Column(name = "agent_user_id", updatable = false)
    private java.util.UUID agentUserId;
    @Column(name = "call_ended_at", updatable = false)
    private Instant callEndedAt;
}
