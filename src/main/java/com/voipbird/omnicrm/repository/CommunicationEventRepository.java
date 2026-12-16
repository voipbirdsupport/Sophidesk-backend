package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.model.CommunicationEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.UUID;

public interface CommunicationEventRepository extends JpaRepository<CommunicationEvent, UUID>, JpaSpecificationExecutor<CommunicationEvent> {
    Page<CommunicationEvent> findByTicket_Id(UUID ticketId, Pageable pageable);
}
