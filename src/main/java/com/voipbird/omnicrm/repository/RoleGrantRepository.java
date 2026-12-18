package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.RoleGrant;
import java.util.*;
import java.time.Instant;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface RoleGrantRepository extends JpaRepository<RoleGrant,UUID> {
    boolean existsByModule_Id(UUID moduleId);
}
