package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.AppUser;
import java.util.*;
import java.time.Instant;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface UserRepository extends JpaRepository<AppUser,UUID> {
    Optional<AppUser> findByUsernameAndDeletedAtIsNull(String username);
    Page<AppUser> findByDeletedAtIsNull(Pageable pageable);
    Page<AppUser> findByDepartments_IdAndDeletedAtIsNull(UUID departmentId,Pageable pageable);
    Optional<AppUser> findByIdAndDeletedAtIsNull(UUID id);
    boolean existsBySystemAdminTrueAndDeletedAtIsNull();
    boolean existsByRoles_Id(UUID roleId);
    boolean existsByDepartments_Id(UUID departmentId);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select u from AppUser u where u.id=:id and u.deletedAt is null") Optional<AppUser> lockById(@Param("id") UUID id);
}
