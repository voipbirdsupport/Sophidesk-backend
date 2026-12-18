package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.AppModule;
import java.util.*;
import java.time.Instant;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface ModuleRepository extends JpaRepository<AppModule,UUID> {
    Optional<AppModule> findByCode(String code);
}
