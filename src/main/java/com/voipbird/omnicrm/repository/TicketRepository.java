package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.model.Ticket;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface TicketRepository extends JpaRepository<Ticket, UUID>, JpaSpecificationExecutor<Ticket> {
    Page<Ticket> findByDepartment_IdIn(Set<UUID> departmentIds, Pageable pageable);

    Optional<Ticket> findFirstByDepartment_IdAndPhoneAndCustomerNameIsNotNullAndCustomerExternalIdIsNotNullOrderByUpdatedAtDesc(UUID departmentId, String phone);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Ticket t where t.id=:id")
    Optional<Ticket> lockById(@Param("id") UUID id);
}
