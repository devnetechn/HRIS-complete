package com.company.hris.security.infrastructure;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.security.domain.UserSession;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {

    @Query("select s from UserSession s join fetch s.user where s.tokenHash = :tokenHash")
    Optional<UserSession> findByTokenHash(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query("""
            update UserSession s set s.revokedAt = :now, s.revokedReason = :reason
            where s.user.id = :userId and s.revokedAt is null and s.id <> :keepSessionId
            """)
    int revokeOtherSessions(@Param("userId") UUID userId, @Param("keepSessionId") UUID keepSessionId,
                            @Param("now") Instant now, @Param("reason") String reason);

    @Modifying
    @Query("""
            update UserSession s set s.revokedAt = :now, s.revokedReason = :reason
            where s.user.id = :userId and s.revokedAt is null
            """)
    int revokeAllSessions(@Param("userId") UUID userId, @Param("now") Instant now, @Param("reason") String reason);
}
