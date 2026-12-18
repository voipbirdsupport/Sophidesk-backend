package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.SalesOpportunity;
import java.util.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface SalesOpportunityRepository extends JpaRepository<SalesOpportunity,UUID>, JpaSpecificationExecutor<SalesOpportunity> {
    @Query("select o.ticket.id from SalesOpportunity o where o.id=:id") Optional<UUID> findTicketId(@Param("id") UUID id);
    Optional<SalesOpportunity> findByTicket_Id(UUID ticketId);
    Page<SalesOpportunity> findByTicket_Department_IdIn(Set<UUID> departmentIds,Pageable pageable);
}
