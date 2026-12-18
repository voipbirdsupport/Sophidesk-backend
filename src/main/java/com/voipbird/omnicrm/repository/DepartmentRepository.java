package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.Department;
import java.util.*;
import java.time.Instant;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface DepartmentRepository extends JpaRepository<Department,UUID> {
    Optional<Department> findByCode(String code);
    Page<Department> findByIdInAndActiveTrue(Collection<UUID> ids,Pageable pageable);
}
