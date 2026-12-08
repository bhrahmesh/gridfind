package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.ReconciliationWork;
import com.grydfynd.payment.enums.ReconciliationWorkStatus;
import com.grydfynd.payment.enums.ReconciliationWorkType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ReconciliationWorkRepository extends JpaRepository<ReconciliationWork, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM ReconciliationWork w WHERE w.id = :id")
    Optional<ReconciliationWork> findByIdForUpdate(@Param("id") UUID id);

    Optional<ReconciliationWork> findByWorkTypeAndResourceIdAndStatusIn(
            ReconciliationWorkType workType,
            UUID resourceId,
            Collection<ReconciliationWorkStatus> statuses
    );

    @Query(value = """
        SELECT id FROM reconciliation_work
        WHERE next_attempt_at <= clock_timestamp()
          AND (
              status = 'PENDING'
              OR (status = 'PROCESSING' AND lease_expires_at <= clock_timestamp())
          )
        ORDER BY next_attempt_at ASC, id ASC
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<UUID> claimNextWorkIds(@Param("batchSize") int batchSize);

    long countByStatusIn(Collection<ReconciliationWorkStatus> statuses);

    long countByStatus(ReconciliationWorkStatus status);
}
