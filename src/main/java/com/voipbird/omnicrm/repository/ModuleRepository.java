package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.model.AppModule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ModuleRepository extends JpaRepository<AppModule, UUID> {
    Optional<AppModule> findByCode(String code);
}
