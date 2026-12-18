package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.TicketTask;
import java.util.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface TicketTaskRepository extends JpaRepository<TicketTask,UUID>, JpaSpecificationExecutor<TicketTask> {
    Page<TicketTask> findByTicket_Id(UUID ticketId,Pageable pageable);
    Page<TicketTask> findByTicket_IdAndStatusIn(UUID ticketId,Collection<com.voipbird.omnicrm.enums.TaskStatus> statuses,Pageable pageable);
    boolean existsByTicket_IdAndAssignedUser_IdAndStatusNot(UUID ticketId,UUID userId,com.voipbird.omnicrm.enums.TaskStatus status);
    Optional<TicketTask> findByIdAndTicket_Id(UUID id,UUID ticketId);
}
