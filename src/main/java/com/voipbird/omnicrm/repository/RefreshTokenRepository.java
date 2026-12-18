package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.RefreshToken;
import java.util.*;
import java.time.Instant;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface RefreshTokenRepository extends JpaRepository<RefreshToken,UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select t from RefreshToken t where t.tokenHash=:hash") Optional<RefreshToken> lockByHash(@Param("hash") String hash);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select t from RefreshToken t where t.id=:id") Optional<RefreshToken> lockById(@Param("id") UUID id);
}
