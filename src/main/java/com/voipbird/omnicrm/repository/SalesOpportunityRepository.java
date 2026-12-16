package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.model.SalesOpportunity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface SalesOpportunityRepository extends JpaRepository<SalesOpportunity, UUID>, JpaSpecificationExecutor<SalesOpportunity> {
    @Query("select o.ticket.id from SalesOpportunity o where o.id=:id")
    Optional<UUID> findTicketId(@Param("id") UUID id);

    Optional<SalesOpportunity> findByTicket_Id(UUID ticketId);

    Page<SalesOpportunity> findByTicket_Department_IdIn(Set<UUID> departmentIds, Pageable pageable);
}
