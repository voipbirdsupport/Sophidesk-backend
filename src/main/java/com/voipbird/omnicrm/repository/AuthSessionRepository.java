package com.voipbird.omnicrm.repository;
import com.voipbird.omnicrm.model.AuthSession;
import java.util.*;
import java.time.Instant;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface AuthSessionRepository extends JpaRepository<AuthSession,UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select s from AuthSession s where s.id=:id") Optional<AuthSession> lockById(@Param("id") UUID id);
    @Query("select count(s) from AuthSession s where s.id=:sid and s.user.id=:uid and s.tokenVersion=:version and s.revokedAt is null and s.expiresAt>:now") long countValid(@Param("sid") UUID sid,@Param("uid") UUID uid,@Param("version") long version,@Param("now") Instant now);
}
