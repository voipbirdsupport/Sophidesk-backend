package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.CommunicationEvent;
import java.util.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface CommunicationEventRepository extends JpaRepository<CommunicationEvent,UUID>, JpaSpecificationExecutor<CommunicationEvent> {
    Page<CommunicationEvent> findByTicket_Id(UUID ticketId,Pageable pageable);
}
