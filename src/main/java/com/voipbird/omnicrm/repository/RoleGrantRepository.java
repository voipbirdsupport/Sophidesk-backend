package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.model.RoleGrant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RoleGrantRepository extends JpaRepository<RoleGrant, UUID> {
    boolean existsByModule_Id(UUID moduleId);
}
