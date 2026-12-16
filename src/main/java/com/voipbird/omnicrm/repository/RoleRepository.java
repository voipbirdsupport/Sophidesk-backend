package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.model.AppRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface RoleRepository extends JpaRepository<AppRole, UUID> {
    Optional<AppRole> findByCode(String code);
}
