package com.grydfynd.financial.ledger.repository;

import com.grydfynd.financial.ledger.entity.FinancialPostingEvent;
import com.grydfynd.financial.ledger.enums.FinancialPostingEventType;
import com.grydfynd.financial.ledger.enums.FinancialPostingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FinancialPostingEventRepository extends JpaRepository<FinancialPostingEvent, UUID> {

    Optional<FinancialPostingEvent> findByEventTypeAndSourceIdAndPostingPurpose(
            FinancialPostingEventType eventType,
            UUID sourceId,
            String postingPurpose
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT fpe FROM FinancialPostingEvent fpe WHERE fpe.id = :id")
    Optional<FinancialPostingEvent> findByIdForUpdate(@Param("id") UUID id);

    @Query(value = """
        SELECT id FROM financial_posting_events
        WHERE (
            status = 'PENDING' AND next_attempt_at <= :now
        ) OR (
            status = 'PROCESSING' AND lease_expires_at IS NOT NULL AND lease_expires_at < :now
        )
        ORDER BY next_attempt_at ASC, id ASC
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<UUID> findClaimableIdsForUpdate(@Param("now") Instant now, @Param("batchSize") int batchSize);

    @Query("""
        SELECT fpe FROM FinancialPostingEvent fpe
        WHERE (:tenantId IS NULL OR fpe.tenant.id = :tenantId)
          AND (:status IS NULL OR fpe.status = :status)
        ORDER BY fpe.createdAt DESC
        """)
    Page<FinancialPostingEvent> searchEvents(
            @Param("tenantId") UUID tenantId,
            @Param("status") FinancialPostingStatus status,
            Pageable pageable
    );

    long countByStatusIn(List<FinancialPostingStatus> statuses);

    long countByStatus(FinancialPostingStatus status);

    @Query("SELECT MIN(fpe.createdAt) FROM FinancialPostingEvent fpe WHERE fpe.status IN ('PENDING', 'PROCESSING')")
    Instant findOldestPendingCreatedAt();
}
