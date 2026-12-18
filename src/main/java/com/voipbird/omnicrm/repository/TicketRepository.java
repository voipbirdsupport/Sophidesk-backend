package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.Ticket;
import java.util.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface TicketRepository extends JpaRepository<Ticket,UUID>, JpaSpecificationExecutor<Ticket> {
    Page<Ticket> findByDepartment_IdIn(Set<UUID> departmentIds,Pageable pageable);
    Optional<Ticket> findFirstByDepartment_IdAndPhoneAndCustomerNameIsNotNullAndCustomerExternalIdIsNotNullOrderByUpdatedAtDesc(UUID departmentId,String phone);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select t from Ticket t where t.id=:id") Optional<Ticket> lockById(@Param("id") UUID id);
}
