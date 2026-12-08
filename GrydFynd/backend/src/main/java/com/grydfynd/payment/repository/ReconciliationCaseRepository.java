package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.ReconciliationCase;
import com.grydfynd.payment.enums.ReconciliationCaseStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ReconciliationCaseRepository extends JpaRepository<ReconciliationCase, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ReconciliationCase c WHERE c.id = :id")
    Optional<ReconciliationCase> findByIdForUpdate(@Param("id") UUID id);

    Optional<ReconciliationCase> findByReconciliationWorkIdAndStatusIn(
            UUID reconciliationWorkId,
            Collection<ReconciliationCaseStatus> statuses
    );

    @Query("""
        SELECT c FROM ReconciliationCase c
        JOIN FETCH c.tenant t
        LEFT JOIN FETCH c.booking b
        LEFT JOIN FETCH c.paymentAttempt pa
        LEFT JOIN FETCH c.paymentRecord pr
        LEFT JOIN FETCH c.refund r
        WHERE (:tenantId IS NULL OR t.id = :tenantId)
          AND (:status IS NULL OR c.status = :status)
        ORDER BY c.createdAt DESC, c.id DESC
        """)
    Page<ReconciliationCase> findCases(
            @Param("tenantId") UUID tenantId,
            @Param("status") ReconciliationCaseStatus status,
            Pageable pageable
    );

    @Query("""
        SELECT c FROM ReconciliationCase c
        JOIN FETCH c.tenant t
        LEFT JOIN FETCH c.booking b
        LEFT JOIN FETCH c.paymentAttempt pa
        LEFT JOIN FETCH c.paymentRecord pr
        LEFT JOIN FETCH c.refund r
        LEFT JOIN FETCH c.resolvedByUser
        WHERE c.id = :id
        """)
    Optional<ReconciliationCase> findByIdWithDetails(@Param("id") UUID id);

    @Query("""
        SELECT MIN(c.createdAt) FROM ReconciliationCase c
        WHERE c.status IN :statuses
        """)
    Instant findOldestCreatedAtByStatusIn(@Param("statuses") Collection<ReconciliationCaseStatus> statuses);

    long countByStatusIn(Collection<ReconciliationCaseStatus> statuses);
}
