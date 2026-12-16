package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.model.TicketTask;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface TicketTaskRepository extends JpaRepository<TicketTask, UUID>, JpaSpecificationExecutor<TicketTask> {
    Page<TicketTask> findByTicket_Id(UUID ticketId, Pageable pageable);

    Page<TicketTask> findByTicket_IdAndStatusIn(UUID ticketId, Collection<com.voipbird.omnicrm.enums.TaskStatus> statuses, Pageable pageable);

    boolean existsByTicket_IdAndAssignedUser_IdAndStatusNot(UUID ticketId, UUID userId, com.voipbird.omnicrm.enums.TaskStatus status);

    Optional<TicketTask> findByIdAndTicket_Id(UUID id, UUID ticketId);
}
