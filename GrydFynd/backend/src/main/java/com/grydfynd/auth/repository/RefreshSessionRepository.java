package com.grydfynd.auth.repository;

import com.grydfynd.auth.entity.RefreshSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RefreshSessionRepository extends JpaRepository<RefreshSession, UUID> {

    Optional<RefreshSession> findByTokenHash(String tokenHash);

    @Modifying
    @Query("UPDATE RefreshSession r SET r.revokedAt = :now WHERE r.tokenFamily = :family AND r.revokedAt IS NULL")
    int revokeAllInFamily(UUID family, Instant now);

    @Modifying
    @Query("UPDATE RefreshSession r SET r.revokedAt = :now WHERE r.user.id = :userId AND r.revokedAt IS NULL")
    int revokeAllForUser(UUID userId, Instant now);
}
