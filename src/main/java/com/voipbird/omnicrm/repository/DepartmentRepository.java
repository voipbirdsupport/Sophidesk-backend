package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.model.Department;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface DepartmentRepository extends JpaRepository<Department, UUID> {
    Optional<Department> findByCode(String code);

    Page<Department> findByIdInAndActiveTrue(Collection<UUID> ids, Pageable pageable);
}
