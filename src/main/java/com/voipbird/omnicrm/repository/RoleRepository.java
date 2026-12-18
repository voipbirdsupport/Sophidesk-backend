package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.AppRole;
import java.util.*;
import java.time.Instant;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface RoleRepository extends JpaRepository<AppRole,UUID> {
    Optional<AppRole> findByCode(String code);
}
