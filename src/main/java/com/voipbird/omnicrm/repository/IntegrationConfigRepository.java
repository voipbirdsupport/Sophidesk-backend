package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.IntegrationConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
public interface IntegrationConfigRepository extends JpaRepository<IntegrationConfig,UUID>{
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from IntegrationConfig c where c.id = :id")
    Optional<IntegrationConfig> findLockedById(@Param("id") UUID id);
    java.util.List<IntegrationConfig> findByProviderAndActiveTrue(com.voipbird.omnicrm.enums.IntegrationProvider provider);
}
